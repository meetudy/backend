package com.example.demo.meeting;

import com.example.demo.meeting.controller.RoomController;
import com.example.demo.meeting.service.RoomService;
import com.example.demo.meeting.repository.*;
import com.example.demo.meeting.entity.*;
import com.example.demo.common.exception.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB 없이 실제 서비스와 MVC를 연결해 생성 검증·토큰 비노출·충돌 재시도를 검사한다. */
class RoomApiTest {
    @Test void newCodesUseSixUnambiguousUppercaseLettersAndDigits() {
        for (int i = 0; i < 200; i++) {
            assertThat(Room.create("모임", 3, null, Duration.ofDays(1)).getCode())
                    .matches("[A-HJ-NP-Z2-9]{6}");
        }
    }

    @Test void existingMixedCaseTenCharacterCodeIsStillReadable() throws Exception {
        Room legacy = Room.create("기존 모임", 3, null, Duration.ofDays(1));
        org.springframework.test.util.ReflectionTestUtils.setField(legacy, "code", "a7Bc9dEfGh");
        when(rooms.findByCode("a7Bc9dEfGh")).thenReturn(Optional.of(legacy));
        var mvc = MockMvcBuilders.standaloneSetup(new RoomController(service()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/api/rooms/a7Bc9dEfGh")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("a7Bc9dEfGh"));
    }

    private final RoomRepository rooms = mock(RoomRepository.class);
    private final ParticipantRepository participants = mock(ParticipantRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);

    private RoomService service() {
        when(manager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        return new RoomService(rooms, participants, manager,"1d",
                new com.example.demo.meeting.service.RoomExpirationPolicy(rooms,false,false,""));
    }

    @Test void createAndReadKeepTokenOutOfReadAndConvertOffset() throws Exception {
        var service = service();
        when(rooms.saveAndFlush(any())).thenAnswer(invocation -> {
            Room room = invocation.getArgument(0);
            when(rooms.findByCode(room.getCode())).thenReturn(Optional.of(room));
            return room;
        });
        var created = service.create(new RoomService.CreateRequest("모임", 8,
                OffsetDateTime.parse("2026-10-01T07:00:00Z")));
        assertThat(created.scheduledAt()).isEqualTo(OffsetDateTime.parse("2026-10-01T16:00:00+09:00"));
        assertThat(created.hostToken()).isNotBlank();
        var mvc = MockMvcBuilders.standaloneSetup(new RoomController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/api/rooms/{code}",created.code()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hostToken").doesNotExist())
                .andExpect(jsonPath("$.data.participantCount").value(0));
        mvc.perform(post("/api/rooms").contentType("application/json")
                        .content("{\"title\":\"모임\",\"expectedParticipantCount\":3}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.hostToken").isString());
        mvc.perform(post("/api/rooms").contentType("application/json")
                        .content("{\"title\":\"모임\",\"expectedParticipantCount\":2}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/rooms/absent")).andExpect(status().isNotFound());
    }

    @Test void expectedCountBoundariesReturnCreatedOrInvalidParameter() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new RoomController(service()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        when(rooms.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        for (int count : new int[]{3, 8}) {
            mvc.perform(post("/api/rooms").contentType("application/json")
                            .content("{\"title\":\"모임\",\"expectedParticipantCount\":" + count + "}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.expectedParticipantCount").value(count));
        }
        clearInvocations(rooms);
        for (int count : new int[]{2, 9}) {
            mvc.perform(post("/api/rooms").contentType("application/json")
                            .content("{\"title\":\"모임\",\"expectedParticipantCount\":" + count + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
        }
        verifyNoInteractions(rooms);
    }

    @Test void rejectsMissingTitleAndCountBeforeSaving() {
        var service = service();
        for (var request : List.of(new RoomService.CreateRequest(" ",3,null),
                new RoomService.CreateRequest("a",null,null),new RoomService.CreateRequest("a".repeat(101),3,null))) {
            assertThatThrownBy(() -> service.create(request)).isInstanceOf(BusinessException.class);
        }
        verifyNoInteractions(rooms);
    }

    @Test void codeCollisionRetriesInFreshTransaction() {
        var service = service();
        var collision = new org.hibernate.exception.ConstraintViolationException("duplicate",
                new java.sql.SQLException("duplicate","23000",1062),"insert","uk_room_code");
        when(rooms.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate",collision))
                .thenAnswer(invocation -> invocation.getArgument(0));
        assertThat(service.create(new RoomService.CreateRequest("모임",3,null)).code())
                .matches("[A-HJ-NP-Z2-9]{6}");
        verify(manager,times(2)).getTransaction(any());
        verify(manager).rollback(any());
        verify(manager).commit(any());
        verify(rooms,never()).existsByCode(any());
    }

    @Test void unrelatedConstraintIsNotRetried() {
        var service = service();
        when(rooms.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("other"));
        assertThatThrownBy(() -> service.create(new RoomService.CreateRequest("모임",3,null)))
                .isInstanceOfSatisfying(BusinessException.class,e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
        verify(rooms).saveAndFlush(any());
    }
}
