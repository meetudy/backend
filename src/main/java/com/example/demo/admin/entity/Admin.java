package com.example.demo.admin.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 신규 장소 제안과 시설 제보를 심사하는 운영 계정.
 *
 * 익명 제출자는 이 엔티티와 연결하지 않는다. 관리자는 심사 결과의 주체로 보존해야 하므로
 * 행을 삭제하는 대신 {@link AdminStatus#DISABLED}로 전환한다.
 */
@Entity
@Table(name = "admin")
public class Admin {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "login_id", nullable = false, length = 100, unique = true)
    private String loginId;

    /** 비밀번호 원문이 아니라 단방향 해시만 저장한다. */
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;

    // ORDINAL은 enum 순서 변경 시 기존 데이터의 뜻이 바뀌므로 문자열로 저장한다.
    @Enumerated(EnumType.STRING)
    @Column(name = "admin_status", nullable = false, length = 20)
    private AdminStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private AdminRole role = AdminRole.REVIEWER;

    public AdminRole getRole() { return role; }

    /** API 호출자는 반드시 최고 관리자 권한을 먼저 검사해야 한다. */
    public void changeRole(AdminRole role) {
        if (role == null) throw new com.example.demo.common.exception.BusinessException(com.example.demo.common.exception.ErrorCode.INVALID_PARAMETER);
        this.role = role;
        this.updatedAt = LocalDateTime.now();
    }

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** JPA 전용. 애플리케이션에서는 {@link #create}를 사용한다. */
    protected Admin() {
    }

    /** 공개 회원가입 없이 운영 코드에서 관리자 계정을 만들 때 사용한다. */
    public static Admin create(String loginId, String passwordHash, String displayName) {
        LocalDateTime now = LocalDateTime.now();

        Admin admin = new Admin();
        admin.loginId = loginId;
        admin.passwordHash = passwordHash;
        admin.displayName = displayName;
        admin.status = AdminStatus.ACTIVE;
        admin.createdAt = now;
        admin.updatedAt = now;
        return admin;
    }

    /** 심사 기록의 FK를 보존하면서 신규 로그인과 심사를 막는다. */
    public void disable() {
        this.status = AdminStatus.DISABLED;
        this.updatedAt = LocalDateTime.now();
    }

    public boolean isActive() {
        return status == AdminStatus.ACTIVE;
    }

    public Long getId()                 { return id; }
    public String getLoginId()          { return loginId; }
    public String getDisplayName()      { return displayName; }
    public AdminStatus getStatus()      { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    /**
     * 인증 서비스만 비밀번호 해시 비교에 사용한다.
     * {@code getPasswordHash()}라는 JavaBean getter를 피해서 엔티티가 실수로 직렬화돼도 노출되지 않게 한다.
     */
    public String passwordHashForAuthentication() {
        return passwordHash;
    }
}

