package com.example.demo.notification;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 역할: jobId 메시지 계약과 처리 실패의 전파를 검증한다. */
class NotificationJobConsumerTest {
    private final NotificationJobConsumer.Handler handler = mock(NotificationJobConsumer.Handler.class);
    private final NotificationJobConsumer consumer = new NotificationJobConsumer(handler);
    private Message message(String body) { return new Message(body.getBytes(StandardCharsets.UTF_8)); }

    @Test
    void forwardsJobIdWithoutCompletingIt() {
        consumer.onMessage(message("{\"jobId\":42}"));
        verify(handler).handle(42);
    }

    @Test
    void rejectsInvalidContractWithoutCallingHandler() {
        for (var body : new String[]{"{}", "{\"jobId\":0}", "{\"jobId\":-1}", "{\"jobId\":\"42\"}",
                "{\"jobId\":9223372036854775808}", "{\"jobId\":42,\"other\":1}", "x".repeat(257)}) {
            assertEquals(com.example.demo.common.exception.ErrorCode.NOTIFICATION_MESSAGE_INVALID,
                    assertThrows(com.example.demo.common.exception.BusinessException.class,
                            () -> consumer.onMessage(message(body))).getErrorCode());
        }
        verifyNoInteractions(handler);
    }

    @Test
    void processingFailureIsPropagatedSoContainerDoesNotAcknowledgeSuccess() {
        var error = new IllegalStateException("processing interrupted");
        doThrow(error).when(handler).handle(42);
        assertSame(error, assertThrows(IllegalStateException.class, () -> consumer.onMessage(message("{\"jobId\":42}"))));
    }
}
