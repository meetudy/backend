package com.example.demo.admin.config;

import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import java.time.Clock;
import java.text.Normalizer;
import java.util.*;

/** 단일 서버용 인증 실패 제한. 인증 실행까지 잠금으로 묶어 동시 요청이 5회 제한을 넘지 못하게 한다. */
public final class AdminLoginAttempts implements AuthenticationProvider {
    private static final long WINDOW = 15 * 60 * 1000L;
    private static final int MAX_KEYS = 10000;
    private final AuthenticationProvider delegate;
    private final Clock clock;
    private final Map<String, Attempt> attempts = new HashMap<>();
    public AdminLoginAttempts(AuthenticationProvider delegate, Clock clock) { this.delegate = delegate; this.clock = clock; }

    // 소수 운영자용으로 인증을 직렬화한다. 다중 서버/고트래픽에서는 공유 저장소의 원자적 제한으로 전환해야 한다.
    @Override public synchronized Authentication authenticate(Authentication authentication) throws AuthenticationException {
        long now = clock.millis();
        attempts.entrySet().removeIf(e -> e.getValue().until <= now);
        String key = Normalizer.normalize(authentication.getName().trim(), Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        if (key.length() > 100) throw new BadCredentialsException("Invalid credentials");
        Attempt previous = attempts.get(key);
        if (previous != null && previous.count >= 5) throw new Limited(seconds(previous.until - now));
        // 임의 ID로 메모리를 채워도 기존 잠금을 퇴거시키지 않는다.
        if (previous == null && attempts.size() >= MAX_KEYS) throw new Limited(60);
        try {
            Authentication result = delegate.authenticate(authentication);
            attempts.remove(key);
            return result;
        } catch (BadCredentialsException | AccountStatusException failure) {
            int count = previous == null ? 1 : previous.count + 1;
            attempts.put(key, new Attempt(count, clock.millis() + WINDOW));
            if (count >= 5) throw new Limited(900);
            throw failure;
        }
    }
    private static long seconds(long millis) { return Math.max(1, (millis + 999) / 1000); }
    @Override public boolean supports(Class<?> type) { return delegate.supports(type); }
    private record Attempt(int count, long until) {}
    public static final class Limited extends AuthenticationException {
        private final long retryAfter;
        public Limited(long retryAfter) { super("Too many authentication attempts"); this.retryAfter = retryAfter; }
        public long retryAfter() { return retryAfter; }
    }
}
