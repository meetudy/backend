package com.example.demo.meeting;

import com.example.demo.common.exception.*;
import com.example.demo.meeting.controller.ParticipantController;
import com.example.demo.meeting.entity.*;
import com.example.demo.meeting.repository.*;
import com.example.demo.meeting.service.*;
import com.example.demo.subway.engine.StationIndex;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB 없이 실제 서비스·MVC의 경계값, 잠금 호출 순서와 제약 오류 번역을 검증한다. */
class ParticipantApiTest {
    final RoomRepository rooms = mock(RoomRepository.class);
    final ParticipantRepository participants = mock(ParticipantRepository.class);
    final RoomExpirationPolicy expiration = mock(RoomExpirationPolicy.class);
    final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    final Room room = mock(Room.class);
    ParticipantService service() {
        var index = mock(StationIndex.class);
        when(index.names()).thenReturn(List.of("강남", "양평(5호선)"));
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(rooms.findByCodeForUpdate("code")).thenReturn(Optional.of(room));
        when(room.getId()).thenReturn(1L);
        when(room.getStatus()).thenReturn(RoomStatus.OPEN);
        when(participants.saveAndFlush(any())).thenAnswer(invocation -> {
            Participant p = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(p, "id", 10L);
            return p;
        });
        return new ParticipantService(rooms, participants, expiration, index, manager);
    }
    @Test void eighthParticipantIsCreatedAfterRoomLockAndTrimmed() throws Exception {
        var service = service();
        when(participants.countByRoomId(1L)).thenReturn(7L);
        var mvc = MockMvcBuilders.standaloneSetup(new ParticipantController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/rooms/code/participants").contentType("application/json")
                        .content("{\"nickname\":\" 민수 \",\"station\":\"강남\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").value(10))
                .andExpect(jsonPath("$.data.nickname").value("민수"))
                .andExpect(jsonPath("$.data.station").value("강남"));
        var order = inOrder(rooms, participants, manager);
        order.verify(manager).getTransaction(any());
        order.verify(rooms).findByCodeForUpdate("code");
        order.verify(participants).countByRoomId(1L);
        order.verify(participants).existsByRoomIdAndNickname(1L, "민수");
        order.verify(participants).saveAndFlush(any());
        order.verify(manager).commit(any());
    }
    @Test void ninthParticipantIsRejected() {
        var service = service();
        when(participants.countByRoomId(1L)).thenReturn(8L);
        assertError(service, ErrorCode.ROOM_FULL);
        verify(participants, never()).saveAndFlush(any());
    }
    @Test void duplicateIsRejectedBeforeSaving() {
        var service = service();
        when(participants.existsByRoomIdAndNickname(1L,"민수")).thenReturn(true);
        assertError(service, ErrorCode.DUPLICATE_NICKNAME);
    }
    @Test void uniqueConstraintIsTranslatedAfterRollback() {
        var service = service();
        doThrow(new DataIntegrityViolationException("duplicate",
                new org.hibernate.exception.ConstraintViolationException("duplicate", new java.sql.SQLException(),
                        "insert", "participant.uk_participant_room_nickname"))).when(participants).saveAndFlush(any());
        assertError(service, ErrorCode.DUPLICATE_NICKNAME);
        verify(manager).rollback(any());
    }
    @Test void unrelatedConstraintIsNotReportedAsDuplicate() {
        var service = service();
        doThrow(new DataIntegrityViolationException("other")).when(participants).saveAndFlush(any());
        assertError(service, ErrorCode.INTERNAL_ERROR);
    }
    @Test void missingExpiredAndConfirmedRoomsDoNotSave() {
        var service = service();
        when(rooms.findByCodeForUpdate("code")).thenReturn(Optional.empty());
        assertError(service, ErrorCode.ROOM_NOT_FOUND);
        when(rooms.findByCodeForUpdate("code")).thenReturn(Optional.of(room));
        doThrow(new BusinessException(ErrorCode.ROOM_EXPIRED)).when(expiration).checkAccess(room);
        assertError(service, ErrorCode.ROOM_EXPIRED);
        doNothing().when(expiration).checkAccess(room);
        when(room.getStatus()).thenReturn(RoomStatus.CONFIRMED);
        assertError(service, ErrorCode.ROOM_NOT_OPEN);
        verify(participants, never()).saveAndFlush(any());
    }
    @Test void invalidInputsAndAmbiguousStationDoNotAcquireLock() {
        var service = service();
        for (var request : List.of(new ParticipantService.Request(" ","강남"),
                new ParticipantService.Request("가".repeat(31),"강남"),
                new ParticipantService.Request("민수","양평"),
                new ParticipantService.Request("민수","강남(2호선)"))) {
            assertThatThrownBy(() -> service.add("code",request)).isInstanceOf(BusinessException.class);
        }
        verify(rooms, never()).findByCodeForUpdate(any());
    }
    @Test void deleteReturns204WithoutBodyAndChecksRoomBeforeParticipant() throws Exception {
        var service = service();
        var participant = Participant.create(room,"민수","강남");
        when(participants.findByIdAndRoomId(10L,1L)).thenReturn(Optional.of(participant));
        var mvc=MockMvcBuilders.standaloneSetup(new ParticipantController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(delete("/api/rooms/code/participants/10"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        var order=inOrder(rooms,participants,manager);
        order.verify(manager).getTransaction(any());
        order.verify(rooms).findByCodeForUpdate("code");
        order.verify(participants).findByIdAndRoomId(10L,1L);
        order.verify(participants).delete(participant);
        order.verify(manager).commit(any());
    }
    @Test void absentOrOtherRoomParticipantIs404AndNeverDeleted() throws Exception {
        var service=service();
        var mvc=MockMvcBuilders.standaloneSetup(new ParticipantController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(delete("/api/rooms/code/participants/10"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PARTICIPANT_NOT_FOUND"));
        verify(participants,never()).delete(any());
        verify(manager).rollback(any());
    }
    @Test void deleteGuardsInvalidMissingExpiredAndConfirmed() {
        var service=service();
        assertThatThrownBy(() -> service.delete("code",0L)).isInstanceOf(BusinessException.class);
        when(rooms.findByCodeForUpdate("code")).thenReturn(Optional.empty());
        assertDeleteError(service,ErrorCode.ROOM_NOT_FOUND);
        when(rooms.findByCodeForUpdate("code")).thenReturn(Optional.of(room));
        doThrow(new BusinessException(ErrorCode.ROOM_EXPIRED)).when(expiration).checkAccess(room);
        assertDeleteError(service,ErrorCode.ROOM_EXPIRED);
        doNothing().when(expiration).checkAccess(room);
        when(room.getStatus()).thenReturn(RoomStatus.CONFIRMED);
        assertDeleteError(service,ErrorCode.ROOM_NOT_OPEN);
        verify(participants,never()).findByIdAndRoomId(any(),any());
        verify(participants,never()).delete(any());
    }
    private void assertDeleteError(ParticipantService service, ErrorCode code) {
        assertThatThrownBy(() -> service.delete("code",10L)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void assertError(ParticipantService service, ErrorCode code) {
        assertThatThrownBy(() -> service.add("code",new ParticipantService.Request("민수","강남")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
