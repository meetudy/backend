package com.example.demo.place.entity;

import jakarta.persistence.*;

/** 출처와 승인 여부가 달라져도 유지하는 장소 식별자. 외부 장소의 표시 정보는 저장하지 않는다. */
@Entity
@Table(name = "place_identity")
public class PlaceIdentity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kakao_place_id", length = 32, unique = true)
    private String kakaoPlaceId;

    protected PlaceIdentity() {}

    /** 외부 ID가 없는 자체 장소에도 독립적인 식별자를 부여한다. */
    public static PlaceIdentity local() { return new PlaceIdentity(); }

    public Long getId() { return id; }
    public String getKakaoPlaceId() { return kakaoPlaceId; }
}
