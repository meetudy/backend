package com.example.demo.admin.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Admin 엔티티의 생성 기본값과 삭제 대신 비활성화하는 상태 전이를 검증한다. */
class AdminTest {

    @Test
    void createAndDisable() {
        Admin admin = Admin.create("operator", "hashed-password", "운영자");

        assertThat(admin.getStatus()).isEqualTo(AdminStatus.ACTIVE);
        assertThat(admin.isActive()).isTrue();
        assertThat(admin.passwordHashForAuthentication()).isEqualTo("hashed-password");
        assertThat(admin.getCreatedAt()).isEqualTo(admin.getUpdatedAt());

        admin.disable();

        assertThat(admin.getStatus()).isEqualTo(AdminStatus.DISABLED);
        assertThat(admin.isActive()).isFalse();
        assertThat(admin.getUpdatedAt()).isAfterOrEqualTo(admin.getCreatedAt());
    }
}
