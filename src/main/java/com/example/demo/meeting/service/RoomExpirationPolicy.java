package com.example.demo.meeting.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.meeting.entity.Room;
import com.example.demo.meeting.repository.RoomRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;

/** 만료 접근 차단과 유예기간 후 삭제. 기본 OFF이며 활성화 전 팀 정책과 기존 만료값 검토가 필요하다. */
@Service
public class RoomExpirationPolicy {
    private final RoomRepository rooms;
    private final boolean blockExpired;
    private final boolean cleanupEnabled;
    private final Duration retention;

    public RoomExpirationPolicy(RoomRepository rooms,
            @Value("${app.room.expiration-enabled:false}") boolean blockExpired,
            @Value("${app.room.cleanup-enabled:false}") boolean cleanupEnabled,
            @Value("${app.room.cleanup-retention:}") String retention) {
        this.rooms = rooms;
        this.blockExpired = blockExpired;
        this.cleanupEnabled = cleanupEnabled;
        Duration parsed = Duration.ZERO;
        if (cleanupEnabled) {
            // 자동 삭제는 접근 차단과 명시적 보관기간을 함께 설정해야 한다. 설정 실수로 삭제하지 않는다.
            try {
                if (!blockExpired || retention.isBlank()) throw new IllegalArgumentException();
                parsed = DurationStyle.detectAndParse(retention);
                if (parsed.isNegative()) throw new IllegalArgumentException();
                if (LocalDateTime.now().minus(parsed).getYear() < 1000) throw new IllegalArgumentException();
            } catch (RuntimeException ex) {
                throw new BusinessException(ErrorCode.INVALID_PARAMETER,
                        "자동 삭제에는 expiration-enabled=true와 0 이상 cleanup-retention 설정이 필요하다");
            }
        }
        this.retention = parsed;
    }

    /** 이후 참가자 변경·추천·확정 서비스도 같은 검사 호출이 필요하다. 현재는 조회에 연결한다. */
    public void checkAccess(Room room) {
        if (blockExpired && room.isExpired(LocalDateTime.now(ZoneId.of("Asia/Seoul")))) {
            throw new BusinessException(ErrorCode.ROOM_EXPIRED);
        }
    }

    /** 매시간 검사하는 실행 간격과 모임 만료/보관기간은 별개다. 스케줄 등록도 기본 OFF다. */
    @Scheduled(cron = "${app.room.cleanup-cron:0 0 * * * *}", zone = "Asia/Seoul")
    @Transactional
    public long cleanup() {
        if (!cleanupEnabled) return 0; // 다른 기능이 스케줄러를 켜더라도 삭제하지 않는다.
        // room 삭제 시 participant는 기존 DB의 ON DELETE CASCADE로 함께 삭제된다.
        return rooms.deleteByExpiresAtLessThanEqual(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minus(retention));
    }
}
