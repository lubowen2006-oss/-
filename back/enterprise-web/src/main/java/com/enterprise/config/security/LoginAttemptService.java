package com.enterprise.config.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * WO-05：登录失败限流。
 *
 * <p>Redis key：{@code ent:auth:login:fail:{username}}，值为失败次数，
 * 首次失败设置 300 秒 TTL；同一用户名 5 分钟内失败 5 次后拒绝第 6 次登录。</p>
 *
 * <p>Redis 不可用时 fail-open：不阻塞登录，只记 WARN。</p>
 */
@Slf4j
@Service
public class LoginAttemptService {

    /** 同一用户名允许的最大失败次数。 */
    private static final int MAX_FAILURES = 5;

    /** 失败次数统计窗口（秒）。 */
    private static final Duration WINDOW = Duration.ofSeconds(300);

    private static final String KEY_PREFIX = "ent:auth:login:fail:";

    private final StringRedisTemplate redisTemplate;

    public LoginAttemptService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 是否已达限流阈值（失败次数 >= 5）。Redis 异常时返回 false。
     */
    public boolean isBlocked(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }
        try {
            String value = redisTemplate.opsForValue().get(key(username));
            if (value == null) {
                return false;
            }
            return Integer.parseInt(value) >= MAX_FAILURES;
        } catch (NumberFormatException e) {
            return false;
        } catch (RuntimeException e) {
            log.warn("[auth] Redis 不可用，登录限流检查跳过（fail-open）cause={}",
                    e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * 记录一次登录失败：INCR；首次失败或 key 无 TTL 时补设 300 秒过期。
     */
    public void recordFailure(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        try {
            String key = key(username);
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, WINDOW);
            } else {
                Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
                if (ttl != null && ttl == -1L) {
                    // key 存在但未设置过期时间，补齐 TTL
                    redisTemplate.expire(key, WINDOW);
                }
            }
        } catch (RuntimeException e) {
            log.warn("[auth] Redis 不可用，登录失败计数跳过（fail-open）cause={}",
                    e.getClass().getSimpleName());
        }
    }

    /**
     * 登录成功后清零失败计数。
     */
    public void clear(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(key(username));
        } catch (RuntimeException e) {
            log.warn("[auth] Redis 不可用，登录失败计数清零跳过（fail-open）cause={}",
                    e.getClass().getSimpleName());
        }
    }

    private String key(String username) {
        return KEY_PREFIX + username;
    }
}
