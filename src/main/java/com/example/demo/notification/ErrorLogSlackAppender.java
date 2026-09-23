package com.example.demo.notification;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** 역할: ERROR 로그를 제한된 메모리 큐에 넣고 별도 스레드에서 Slack으로 전달한다. */
public final class ErrorLogSlackAppender extends AppenderBase<ILoggingEvent> {
    private static final String WORKER = "error-slack-worker";
    private static final long COOLDOWN = TimeUnit.MINUTES.toNanos(5);
    private static final Pattern URL = Pattern.compile("(?i)(?:https?|jdbc|amqps?)://[^\\s<>]+|jdbc:[^\\s<>]+");
    private static final Pattern SECRET = Pattern.compile(
            "(?im)(authorization|cookie|password|passwd|secret|token|api[-_]?key|webhook)[\\\"']?\\s*[:=]\\s*[^\\r\\n]+");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,}");
    private final Map<String, Long> lastSent = new HashMap<>();
    private final ThreadPoolExecutor worker;
    private final Consumer<String> sender;
    private final LongSupplier clock;
    private final String environment;
    private final List<String> secrets;

    ErrorLogSlackAppender(Consumer<String> sender, String environment, List<String> secrets) {
        this(sender, environment, secrets, System::nanoTime, 32);
    }

    ErrorLogSlackAppender(Consumer<String> sender, String environment, List<String> secrets,
                         LongSupplier clock, int capacity) {
        this.sender = sender;
        this.environment = environment;
        this.secrets = secrets.stream().filter(s -> s != null && !s.isBlank())
                .sorted((a, b) -> Integer.compare(b.length(), a.length())).toList();
        this.clock = clock;
        // CallerRunsPolicy를 쓰면 큐가 찼을 때 API 스레드가 Slack을 호출하므로 사용하지 않는다.
        this.worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(capacity), task -> {
                    var thread = new Thread(task, WORKER);
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (event.getLevel() != Level.ERROR || excluded(event)) return;
        long now = clock.getAsLong();
        // AppenderBase가 append를 직렬화하므로 확인과 등록 사이 중복 전송 경쟁이 없다.
        lastSent.entrySet().removeIf(entry -> now - entry.getValue() >= COOLDOWN);
        String key = fingerprint(event);
        if (lastSent.containsKey(key) || lastSent.size() >= 1024) return;
        String message = render(event);
        try {
            worker.execute(() -> {
                try {
                    sender.accept(message);
                } catch (RuntimeException failure) {
                    // 예외 원문에는 Webhook URL이 들어갈 수 있다. 재귀 알림 없이 고정 WARN만 남긴다.
                    LoggerFactory.getLogger(ErrorLogSlackAppender.class)
                            .warn("Error log Slack delivery failed; no retry, original log retained");
                }
            });
            // 성공 여부가 아닌 접수 시점부터 억제한다. Slack 장애 때도 호출 폭주를 막는다.
            lastSent.put(key, now);
        } catch (RejectedExecutionException fullOrStopped) {
            // 기존 콘솔 로그는 유지한다. 사용자 스레드는 대기하거나 직접 전송하지 않는다.
        }
    }

    private boolean excluded(ILoggingEvent event) {
        return WORKER.equals(Thread.currentThread().getName())
                || WORKER.equals(event.getThreadName())
                || event.getLoggerName().startsWith(ErrorLogSlackAppender.class.getName())
                || event.getLoggerName().startsWith(ErrorLogSlackConfig.class.getName())
                || event.getLoggerName().startsWith("jdk.internal.net.http");
    }

    private String fingerprint(ILoggingEvent event) {
        IThrowableProxy cause = event.getThrowableProxy();
        for (int depth = 0; cause != null && cause.getCause() != null && depth < 8; depth++) {
            cause = cause.getCause();
        }
        // 포맷 인자(ID 등)는 제외한다. 예외가 있으면 근본 원인의 발생 위치까지 구분한다.
        String origin = "";
        if (cause != null) {
            origin = cause.getClassName();
            var frames = cause.getStackTraceElementProxyArray();
            if (frames != null && frames.length > 0) origin += frames[0].getStackTraceElement();
        }
        return event.getLoggerName() + "|" + (cause == null ? clean(event.getMessage()) : origin);
    }

    private String render(ILoggingEvent event) {
        var text = new StringBuilder("[Meetudy ERROR]\n환경: ").append(clean(environment))
                .append("\n시각(UTC): ").append(Instant.ofEpochMilli(event.getTimeStamp()))
                .append("\n로그: ").append(clean(event.getLoggerName()))
                .append("\n스레드: ").append(clean(event.getThreadName()))
                .append("\n메시지: ").append(clean(event.getFormattedMessage()));
        var cause = event.getThrowableProxy();
        for (int depth = 0; cause != null && depth < 4; depth++, cause = cause.getCause()) {
            text.append(depth == 0 ? "\n예외: " : "\nCaused by: ")
                    .append(clean(cause.getClassName())).append(": ").append(clean(cause.getMessage()));
            var frames = cause.getStackTraceElementProxyArray();
            if (frames != null) {
                for (int i = 0; i < Math.min(6, frames.length); i++) {
                    text.append("\n  at ").append(clean(frames[i].getStackTraceElement().toString()));
                }
            }
        }
        text.append("\n[발췌 로그 · 같은 오류 5분간 억제 · 전체 내용은 서버 로그 확인]");
        return text.length() <= 3000 ? text.toString() : text.substring(0, 2950) + "\n[이하 생략 · 서버 로그 확인]";
    }

    private String clean(String raw) {
        if (raw == null) return "";
        String value = raw;
        for (String secret : secrets) value = value.replace(secret, "[REDACTED]");
        value = URL.matcher(value).replaceAll("[URL REDACTED]");
        value = SECRET.matcher(value).replaceAll("$1=[REDACTED]");
        value = EMAIL.matcher(value).replaceAll("[EMAIL REDACTED]");
        // 한 필드가 메시지 전체를 차지하지 않도록 제한한다. 마스킹을 먼저 해야 절단된 비밀이 안 남는다.
        return value.length() <= 700 ? value : value.substring(0, 700) + "…";
    }

    @Override
    public synchronized void stop() {
        super.stop();
        worker.shutdownNow();
        lastSent.clear();
    }
}
