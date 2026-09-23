package com.example.demo.admin.config;

import com.example.demo.admin.entity.AdminRole;

/** HTTP 메서드와 경로를 함께 허용한다. 새 관리자 API는 명시적으로 검토하기 전에는 차단한다. */
public final class AdminAccessPolicy {
    private AdminAccessPolicy() {}
    public static boolean allows(AdminRole role, String method, String path) {
        if (role == null) return false;
        if (method.equals("GET") && (path.matches("/api/admin/submission-photos/[1-9][0-9]*") || path.matches("/api/admin/place-submissions/[1-9][0-9]*/photos"))) return true;
        if (method.equals("GET") && path.equals("/api/admin/auth/me")) return true;
        // 실제 제공하는 통합 제보 조회·검수 경로다.
        if (method.equals("GET") && path.matches("/api/admin/place-submissions(/[1-9][0-9]*)?")) return true;
        if (method.equals("POST") && path.matches("/api/admin/place-submissions/[1-9][0-9]*/(approve|reject)")) return true;
        // 운영/계정 관리는 권한 예약이며 실제 컨트롤러 구현 완료를 의미하지 않는다.
        if (method.equals("GET") && (path.equals("/api/admin/operations/status") || path.equals("/api/admin/operations/logs"))) {
            return role == AdminRole.OPERATOR || role == AdminRole.SUPER_ADMIN;
        }
        if (role == AdminRole.SUPER_ADMIN) {
            if (path.equals("/api/admin/accounts") && (method.equals("GET") || method.equals("POST"))) return true;
            if (method.equals("PATCH") && path.matches("/api/admin/accounts/[1-9][0-9]*/(role|status)")) return true;
        }
        return false;
    }
}
