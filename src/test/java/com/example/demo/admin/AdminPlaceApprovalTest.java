package com.example.demo.admin;
import com.example.demo.admin.entity.*;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.admin.service.AdminPlaceApprovalService;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.CuratedPlaceStationService;
import com.example.demo.common.exception.*;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.time.LocalDateTime;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
/** 승인 시 부분 갱신·중복 처리 차단·누락 자료 및 권한 차단을 확인한다. */
class AdminPlaceApprovalTest {
 AdminPlaceApprovalService.BasicInformation manual() {
  return new AdminPlaceApprovalService.BasicInformation(" 확인 카페 "," 확인 주소 ",
    new java.math.BigDecimal("37.5"),new java.math.BigDecimal("127.0")," 매장 공식 안내 직접 확인 ");
 }
 @Test void manualInformationAllowsApprovalWithoutPublicMatch() {
  var s=setup();
  service.approve("admin",1L,manual());
  var p=s.getResolvedCuratedPlace();
  assertThat(s.getStatus()).isEqualTo(ReviewStatus.APPROVED);
  assertThat(p.getName()).isEqualTo("확인 카페");
  assertThat(p.getBasicSourceType()).isEqualTo(BasicSourceType.DIRECT);
  assertThat(p.getBasicSourceReference()).isEqualTo("매장 공식 안내 직접 확인");
  assertThat(p.getLatitude()).isEqualByComparingTo("37.5");
  verifyNoInteractions(lookups);
  verify(stations).connectNew(p);
 }
 @Test void correctionUpdatesExistingPlaceAndRecalculatesItsLinks() {
  var s=setup();
  var p=CuratedPlace.createReviewRequired("기존","주소",BasicSourceType.PUBLIC_DATA,"123",LocalDateTime.now());
  p.activate();p.applyApprovedDescription("기존 설명");
  when(places.findIdentityForApproval(9L)).thenReturn(Optional.of(p));
  service.approve("admin",1L,manual());
  assertThat(s.getResolvedCuratedPlace()).isSameAs(p);
  assertThat(p.getName()).isEqualTo("확인 카페");
  assertThat(p.getDescription()).isEqualTo("기존 설명");
  verify(stations).reconnect(p);
  verify(stations,never()).connectNew(any());
 }
 @Test void incompleteOrInvalidCorrectionDoesNotWrite() {
  var s=setup();
  var valid=manual();
  var invalid=List.of(
    new AdminPlaceApprovalService.BasicInformation(null,valid.roadAddress(),valid.latitude(),valid.longitude(),valid.sourceReference()),
    new AdminPlaceApprovalService.BasicInformation("x","x",new java.math.BigDecimal("90.1"),valid.longitude(),"x"),
    new AdminPlaceApprovalService.BasicInformation("x","x",valid.latitude(),new java.math.BigDecimal("180.1"),"x"),
    new AdminPlaceApprovalService.BasicInformation("x","x",new java.math.BigDecimal("37.12345678"),valid.longitude(),"x"),
    new AdminPlaceApprovalService.BasicInformation("x","x",valid.latitude(),valid.longitude()," "),
    new AdminPlaceApprovalService.BasicInformation("x".repeat(101),"x",valid.latitude(),valid.longitude(),"x"));
  for(var basic:invalid) assertThatThrownBy(()->service.approve("admin",1L,basic))
    .isInstanceOfSatisfying(BusinessException.class,e->assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_PLACE_SUBMISSION));
  assertThat(s.getStatus()).isEqualTo(ReviewStatus.PENDING);
  verifyNoInteractions(jdbc,places,lookups,stations);
 }
 @Test void manualInformationCannotRepublishHiddenPlace() {
  var s=setup();
  var p=CuratedPlace.createReviewRequired("기존","주소",BasicSourceType.DIRECT,"직접",LocalDateTime.now());p.hide();
  when(places.findIdentityForApproval(9L)).thenReturn(Optional.of(p));
  assertThatThrownBy(()->service.approve("admin",1L,manual())).isInstanceOf(BusinessException.class);
  assertThat(p.getName()).isEqualTo("기존");
  assertThat(s.getStatus()).isEqualTo(ReviewStatus.PENDING);
 }
 final AdminRepository admins=mock(AdminRepository.class);
 final PlaceSubmissionRepository submissions=mock(PlaceSubmissionRepository.class);
 final PlaceSubmissionLookupRepository lookups=mock(PlaceSubmissionLookupRepository.class);
 final CuratedPlaceRepository places=mock(CuratedPlaceRepository.class);
 final JdbcTemplate jdbc=mock(JdbcTemplate.class);
 final CuratedPlaceStationService stations=mock(CuratedPlaceStationService.class);
 final AdminPlaceApprovalService service=new AdminPlaceApprovalService(admins,submissions,lookups,places,jdbc,mock(EntityManager.class),stations);
 PlaceSubmission setup() {
  when(admins.findByLoginId("admin")).thenReturn(Optional.of(Admin.create("admin","unused","검수자")));
  var s=PlaceSubmission.anonymousKakao("123","https://place.map.kakao.com/123")
    .facilities(null,null,ReportedAvailabilityStatus.UNAVAILABLE,null,null).build();
  when(submissions.findForReview(1L)).thenReturn(Optional.of(s));
  when(jdbc.queryForObject(anyString(),eq(Long.class),eq("123"))).thenReturn(9L);
  return s;
 }
 @Test void approvalUpdatesOnlySubmittedValuesAndPreservesDescriptionWhenBlank() {
  var s=setup();
  var p=CuratedPlace.createReviewRequired("기존","주소",BasicSourceType.DIRECT,"직접",LocalDateTime.now());
  p.activate();p.applyApprovedDescription("기존 설명");
  p.applyApprovedFacilities(null,null,ReportedAvailabilityStatus.AVAILABLE,null,null);
  when(places.findIdentityForApproval(9L)).thenReturn(Optional.of(p));
  service.approve("admin",1L);
  assertThat(p.getWifiStatus()).isEqualTo(AvailabilityStatus.UNAVAILABLE);
  assertThat(p.getDescription()).isEqualTo("기존 설명");
  assertThat(p.getPowerLevel()).isEqualTo(PowerLevel.UNKNOWN);
  assertThat(s.getStatus()).isEqualTo(ReviewStatus.APPROVED);
  assertThat(s.getResolvedCuratedPlace()).isSameAs(p);
  verifyNoInteractions(stations);
  assertThatThrownBy(()->service.approve("admin",1L)).isInstanceOfSatisfying(BusinessException.class,
    e->assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PLACE_SUBMISSION_ALREADY_REVIEWED));
 }
 @Test void newDescriptionReplacesOnlyAfterApproval() {
  var s=setup(); s.describe("새 설명");
  var p=CuratedPlace.createReviewRequired("기존","주소",BasicSourceType.DIRECT,"직접",LocalDateTime.now());p.activate();
  when(places.findIdentityForApproval(9L)).thenReturn(Optional.of(p));
  assertThat(p.getDescription()).isNull(); service.approve("admin",1L); assertThat(p.getDescription()).isEqualTo("새 설명");
 }
 @Test void missingBasicInformationLeavesPendingAndDoesNotSavePlace() {
  var s=setup();
  assertThatThrownBy(()->service.approve("admin",1L)).isInstanceOf(BusinessException.class);
  assertThat(s.getStatus()).isEqualTo(ReviewStatus.PENDING);
  verify(places,never()).saveAndFlush(any());
 }
 @Test void unauthenticatedCannotReadSubmission() {
  assertThatThrownBy(()->service.approve(null,1L)).isInstanceOf(BusinessException.class);
  verifyNoInteractions(submissions,jdbc,places);
 }
}
