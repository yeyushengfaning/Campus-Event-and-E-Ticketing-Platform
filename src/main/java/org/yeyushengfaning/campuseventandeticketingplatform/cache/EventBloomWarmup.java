package org.yeyushengfaning.campuseventandeticketingplatform.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时预热已发布活动布隆过滤器；失败只记录日志，不阻断启动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventBloomWarmup implements ApplicationRunner {

    private final EventBloomFilter eventBloomFilter;

    @Override
    public void run(ApplicationArguments args) {
        try {
            eventBloomFilter.warmup();
        } catch (Exception e) {
            log.warn("活动布隆过滤器启动预热失败（不影响启动）: {}", e.getMessage());
        }
    }
}
