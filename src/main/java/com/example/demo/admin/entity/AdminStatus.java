package com.example.demo.admin.entity;

/**
 * 관리자 계정의 사용 가능 상태.
 *
 * 관리자는 심사 기록에서 참조되므로 삭제하지 않고 {@link #DISABLED}로 비활성화한다.
 */
public enum AdminStatus {
    ACTIVE,
    DISABLED
}
