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
            when(member.getId()).thenReturn((long)saved.size()+1);
            when(member.getNickname()).thenReturn("민수");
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
        assertCalculation(stations);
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
        assertCalculation(stations);
        assertThat(response.participants()).extracting(com.example.demo.meeting.dto.RoomMidpointResponse.Member::station)
                .containsExactlyElementsOf(stations);
        assertThat(response.participants()).extracting(com.example.demo.meeting.dto.RoomMidpointResponse.Member::participantId)
                .containsExactly(1L,2L,3L,4L,5L,6L,7L,8L);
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

    void assertCalculation(List<String> stations) {
        var actual=service.find("code",5,480);
        var expected=calculator.find(stations,5,480);
        assertThat(actual.candidates()).hasSize(expected.candidates().size());
        for(int i=0;i<actual.candidates().size();i++) {
            var a=actual.candidates().get(i);var e=expected.candidates().get(i);
            assertThat(a.station()).isEqualTo(e.station());
            assertThat(a.worstScore()).isEqualTo(e.worstScore());
            assertThat(a.totalSeconds()).isEqualTo(e.totalSeconds());
            assertThat(a.spreadSeconds()).isEqualTo(e.spreadSeconds());
            assertThat(a.arrivals()).hasSize(stations.size());
            for(int j=0;j<stations.size();j++) {
                var arrival=a.arrivals().get(j);var original=e.arrivals().get(j);
                assertThat(arrival.participantId()).isEqualTo(j+1L);
                assertThat(arrival.nickname()).isEqualTo("민수");
                assertThat(arrival.station()).isEqualTo(stations.get(j));
                assertThat(arrival.seconds()).isEqualTo(original.seconds());
                assertThat(arrival.transfers()).isEqualTo(original.transfers());
                assertThat(arrival.transferSeconds()).isEqualTo(original.transferSeconds());
                assertThat(arrival.score()).isEqualTo(original.score());
            }
            assertThat(a.worst()).isEqualTo(a.arrivals().get(e.arrivals().indexOf(e.worst())));
        }
    }
    @Test void identicalNamesAndStationsRemainDistinctInHttpAndWorstTie() throws Exception {
        members(List.of("강남","강남","강남"),3);
        assertCalculation(List.of("강남","강남","강남"));
        mvc().perform(get("/api/rooms/code/midpoints"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.participants[0].participantId").value(1))
                .andExpect(jsonPath("$.data.participants[1].participantId").value(2))
                .andExpect(jsonPath("$.data.candidates[0].arrivals[1].nickname").value("민수"))
                .andExpect(jsonPath("$.data.candidates[0].arrivals[1].participantId").value(2))
                .andExpect(jsonPath("$.data.candidates[0].worst.participantId").value(1));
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
