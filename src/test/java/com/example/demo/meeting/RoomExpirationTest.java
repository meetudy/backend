package com.example.demo.meeting;

import com.example.demo.meeting.entity.Room;
import com.example.demo.meeting.repository.*;
import com.example.demo.meeting.service.*;
import com.example.demo.meeting.controller.RoomController;
import com.example.demo.common.exception.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.*;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB를 삭제하지 않고 OFF 기본값·만료 경계·410 응답·삭제 유예기간을 검사한다. */
class RoomExpirationTest {
    @Test void defaultsDoNotBlockOrDelete() {
        var repository = mock(RoomRepository.class);
        var policy = new RoomExpirationPolicy(repository,false,false,"");
        policy.checkAccess(Room.create("test",3,null,Duration.ofDays(-1)));
        assertThat(policy.cleanup()).isZero();
        verifyNoInteractions(repository);
    }

    @Test void expirationIncludesExactDeadline() {
        var room = Room.create("test",3,null,Duration.ofDays(1));
        assertThat(room.isExpired(room.getExpiresAt())).isTrue();
        assertThat(room.isExpired(room.getExpiresAt().minusNanos(1))).isFalse();
    }

    @Test void blockingReturns410BeforeLoadingParticipants() throws Exception {
        var rooms = mock(RoomRepository.class);
        var participants = mock(ParticipantRepository.class);
        when(rooms.findByCode("expired")).thenReturn(Optional.of(Room.create("test",3,null,Duration.ofDays(-1))));
        var policy = new RoomExpirationPolicy(rooms,true,false,"");
        var service = new RoomService(rooms,participants,mock(PlatformTransactionManager.class),"1d",policy);
        var mvc = MockMvcBuilders.standaloneSetup(new RoomController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/api/rooms/expired")).andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("ROOM_EXPIRED"));
        verifyNoInteractions(participants);
    }

    @Test void cleanupRequiresExplicitSettingsAndUsesRetention() {
        var rooms = mock(RoomRepository.class);
        assertThatThrownBy(() -> new RoomExpirationPolicy(rooms,true,true,""))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new RoomExpirationPolicy(rooms,false,true,"7d"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new RoomExpirationPolicy(rooms,true,true,"-1d"))
                .isInstanceOf(BusinessException.class);
        var policy = new RoomExpirationPolicy(rooms,true,true,"7d");
        var before = LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusDays(7);
        policy.cleanup();
        var after = LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusDays(7);
        verify(rooms).deleteByExpiresAtLessThanEqual(argThat(cutoff -> !cutoff.isBefore(before) && !cutoff.isAfter(after)));
    }
}
