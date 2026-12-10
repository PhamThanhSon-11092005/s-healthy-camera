package com.app_theo_doi_suc_khoe.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class SchedulingConfig {
    @Bean
    ThreadPoolTaskScheduler taskScheduler() {
        return scheduler(1, "shealthy-work-");
    }

    @Bean
    ThreadPoolTaskScheduler deliveryScheduler() {
        return scheduler(2, "shealthy-delivery-");
    }

    @Bean
    ThreadPoolTaskScheduler webRtcScheduler() {
        return scheduler(1, "shealthy-webrtc-");
    }

    private static ThreadPoolTaskScheduler scheduler(int poolSize, String prefix) {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(poolSize);
        scheduler.setThreadNamePrefix(prefix);
        return scheduler;
    }
}

