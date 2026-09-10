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
    @Import({AdminSecurityConfig.class, AdminAuthController.class})
    static class Config {
        @Bean AdminRepository repository() { return mock(AdminRepository.class); }
        @Bean ObjectMapper mapper() { return JsonMapper.builder().build(); }
    }
    @Autowired WebApplicationContext context;
    @Autowired AdminRepository repository;
    @Autowired PasswordEncoder encoder;
    MockMvc mvc;
    Admin admin;
    @BeforeEach void setup() {
        reset(repository);
        admin = Admin.create("operator", encoder.encode("test-password"), "운영자");
        when(repository.findByLoginId("operator")).thenReturn(Optional.of(admin));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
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


