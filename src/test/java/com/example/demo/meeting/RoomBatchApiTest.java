package com.example.demo.meeting;

import com.example.demo.meeting.service.*;
import com.example.demo.meeting.controller.RoomBatchController;
import com.example.demo.meeting.repository.*;
import com.example.demo.meeting.entity.Participant;
import com.example.demo.subway.engine.StationIndex;
import com.example.demo.common.exception.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB 없이 실제 일괄 서비스의 저장 범위·검증·재시도와 MVC 계약을 확인한다. */
class RoomBatchApiTest {
    final RoomRepository rooms = mock(RoomRepository.class);
    final ParticipantRepository participants = mock(ParticipantRepository.class);
    final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    RoomBatchService service() {
        when(manager.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        when(rooms.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        doAnswer(i -> {
            Participant p = i.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(p, "id", 1L);
            return p;
        }).when(participants).saveAndFlush(any());
        var expiry = new RoomExpirationPolicy(rooms, false, false, "");
        var index = mock(StationIndex.class);
        when(index.names()).thenReturn(List.of("강남"));
        return new RoomBatchService(new RoomService(rooms, participants, manager, "1d", expiry),
                new ParticipantService(rooms, participants, expiry, index, manager), participants);
    }
    RoomBatchService.Request request(int count) {
        return new RoomBatchService.Request("모임", null,
                java.util.stream.IntStream.range(0,count).mapToObj(i -> new ParticipantService.Request("사람"+i,"강남")).toList());
    }
    @Test void threeAndEightMembersUseOneTransactionEach() {
        var service = service();
        for (int count : new int[]{3,8}) {
            var result = service.create(request(count));
            assertThat(result.expectedParticipantCount()).isEqualTo(count);
            assertThat(result.participantCount()).isEqualTo(count);
            assertThat(result.participants()).hasSize(count);
            assertThat(result.hostToken()).isNotBlank();
        }
        verify(manager,times(2)).getTransaction(any());
        verify(manager,times(2)).commit(any());
    }
    @Test void invalidCountAndNullEntryDoNotSave() {
        var service = service();
        for (var request : List.of(request(2),request(9),
                new RoomBatchService.Request("모임",null,Arrays.asList(null,null,null)))) {
            assertThatThrownBy(() -> service.create(request)).isInstanceOf(BusinessException.class);
        }
        verify(rooms,never()).saveAndFlush(any());
        verify(participants,never()).saveAndFlush(any());
    }
    @Test void secondMemberConstraintFailureRollsBackWholeCreation() {
        var service = service();
        doAnswer(i -> i.getArgument(0)).doThrow(new DataIntegrityViolationException("storage failure"))
                .when(participants).saveAndFlush(any());
        assertThatThrownBy(() -> service.create(request(3))).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
        verify(manager).rollback(any());
        verify(manager,never()).commit(any());
        verify(rooms).saveAndFlush(any());
        verify(participants,times(2)).saveAndFlush(any());
    }
    @Test void batchAllowsSameNameAndStationWithDistinctIds() {
        var service=service();
        var next=new java.util.concurrent.atomic.AtomicLong(1);
        doAnswer(i -> {
            Participant p=i.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(p,"id",next.getAndIncrement());return p;
        }).when(participants).saveAndFlush(any());
        var result=service.create(new RoomBatchService.Request("모임",null,List.of(
                new ParticipantService.Request("민수","강남"),new ParticipantService.Request(" 민수 ","강남"),
                new ParticipantService.Request("민수","강남"))));
        assertThat(result.participants()).extracting(ParticipantService.Added::id).containsExactly(1L,2L,3L);
        assertThat(result.participants()).extracting(ParticipantService.Added::nickname).containsOnly("민수");
    }
    @Test void codeCollisionRetriesWholeTransaction() {
        var service = service();
        doThrow(new DataIntegrityViolationException("duplicate",
                new org.hibernate.exception.ConstraintViolationException("duplicate",new java.sql.SQLException(),
                        "insert","uk_room_code"))).doAnswer(i -> i.getArgument(0)).when(rooms).saveAndFlush(any());
        assertThat(service.create(request(3)).participants()).hasSize(3);
        verify(manager,times(2)).getTransaction(any());
        verify(manager).rollback(any());
        verify(manager).commit(any());
        verify(participants,times(3)).saveAndFlush(any());
    }
    @Test void mvcReturnsCreatedAndParticipants() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(new RoomBatchController(service()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/rooms/with-participants").contentType("application/json")
                .content("{\"title\":\"모임\",\"participants\":[{\"nickname\":\"a\",\"station\":\"강남\"},{\"nickname\":\"b\",\"station\":\"강남\"},{\"nickname\":\"c\",\"station\":\"강남\"}]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.expectedParticipantCount").value(3))
                .andExpect(jsonPath("$.data.participants.length()").value(3))
                .andExpect(jsonPath("$.data.hostToken").isString());
    }
}
