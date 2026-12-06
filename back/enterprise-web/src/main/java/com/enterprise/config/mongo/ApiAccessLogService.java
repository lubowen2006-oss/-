package com.enterprise.config.mongo;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

/**
 * API 访问日志异步写入。
 *
 * <p>提交动作只入有界线程池，Controller 请求线程不做任何 Mongo I/O；
 * Mongo 不可用/线程池拒绝时只记 WARN，绝不向 Controller 抛出。</p>
 */
@Slf4j
@Service
public class ApiAccessLogService {

    private final ApiAccessLogRepository repository;
    private final ThreadPoolTaskExecutor executor;

    public ApiAccessLogService(ApiAccessLogRepository repository,
                               @Qualifier(MongoConfig.ACCESS_LOG_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.repository = repository;
        this.executor = executor;
    }

    public void saveAsync(ApiAccessLog accessLog) {
        if (accessLog == null) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    repository.save(accessLog);
                } catch (RuntimeException e) {
                    log.warn("Mongo 访问日志写入失败 traceId={} uri={} cause={}",
                            accessLog.getTraceId(), accessLog.getUri(), safeCause(e));
                }
            });
        } catch (TaskRejectedException e) {
            log.warn("Mongo 访问日志被线程池拒绝 traceId={} uri={}",
                    accessLog.getTraceId(), accessLog.getUri());
        } catch (RuntimeException e) {
            log.warn("Mongo 访问日志提交失败 traceId={} uri={} cause={}",
                    accessLog.getTraceId(), accessLog.getUri(), safeCause(e));
        }
    }

    /**
     * 只输出异常类型与简要原因；如消息中带连接串，整体打码，避免 URI 中的密码落日志。
     */
    static String safeCause(Throwable e) {
        String message = e.getMessage() == null ? "" : e.getMessage();
        String sanitized = message.replaceAll("(?i)mongodb(?:\\+srv)?://[^\\s,;}\\)]*", "mongodb://***");
        if (sanitized.length() > 300) {
            sanitized = sanitized.substring(0, 300) + "...";
        }
        return e.getClass().getSimpleName() + (sanitized.isBlank() ? "" : ": " + sanitized);
    }
}
