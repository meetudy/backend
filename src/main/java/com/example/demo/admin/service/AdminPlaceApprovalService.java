package com.example.demo.admin.service;

import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.exception.*;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.CuratedPlaceStationService;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.math.BigDecimal;

/** 제보 잠금과 공통 식별자 잠금으로 기본정보 보완·승인·병합을 직렬화한다. */
@Service
public class AdminPlaceApprovalService {
    private final AdminRepository admins;
    private final PlaceSubmissionRepository submissions;
    private final PlaceSubmissionLookupRepository lookups;
    private final CuratedPlaceRepository places;
    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final CuratedPlaceStationService stations;
    public AdminPlaceApprovalService(AdminRepository admins, PlaceSubmissionRepository submissions,
            PlaceSubmissionLookupRepository lookups, CuratedPlaceRepository places, JdbcTemplate jdbc,
            EntityManager em, CuratedPlaceStationService stations) {
        this.admins=admins; this.submissions=submissions; this.lookups=lookups; this.places=places;
        this.jdbc=jdbc; this.em=em; this.stations=stations;
    }
    @Transactional
    public AdminPlaceReviewService.Reviewed approve(String loginId, Long id) {
        return approve(loginId, id, null);
    }
    @Transactional
    public AdminPlaceReviewService.Reviewed approve(String loginId, Long id, BasicInformation basic) {
        if (loginId == null) throw new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED);
        var admin=admins.findByLoginId(loginId).orElseThrow(()->new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED));
        if (!admin.isActive()) throw new BusinessException(ErrorCode.ADMIN_FORBIDDEN);
        if (id == null || id <= 0) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        var s=submissions.findForReview(id).orElseThrow(()->new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
        if (s.getStatus()!=ReviewStatus.PENDING) throw new BusinessException(ErrorCode.PLACE_SUBMISSION_ALREADY_REVIEWED);
        if (basic != null) basic = basic.validated();
        String kakao=s.getSubmittedKakaoPlaceId();
        if (kakao==null) throw unavailable();
        // UNIQUE + upsert는 같은 외부 ID의 동시 승인에서도 식별자를 하나만 만든다.
        jdbc.update("INSERT INTO place_identity(kakao_place_id) VALUES (?) ON DUPLICATE KEY UPDATE kakao_place_id=VALUES(kakao_place_id)",kakao);
        Long identity=jdbc.queryForObject("SELECT id FROM place_identity WHERE kakao_place_id=? FOR UPDATE",Long.class,kakao);
        var existing=places.findIdentityForApproval(identity);
        CuratedPlace place;
        boolean created=existing.isEmpty();
        if (created) {
            if (basic != null) {
                place=CuratedPlace.createReviewRequired(basic.name(),basic.roadAddress(),BasicSourceType.DIRECT,
                        basic.sourceReference(),LocalDateTime.now());
                place.identify(em.getReference(PlaceIdentity.class,identity),s.getSubmittedKakaoPlaceUrl(),basic.latitude(),basic.longitude());
                place.activate();
            } else {
            var l=lookups.findById(id).filter(x->x.getStatus()==PlaceLookupStatus.MATCHED).orElseThrow(AdminPlaceApprovalService::unavailable);
            if (l.getMatchedName()==null || l.getMatchedName().length()>100 || l.getMatchedRoadAddress()==null
                    || l.getMatchedRoadAddress().length()>200 || l.getLatitude()==null || l.getLongitude()==null) throw unavailable();
            place=CuratedPlace.createReviewRequired(l.getMatchedName(),l.getMatchedRoadAddress(),BasicSourceType.PUBLIC_DATA,
                    l.getPublicPlaceId(),LocalDateTime.now());
            place.identify(em.getReference(PlaceIdentity.class,identity),s.getSubmittedKakaoPlaceUrl(),l.getLatitude(),l.getLongitude());
            place.activate();
            }
        } else {
            place=existing.get();
            if (place.getVisibilityStatus()!=PlaceVisibilityStatus.ACTIVE) throw unavailable();
            if (basic != null) place.correctBasicInformation(basic.name(),basic.roadAddress(),
                    basic.latitude(),basic.longitude(),basic.sourceReference());
        }
        place.applyApprovedFacilities(s.getPowerLevel(),s.getSeatLevel(),s.getWifiStatus(),s.getReservationStatus(),s.getSizeLevel());
        place.applyApprovedDescription(s.getSubmittedDescription());
        places.saveAndFlush(place);
        if (created) stations.connectNew(place);
        else if (basic != null) stations.reconnect(place);
        s.approve(admin,place);
        return new AdminPlaceReviewService.Reviewed(s.getId(),s.getStatus());
    }
    private static BusinessException unavailable() { return new BusinessException(ErrorCode.INVALID_PLACE_SUBMISSION,
            "신규 장소는 공공데이터 또는 관리자 확인 기본정보가 필요하며 숨김 장소의 재공개는 별도 검토해야 한다"); }

    /** 다섯 필드를 모두 받아 서로 다른 출처의 주소·좌표가 섞이지 않게 한다. */
    public record BasicInformation(String name, String roadAddress, BigDecimal latitude,
                                   BigDecimal longitude, String sourceReference) {
        BasicInformation validated() {
            return new BasicInformation(text(name,100),text(roadAddress,200),coordinate(latitude,90),
                    coordinate(longitude,180),text(sourceReference,500));
        }
        private static String text(String value,int max) {
            if (value == null || value.isBlank()) throw invalid();
            String result=value.strip();
            if (result.codePointCount(0,result.length())>max) throw invalid();
            return result;
        }
        private static BigDecimal coordinate(BigDecimal value,int limit) {
            if (value==null || value.abs().compareTo(BigDecimal.valueOf(limit))>0
                    || value.stripTrailingZeros().scale()>7) throw invalid();
            return value;
        }
        private static BusinessException invalid() {
            return new BusinessException(ErrorCode.INVALID_PLACE_SUBMISSION,"장소명·주소·유효한 좌표·확인 근거를 모두 입력해야 한다");
        }
    }
}
