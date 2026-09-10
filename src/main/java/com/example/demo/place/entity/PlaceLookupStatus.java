package com.example.demo.place.entity;

/** 공공데이터 조회 상태. 제안의 승인·반려 상태와 독립적이다. */
public enum PlaceLookupStatus {
    WAITING, PROCESSING, MATCHED, NEEDS_REVIEW, FAILED
}
