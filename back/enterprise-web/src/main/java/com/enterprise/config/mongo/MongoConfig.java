package com.enterprise.config.mongo;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * MongoDB 访问日志线程池配置。
 *
 * <p>有界队列（core=2 / max=8 / queue=1000），拒绝策略只 WARN 并丢弃，
 * 保证 Mongo 故障时不会阻塞 Controller 请求线程、也不会无限排队。</p>
 */
@Slf4j
@Configuration
public class MongoConfig {

    public static final String ACCESS_LOG_EXECUTOR = "accessLogExecutor";

    @Bean(name = ACCESS_LOG_EXECUTOR)
    public ThreadPoolTaskExecutor accessLogExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("mongo-access-");
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("Mongo 访问日志线程池已满，丢弃本次访问日志（active={} queueSize={}）",
                        pool.getActiveCount(), pool.getQueue().size()));
        // 关闭时最多等待 3s，超时丢弃，避免停机被 Mongo 故障拖住
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(3);
        return executor;
    }
}
