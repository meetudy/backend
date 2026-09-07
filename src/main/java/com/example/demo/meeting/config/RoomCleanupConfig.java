package com.example.demo.meeting.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 자동 삭제를 명시적으로 켰을 때만 @Scheduled 메서드를 실행할 스케줄러를 등록한다. */
@Configuration
@ConditionalOnProperty(name = "app.room.cleanup-enabled", havingValue = "true")
@EnableScheduling
public class RoomCleanupConfig {}
