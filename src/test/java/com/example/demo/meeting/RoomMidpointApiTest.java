package com.example.demo.meeting;

import com.example.demo.common.exception.*;
import com.example.demo.meeting.controller.RoomMidpointController;
import com.example.demo.meeting.entity.*;
import com.example.demo.meeting.repository.*;
import com.example.demo.meeting.service.*;
import com.example.demo.midpoint.service.MidpointService;
import com.example.demo.subway.engine.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB 없이 실제 계산기와 연결해 저장 순서·인원 경계·기존 추천 결과의 일치를 검증한다. */
class RoomMidpointApiTest {
    static MidpointService calculator;
    final RoomRepository rooms = mock(RoomRepository.class);
    final ParticipantRepository participants = mock(ParticipantRepository.class);
    final RoomExpirationPolicy expiration = mock(RoomExpirationPolicy.class);
    final Room room = mock(Room.class);
    final RoomMidpointService service = new RoomMidpointService(new RoomService(rooms, participants,
            mock(PlatformTransactionManager.class), "1d", expiration), calculator);

    @BeforeAll static void prepareTable() {
        var graph = SqlGraphLoader.load();
        calculator = new MidpointService(ShortestPathTable.build(graph, StationIndex.of(graph), new CostModel(1.5, 120)));
    }

    void members(List<String> stations, int expected) {
        when(rooms.findByCode("code")).thenReturn(Optional.of(room));
        when(room.getId()).thenReturn(1L);
        when(room.getExpectedParticipantCount()).thenReturn(expected);
        var saved = new ArrayList<Participant>();
        for (String station : stations) {
            var member = mock(Participant.class);
            when(member.getStationName()).thenReturn(station);
            saved.add(member);
        }
        when(participants.findByRoomIdOrderByIdAsc(1L)).thenReturn(saved);
    }

    MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new RoomMidpointController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test void matchesExistingCalculationWithDefaultAndCustomOptions() throws Exception {
        var stations = List.of("강남", "홍대입구", "노원");
        members(stations, 8); // 예상 인원 8명을 채우지 않아도 추천한다.
        assertThat(service.find("code", 5, 480)).isEqualTo(calculator.find(stations, 5, 480));
        mvc().perform(get("/api/rooms/code/midpoints"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.candidates.length()").value(5))
                .andExpect(jsonPath("$.data.minGapSeconds").value(480));
        mvc().perform(get("/api/rooms/code/midpoints").param("limit", "2").param("minGapSeconds", "0"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.candidates.length()").value(2))
                .andExpect(jsonPath("$.data.minGapSeconds").value(0));
    }

    @Test void preservesEightParticipantsIncludingRepeatedStations() throws Exception {
        var stations = List.of("강남", "강남", "노원", "홍대입구", "사당", "잠실", "수원", "인천");
        members(stations, 3);
        var response = service.find("code", 5, 480);
        assertThat(response).isEqualTo(calculator.find(stations, 5, 480));
        assertThat(response.participants()).containsExactlyElementsOf(stations);
        assertThat(response.candidates()).allSatisfy(c -> assertThat(c.arrivals()).hasSize(8));
    }

    @Test void rejectsInsufficientParticipantsAndInvalidOptions() throws Exception {
        for (int count : new int[]{0, 1, 2}) {
            members(Collections.nCopies(count, "강남"), 3);
            mvc().perform(get("/api/rooms/code/midpoints")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("NOT_ENOUGH_PARTICIPANTS"));
        }
        members(List.of("강남", "노원", "잠실"), 3);
        for (String limit : new String[]{"0", "21", "abc"}) {
            mvc().perform(get("/api/rooms/code/midpoints").param("limit", limit))
                    .andExpect(status().isBadRequest());
        }
        mvc().perform(get("/api/rooms/code/midpoints").param("minGapSeconds", "-1"))
                .andExpect(status().isBadRequest());
        members(Collections.nCopies(9, "강남"), 3);
        mvc().perform(get("/api/rooms/code/midpoints")).andExpect(status().isBadRequest());
    }

    @Test void rejectsMissingAndExpiredRoomsBeforeReadingParticipants() throws Exception {
        mvc().perform(get("/api/rooms/absent/midpoints")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ROOM_NOT_FOUND"));
        when(rooms.findByCode("code")).thenReturn(Optional.of(room));
        doThrow(new BusinessException(ErrorCode.ROOM_EXPIRED)).when(expiration).checkAccess(room);
        mvc().perform(get("/api/rooms/code/midpoints")).andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("ROOM_EXPIRED"));
        verifyNoInteractions(participants);
    }
}
