package com.enterprise.config.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * WO-05：JWT 登出黑名单。
 *
 * <p>Redis key：{@code ent:auth:blacklist:{jti}}，value 固定为 {@code "1"}，
 * TTL = token 剩余有效期（秒）。只存 jti，绝不存 token 原文。</p>
 *
 * <p>Redis 不可用时 fail-open：校验返回 false、写入忽略，均只记 WARN。</p>
 */
@Slf4j
@Service
public class TokenBlacklistService {

    private static final String KEY_PREFIX = "ent:auth:blacklist:";
    private static final String BLACKLISTED_VALUE = "1";

    private final StringRedisTemplate redisTemplate;

    public TokenBlacklistService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 注销当前 token：写入黑名单，TTL 为剩余有效期；ttlSeconds <= 0 时不写。
     */
    public void revoke(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank() || ttlSeconds <= 0) {
            return;
        }
        try {
            redisTemplate.opsForValue()
                    .set(KEY_PREFIX + jti, BLACKLISTED_VALUE, Duration.ofSeconds(ttlSeconds));
        } catch (RuntimeException e) {
            // fail-open：Redis 故障时注销暂时失效，但接口不报错
            log.warn("[auth] Redis 不可用，登出黑名单写入失败（fail-open）cause={}",
                    e.getClass().getSimpleName());
        }
    }

    /**
     * 判断 jti 是否已被注销。Redis 异常时返回 false（fail-open），只记 WARN。
     */
    public boolean isBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(KEY_PREFIX + jti));
        } catch (RuntimeException e) {
            log.warn("[auth] Redis 不可用，登出黑名单校验跳过（fail-open）cause={}",
                    e.getClass().getSimpleName());
            return false;
        }
    }
}
