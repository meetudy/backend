package com.example.demo.notification;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 역할: 네트워크 없이 전송 성공·실패를 지정하고 받은 집계를 기록하는 테스트 전송기. */
public class FakeNotificationSender implements NotificationJobHandler.Sender {
    private final List<NotificationJobHandler.Summary> received = new CopyOnWriteArrayList<>();
    private volatile boolean successful = true;
    public void succeed(boolean successful) { this.successful = successful; }
    public List<NotificationJobHandler.Summary> received() { return List.copyOf(received); }
    @Override
    public boolean send(NotificationJobHandler.Summary summary) {
        received.add(summary);
        return successful;
    }
}
