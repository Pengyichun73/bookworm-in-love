package com.peng.tingshu.user.study;

import java.lang.annotation.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnProperty(prefix = "study", name = "enabled", havingValue = "true")
@interface StudyEnabled {}

@Component
@StudyEnabled
public record StudySettings(boolean statistics, boolean offlineSync, ZoneId zone) {
    public static final int METRIC_VERSION = 1;

    @org.springframework.beans.factory.annotation.Autowired
    public StudySettings(@Value("${study.statistics.enabled:false}") boolean statistics,
                         @Value("${study.offline-sync.enabled:false}") boolean offlineSync,
                         @Value("${listening.statistics.zone:Asia/Shanghai}") String zone) {
        this(statistics, offlineSync, ZoneId.of(zone));
    }

    Date expiresAfterDay(String day) {
        return Date.from(LocalDate.parse(day).plusDays(366).atStartOfDay(zone).toInstant());
    }
}
