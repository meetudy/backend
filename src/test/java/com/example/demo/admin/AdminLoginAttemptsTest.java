package com.example.demo.admin;

import com.example.demo.admin.config.AdminLoginAttempts;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.*;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 5번째 실패, 만료 경계, 성공 초기화, 동시 대입 차단을 실제 대기 없이 검증한다. */
class AdminLoginAttemptsTest {
    final AuthenticationProvider delegate = mock(AuthenticationProvider.class);
    final AtomicLong now = new AtomicLong(0);
    final Clock clock = new Clock() {
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return Instant.ofEpochMilli(now.get()); }
    };
    final AdminLoginAttempts limiter = new AdminLoginAttempts(delegate, clock);
    final UsernamePasswordAuthenticationToken input = UsernamePasswordAuthenticationToken.unauthenticated("operator", "secret");

    @Test void fifthFailureLocksEvenCorrectPasswordUntilExactExpiry() {
        doThrow(new BadCredentialsException("wrong")).when(delegate).authenticate(input);
        for (int i=0;i<4;i++) assertThrows(BadCredentialsException.class, () -> limiter.authenticate(input));
        assertThrows(AdminLoginAttempts.Limited.class, () -> limiter.authenticate(input));
        doReturn(input).when(delegate).authenticate(input);
        now.set(899999);
        assertThrows(AdminLoginAttempts.Limited.class, () -> limiter.authenticate(input));
        now.set(900000);
        assertSame(input, limiter.authenticate(input));
    }
    @Test void successResetsFailures() {
        doThrow(new BadCredentialsException("wrong")).when(delegate).authenticate(input);
        for(int i=0;i<4;i++) assertThrows(BadCredentialsException.class, () -> limiter.authenticate(input));
        doReturn(input).when(delegate).authenticate(input);
        limiter.authenticate(input);
        doThrow(new BadCredentialsException("wrong")).when(delegate).authenticate(input);
        assertThrows(BadCredentialsException.class, () -> limiter.authenticate(input));
    }
    @Test void concurrentFailuresCannotBypassLimit() throws Exception {
        doThrow(new BadCredentialsException("wrong")).when(delegate).authenticate(input);
        try (var pool = Executors.newFixedThreadPool(10)) {
            var jobs = new java.util.ArrayList<Future<?>>();
            for(int i=0;i<10;i++) jobs.add(pool.submit(() -> {
                try { limiter.authenticate(input); } catch (org.springframework.security.core.AuthenticationException expected) {}
            }));
            for(var job: jobs) job.get();
        }
        verify(delegate,times(5)).authenticate(input);
    }
}

