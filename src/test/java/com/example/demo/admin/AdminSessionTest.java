package com.example.demo.admin;

import com.example.demo.admin.config.AdminSecurityConfig;
import com.example.demo.admin.controller.AdminAuthController;
import com.example.demo.admin.entity.Admin;
import com.example.demo.admin.repository.AdminRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB 없이 실제 보안 필터를 통과시켜 세션·CSRF·비활성 계정 정책을 검증한다. */
@SpringJUnitConfig(AdminSessionTest.Config.class)
@WebAppConfiguration
class AdminSessionTest {
    @Configuration @EnableWebMvc
    @Import({AdminSecurityConfig.class, AdminAuthController.class, com.example.demo.admin.controller.AdminPlaceApprovalController.class, com.example.demo.admin.controller.AdminPlaceSubmissionQueryController.class, com.example.demo.common.exception.GlobalExceptionHandler.class})
    static class Config {
        @Bean com.example.demo.admin.service.AdminPlaceApprovalService approvals() { return mock(com.example.demo.admin.service.AdminPlaceApprovalService.class); }
        @Bean com.example.demo.admin.service.AdminPlaceSubmissionQueryService queries() { return mock(com.example.demo.admin.service.AdminPlaceSubmissionQueryService.class); }
        @Bean AdminRepository repository() { return mock(AdminRepository.class); }
        @Bean ObjectMapper mapper() { return JsonMapper.builder().build(); }
    }
    @Autowired WebApplicationContext context;
    @Autowired AdminRepository repository;
    @Autowired PasswordEncoder encoder;
    @Autowired com.example.demo.admin.service.AdminPlaceApprovalService approvals;
    @Autowired com.example.demo.admin.service.AdminPlaceSubmissionQueryService queries;
    MockMvc mvc;
    Admin admin;
    @BeforeEach void setup() {
        reset(repository, queries, approvals);
        admin = Admin.create("operator", encoder.encode("test-password"), "운영자");
        when(repository.findByLoginId("operator")).thenReturn(Optional.of(admin));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    @Test void approvalAcceptsOptionalBodyOnlyWithSessionAndCsrf() throws Exception {
        String path="/api/admin/place-submissions/7/approve";
        mvc.perform(post(path).with(csrf())).andExpect(status().isUnauthorized());
        var login=mvc.perform(post("/api/admin/auth/login").with(csrf())
                .param("loginId","operator").param("password","test-password")).andExpect(status().isOk()).andReturn();
        var session=(MockHttpSession)login.getRequest().getSession(false);
        mvc.perform(post(path).session(session)).andExpect(status().isForbidden());
        verifyNoInteractions(approvals);
        mvc.perform(post(path).session(session).with(csrf())).andExpect(status().isOk());
        verify(approvals).approve("operator",7L,null);
        mvc.perform(post(path).session(session).with(csrf()).contentType("application/json")
                .content("{\"name\":\"카페\",\"roadAddress\":\"주소\",\"latitude\":37.5,\"longitude\":127.0,\"sourceReference\":\"직접 확인\"}"))
                .andExpect(status().isOk());
        verify(approvals).approve(eq("operator"),eq(7L),argThat(b->b!=null && b.name().equals("카페")
                && b.latitude().compareTo(new java.math.BigDecimal("37.5"))==0));
    }
    @Test void submissionQueriesRequireSessionAndPassDefaultFilter() throws Exception {
        mvc.perform(get("/api/admin/place-submissions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/place-submissions/7")).andExpect(status().isUnauthorized());
        verifyNoInteractions(queries);
        var result = mvc.perform(post("/api/admin/auth/login").with(csrf())
                .param("loginId", "operator").param("password", "test-password"))
                .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        when(queries.list("operator","PENDING",0,20)).thenReturn(
                new com.example.demo.admin.service.AdminPlaceSubmissionQueryService.ListResult(java.util.List.of(),0,20,0,0,false));
        mvc.perform(get("/api/admin/place-submissions").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty()).andExpect(jsonPath("$.data.page").value(0));
        verify(queries).list("operator","PENDING",0,20);
        when(queries.detail("operator",7L)).thenThrow(new com.example.demo.common.exception.BusinessException(
                com.example.demo.common.exception.ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
        mvc.perform(get("/api/admin/place-submissions/7").session(session)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PLACE_SUBMISSION_NOT_FOUND"));
        mvc.perform(get("/api/admin/place-submissions").param("page","abc").session(session))
                .andExpect(status().isBadRequest());
        admin.disable();
        mvc.perform(get("/api/admin/place-submissions").session(session)).andExpect(status().isForbidden());
    }
    @Test void loginSessionAndLogout() throws Exception {
        mvc.perform(get("/api/admin/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/auth/login").param("loginId", "operator").param("password", "test-password"))
                .andExpect(status().isForbidden());
        var before = new MockHttpSession();
        var oldId = before.getId();
        var result = mvc.perform(post("/api/admin/auth/login").session(before).with(csrf())
                .param("loginId", "operator").param("password", "test-password"))
                .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        org.junit.jupiter.api.Assertions.assertNotEquals(oldId, session.getId());
        mvc.perform(get("/api/admin/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.loginId").value("operator"));
        mvc.perform(post("/api/admin/auth/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/auth/logout").session(session).with(csrf())).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertTrue(session.isInvalid());
    }
    @Test void wrongPasswordAndDisabledAccountAreRejected() throws Exception {
        mvc.perform(post("/api/admin/auth/login").with(csrf()).param("loginId", "operator").param("password", "wrong"))
                .andExpect(status().isUnauthorized());
        admin.disable();
        mvc.perform(post("/api/admin/auth/login").with(csrf()).param("loginId", "operator").param("password", "test-password"))
                .andExpect(status().isUnauthorized());
    }
    @Test void publicPostIsNotBlockedAndCsrfCanBeFetched() throws Exception {
        mvc.perform(post("/api/rooms")).andExpect(status().isNotFound()); // 이 테스트에는 RoomController가 없으나 보안은 통과한다.
        mvc.perform(get("/api/admin/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.data.token").isNotEmpty());
    }
    @Test void liveRoleChangesAndDefaultDeny() throws Exception {
        var result = mvc.perform(post("/api/admin/auth/login").with(csrf())
                .param("loginId", "operator").param("password", "test-password"))
                .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(get("/api/admin/operations/logs").session(session)).andExpect(status().isForbidden());
        admin.changeRole(com.example.demo.admin.entity.AdminRole.OPERATOR);
        mvc.perform(get("/api/admin/operations/logs").session(session)).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/accounts").session(session)).andExpect(status().isForbidden());
        admin.changeRole(com.example.demo.admin.entity.AdminRole.SUPER_ADMIN);
        mvc.perform(get("/api/admin/accounts").session(session)).andExpect(status().isNotFound());
        mvc.perform(post("/api/admin/operations/execute").session(session).with(csrf())).andExpect(status().isForbidden());
        admin.changeRole(com.example.demo.admin.entity.AdminRole.REVIEWER);
        mvc.perform(get("/api/admin/accounts").session(session)).andExpect(status().isForbidden());
        admin.disable();
        mvc.perform(get("/api/admin/auth/me").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/internal/secrets")).andExpect(status().isForbidden());
    }
    @Test void fiveFailuresReturn429AndBlockCorrectPassword() throws Exception {
        when(repository.findByLoginId("lock-test")).thenReturn(Optional.of(Admin.create("lock-test", encoder.encode("correct"), "잠금 테스트")));
        for(int i=0;i<4;i++) mvc.perform(post("/api/admin/auth/login").with(csrf())
                .param("loginId", "lock-test").param("password", "wrong")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/auth/login").with(csrf()).param("loginId", "lock-test").param("password", "wrong"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "900"));
        mvc.perform(post("/api/admin/auth/login").with(csrf()).param("loginId", "lock-test").param("password", "correct"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.error.code").value("ADMIN_LOGIN_LOCKED"));
    }
}


