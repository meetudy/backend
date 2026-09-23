package com.example.demo.admin;

import com.example.demo.admin.config.AdminAccessPolicy;
import com.example.demo.admin.entity.AdminRole;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** 全역할/메서드별 허용 범위와 알 수 없는 기능의 기본 차단을 검증한다. */
class AdminAccessPolicyTest {
    @Test void roleMatrix() {
        for (var role : AdminRole.values()) {
            assertTrue(AdminAccessPolicy.allows(role, "GET", "/api/admin/place-submissions"));
            assertTrue(AdminAccessPolicy.allows(role, "POST", "/api/admin/place-submissions/1/approve"));
            assertEquals(role != AdminRole.REVIEWER, AdminAccessPolicy.allows(role, "GET", "/api/admin/operations/logs"));
            assertEquals(role == AdminRole.SUPER_ADMIN, AdminAccessPolicy.allows(role, "PATCH", "/api/admin/accounts/1/role"));
            assertFalse(AdminAccessPolicy.allows(role, "DELETE", "/api/admin/accounts/1"));
            assertFalse(AdminAccessPolicy.allows(role, "GET", "/api/admin/place-submissions/1/approve"));
            assertFalse(AdminAccessPolicy.allows(role, "POST", "/api/admin/operations/logs"));
            assertFalse(AdminAccessPolicy.allows(role, "GET", "/api/admin/experimental"));
            assertFalse(AdminAccessPolicy.allows(role, "GET", "/api/admin/facility-reports"));
            assertFalse(AdminAccessPolicy.allows(role, "POST", "/api/admin/facility-reports/1/approve"));
        }
        assertFalse(AdminAccessPolicy.allows(null, "GET", "/api/admin/auth/me"));
    }
}
