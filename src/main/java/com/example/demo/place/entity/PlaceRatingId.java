package com.example.demo.place.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

/**
 * 장소 ID와 정규화된 익명 UUID로 현재 평가 한 건을 식별하는 복합 기본키.
 * 같은 두 값을 가진 키를 같은 행으로 인식하도록 값 기반 동등성을 사용한다.
 */
@Embeddable
public class PlaceRatingId implements Serializable {

    @Column(name = "place_identity_id", nullable = false)
    private Long placeIdentityId;

    @Column(name = "anonymous_identifier", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String anonymousIdentifier;

    /** JPA가 객체를 복원할 때 사용하는 생성자. */
    protected PlaceRatingId() {}

    /** 요청 경계에서 검증하고 정규화한 UUID를 전달한다. */
    public PlaceRatingId(Long placeIdentityId, String anonymousIdentifier) {
        this.placeIdentityId = placeIdentityId;
        this.anonymousIdentifier = anonymousIdentifier;
    }

    public Long getPlaceIdentityId() { return placeIdentityId; }
    public String getAnonymousIdentifier() { return anonymousIdentifier; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PlaceRatingId that)) return false;
        return Objects.equals(placeIdentityId, that.placeIdentityId)
                && Objects.equals(anonymousIdentifier, that.anonymousIdentifier);
    }

    @Override
    public int hashCode() {
        return Objects.hash(placeIdentityId, anonymousIdentifier);
    }
}
