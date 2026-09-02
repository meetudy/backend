package com.example.demo.meeting.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.BasicSourceType;
import com.example.demo.place.entity.CuratedPlace;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Room의 Kakao 실시간 장소 스냅샷과 장소 없는 역 확정을 검증한다. */
class RoomConfirmationTest {

    @Test
    void confirmKakaoLiveCopiesCommonSnapshotAndLegacyId() {
        Room room = room();

        room.confirmKakaoLive(
                "왕십리",
                "12345",
                "테스트 카페",
                "https://place.map.kakao.com/12345",
                "서울시 테스트로 1",
                new BigDecimal("37.5610000"),
                new BigDecimal("127.0370000")
        );

        assertThat(room.getStatus()).isEqualTo(RoomStatus.CONFIRMED);
        assertThat(room.getConfirmedPlaceSource()).isEqualTo(ConfirmedPlaceSource.KAKAO_LIVE);
        assertThat(room.getConfirmedPlaceSourceId()).isEqualTo("12345");
        assertThat(room.getConfirmedPlaceKakaoId()).isEqualTo("12345");
        assertThat(room.getConfirmedPlaceName()).isEqualTo("테스트 카페");
        assertThat(room.getConfirmedPlaceAddress()).isEqualTo("서울시 테스트로 1");
        assertThat(room.getConfirmedPlaceLatitude()).isEqualByComparingTo("37.5610000");
    }

    @Test
    void stationOnlyConfirmationClearsPreviousPlaceSnapshot() {
        Room room = room();
        room.confirmKakaoLive("왕십리", "12345", "테스트 카페", null, null, null, null);

        room.confirmStation("서울");

        assertThat(room.getConfirmedStation()).isEqualTo("서울");
        assertThat(room.getConfirmedPlaceSource()).isNull();
        assertThat(room.getConfirmedPlaceSourceId()).isNull();
        assertThat(room.getConfirmedPlaceKakaoId()).isNull();
        assertThat(room.getConfirmedPlaceName()).isNull();
        assertThat(room.getConfirmedPlaceAddress()).isNull();
    }

    @Test
    void confirmCuratedPlaceCopiesInternalIdAndBasicInformation() throws Exception {
        Room room = room();
        CuratedPlace place = CuratedPlace.createReviewRequired(
                "자체 카페",
                "서울시 자체로 42",
                BasicSourceType.USER_SUBMISSION,
                "submission:42",
                LocalDateTime.of(2026, 9, 1, 12, 0)
        );
        setId(place, 42L);

        room.confirmCuratedPlace("왕십리", place);

        assertThat(room.getConfirmedPlaceSource()).isEqualTo(ConfirmedPlaceSource.CURATED);
        assertThat(room.getConfirmedPlaceSourceId()).isEqualTo("42");
        assertThat(room.getConfirmedPlaceName()).isEqualTo("자체 카페");
        assertThat(room.getConfirmedPlaceAddress()).isEqualTo("서울시 자체로 42");
    }

    @Test
    void rejectsHalfCoordinatePair() {
        Room room = room();

        assertThatThrownBy(() -> room.confirmKakaoLive(
                "왕십리", "12345", "테스트 카페", null, null,
                new BigDecimal("37.5610000"), null
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_ROOM_CONFIRMATION));
    }

    private static Room room() {
        return Room.create("테스트 모임", 3, null, Duration.ofDays(1));
    }

    /** 실제 서비스에서는 저장된 엔티티를 조회한다. 순수 단위 테스트에서는 DB 대신 ID만 재현한다. */
    private static void setId(CuratedPlace place, long id) throws Exception {
        Field idField = CuratedPlace.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(place, id);
    }
}
