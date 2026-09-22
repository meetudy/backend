package com.example.demo.place.dto;

import com.example.demo.place.entity.AvailabilityStatus;
import com.example.demo.place.entity.PlaceType;
import com.example.demo.place.entity.PowerLevel;
import com.example.demo.place.entity.SeatLevel;
import com.example.demo.place.entity.SizeLevel;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/** 장소 상세 화면용 응답. 승인 정보와 현재 별점 집계를 담고 도보 경로는 별도 응답으로 둔다. */
public record PlaceDetailResponse(
        @Schema(description = "공통 장소 ID. 아직 연결이 없는 외부 장소는 null") Long placeId,
        @Schema(description = "연결된 카카오 장소 ID. 없는 자체 장소는 null") String kakaoPlaceId,
        String name,
        String address,
        @Schema(description = "위도. 승인 장소에 좌표가 없으면 null") BigDecimal latitude,
        @Schema(description = "경도. 승인 장소에 좌표가 없으면 null") BigDecimal longitude,
        PlaceType placeType,
        @Schema(description = "승인순 공개 사진. 첫 항목이 대표 사진이며 없으면 빈 배열") List<Photo> photos,
        @Schema(description = "승인된 설명. 없으면 null") String description,
        Facilities facilities,
        @Schema(description = "평균 별점, 소수 첫째 자리 반올림. 평가가 없으면 null") BigDecimal averageRating,
        @Schema(description = "평가 수. 재평가 시 증가하지 않음") long ratingCount) {

    /** 사진 원본 바이트는 담지 않고 기존 공개 JPEG API로 연결한다. */
    public record Photo(long id,
                        @Schema(description = "API 서버 기준 상대 경로", example = "/api/place-photos/42") String url) {}

    /** 목록과 같은 시설별 enum을 사용한다. UNKNOWN은 시설이 없다는 뜻이 아니라 미확인이다. */
    public record Facilities(PowerLevel powerLevel, SeatLevel seatLevel,
                             AvailabilityStatus wifiStatus, AvailabilityStatus reservationStatus,
                             SizeLevel sizeLevel) {}
}
