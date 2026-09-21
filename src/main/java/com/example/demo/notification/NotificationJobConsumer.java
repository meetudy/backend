package com.example.demo.notification;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 역할: 발행자의 jobId 메시지를 처리기에 전달한다. Slack 호출과 DB 완료를 대신하지 않는다.
 * 처리기가 반환한 뒤에만 컨테이너가 ACK한다. 예외는 컨테이너가 거절하여 DLQ로 격리한다.
 */
public class NotificationJobConsumer implements MessageListener {
    // 현재 발행자는 숫자 ID 하나만 전송한다. 추가 필드·잘린 메시지·음수는 처리하지 않는다.
    private static final Pattern BODY = Pattern.compile("\\s*\\{\\s*\"jobId\"\\s*:\\s*([1-9][0-9]{0,18})\\s*}\\s*");
    private final Handler handler;

    public NotificationJobConsumer(Handler handler) { this.handler = handler; }

    @Override
    public void onMessage(Message message) {
        if (message.getBody().length > 256) throw new BusinessException(ErrorCode.NOTIFICATION_MESSAGE_INVALID);
        var match = BODY.matcher(new String(message.getBody(), StandardCharsets.UTF_8));
        if (!match.matches()) throw new BusinessException(ErrorCode.NOTIFICATION_MESSAGE_INVALID);
        long jobId;
        try { jobId = Long.parseLong(match.group(1)); }
        catch (NumberFormatException ex) { throw new BusinessException(ErrorCode.NOTIFICATION_MESSAGE_INVALID); }
        handler.handle(jobId);
    }

    /**
     * 정상 반환은 큐에서 제거해도 된다는 의미다. 이후 처리기는 DB 완료/재시도 저장 후 반환해야 한다.
     * 예외는 격리한다. DB에 남은 미완료 작업만 스케줄러가 기한 내 다시 발행한다.
     */
    @FunctionalInterface
    public interface Handler { void handle(long jobId); }
}
