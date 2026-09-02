package com.example.demo.place.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 복합키의 값 동등성과 자체 장소-역 연결의 거리 규칙을 검증한다. */
class CuratedPlaceStationTest {

    @Test
    void compositeIdUsesBothPlaceAndStation() {
        CuratedPlaceStationId first = new CuratedPlaceStationId(1L, "왕십리");
        CuratedPlaceStationId same = new CuratedPlaceStationId(1L, "왕십리");
        CuratedPlaceStationId differentStation = new CuratedPlaceStationId(1L, "서울");

        assertThat(first).isEqualTo(same);
        assertThat(first.hashCode()).isEqualTo(same.hashCode());
        assertThat(first).isNotEqualTo(differentStation);
    }

    @Test
    void linkAndUpdateDistance() {
        CuratedPlace place = CuratedPlace.createReviewRequired(
                "테스트 카페",
                "서울시 테스트구 테스트로 1",
                BasicSourceType.DIRECT,
                null,
                LocalDateTime.of(2026, 9, 1, 12, 0)
        );

        CuratedPlaceStation link = CuratedPlaceStation.link(place, "왕십리", 640);

        assertThat(link.getCuratedPlace()).isSameAs(place);
        assertThat(link.getStationName()).isEqualTo("왕십리");
        assertThat(link.getStraightLineDistanceMeters()).isEqualTo(640);

        link.updateDistance(590);

        assertThat(link.getStraightLineDistanceMeters()).isEqualTo(590);
    }

    @Test
    void rejectNegativeDistanceBeforeDatabase() {
        CuratedPlace place = CuratedPlace.createReviewRequired(
                "테스트 카페",
                null,
                BasicSourceType.DIRECT,
                null,
                LocalDateTime.of(2026, 9, 1, 12, 0)
        );

        assertThatThrownBy(() -> CuratedPlaceStation.link(place, "왕십리", -1))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_PARAMETER));
    }
}
