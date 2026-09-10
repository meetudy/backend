package com.example.demo.admin.service;

import com.example.demo.admin.config.AdminAccessPolicy;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.ReviewStatus;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 세션의 로그인 ID로 심사자를 확인하고, 잠근 제안을 한 번만 반려한다. */
@Service
public class AdminPlaceReviewService {
    private final AdminRepository admins;
    private final PlaceSubmissionRepository submissions;

    public AdminPlaceReviewService(AdminRepository admins, PlaceSubmissionRepository submissions) {
        this.admins = admins;
        this.submissions = submissions;
    }

    /** 잠금 조회와 상태 변경을 한 트랜잭션으로 묶어 중복 심사를 방지한다. */
    @Transactional
    public Reviewed reject(String loginId, Long id, RejectRequest request) {
        if (id == null || id <= 0 || request == null || request.reason() == null
                || request.reason().isBlank() || request.reason().length() > 500) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        if (loginId == null) throw new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED);
        var reviewer = admins.findByLoginId(loginId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED));
        if (!reviewer.isActive() || !AdminAccessPolicy.allows(reviewer.getRole(), "POST",
                "/api/admin/place-submissions/" + id + "/reject")) {
            throw new BusinessException(ErrorCode.ADMIN_FORBIDDEN);
        }
        var submission = submissions.findForReview(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
        submission.reject(reviewer, request.reason().strip());
        // 조회한 엔티티는 영속 상태이므로 커밋 시 변경 감지가 UPDATE를 실행한다.
        return new Reviewed(submission.getId(), submission.getStatus());
    }

    public record RejectRequest(String reason) {}
    public record Reviewed(Long id, ReviewStatus status) {}
}
