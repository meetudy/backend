package com.example.demo.admin;

import com.example.demo.admin.entity.*;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.admin.service.AdminPlaceReviewService;
import com.example.demo.common.exception.*;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 반려 권한·상태 전이·입력 경계를 검증한다. 실제 DB 잠금 경합 검증은 아니다. */
class AdminPlaceReviewServiceTest {
    final AdminRepository admins = mock(AdminRepository.class);
    final PlaceSubmissionRepository submissions = mock(PlaceSubmissionRepository.class);
    final AdminPlaceReviewService service = new AdminPlaceReviewService(admins, submissions);
    final AdminPlaceReviewService.RejectRequest request = new AdminPlaceReviewService.RejectRequest(" 확인 불가 ");

    @Test void everyRoleCanRejectButCannotReviewTwice() {
        for (var role : AdminRole.values()) {
            var admin = Admin.create("reviewer", "hash", "검수자");
            admin.changeRole(role);
            var submission = PlaceSubmission.anonymousKakao("123", "https://place.map.kakao.com/123")
                    .facilities(ReportedPowerLevel.FEW, null, null, null, null).build();
            when(admins.findByLoginId("reviewer")).thenReturn(Optional.of(admin));
            when(submissions.findForReview(1L)).thenReturn(Optional.of(submission));
            assertEquals(ReviewStatus.REJECTED, service.reject("reviewer", 1L, request).status());
            assertSame(admin, submission.getReviewedByAdmin());
            assertEquals("확인 불가", submission.getRejectionReason());
            assertEquals(ErrorCode.PLACE_SUBMISSION_ALREADY_REVIEWED,
                    assertThrows(BusinessException.class, () -> service.reject("reviewer", 1L, request)).getErrorCode());
        }
    }

    @Test void disabledAdminCannotLoadSubmission() {
        var admin = Admin.create("reviewer", "hash", "검수자");
        admin.disable();
        when(admins.findByLoginId("reviewer")).thenReturn(Optional.of(admin));
        assertEquals(ErrorCode.ADMIN_FORBIDDEN,
                assertThrows(BusinessException.class, () -> service.reject("reviewer", 1L, request)).getErrorCode());
        verifyNoInteractions(submissions);
    }

    @Test void missingSubmissionAndInvalidReasonAreRejected() {
        when(admins.findByLoginId("reviewer")).thenReturn(Optional.of(Admin.create("reviewer", "hash", "검수자")));
        assertEquals(ErrorCode.PLACE_SUBMISSION_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.reject("reviewer", 1L, request)).getErrorCode());
        for (String reason : new String[]{null, "   ", "가".repeat(501)}) {
            assertEquals(ErrorCode.INVALID_PARAMETER, assertThrows(BusinessException.class,
                    () -> service.reject("reviewer", 1L, new AdminPlaceReviewService.RejectRequest(reason))).getErrorCode());
        }
    }
}
