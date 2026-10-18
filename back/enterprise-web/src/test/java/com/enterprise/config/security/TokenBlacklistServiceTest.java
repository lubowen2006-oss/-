package com.enterprise.config.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：JWT 登出黑名单纯单元测试（mock Redis，不连接真实 Redis）。
 */
@ExtendWith(MockitoExtension.class)
class TokenBlacklistServiceTest {

    private static final String KEY_PREFIX = "ent:auth:blacklist:";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private TokenBlacklistService tokenBlacklistService;

    @BeforeEach
    void setUp() {
        tokenBlacklistService = new TokenBlacklistService(redisTemplate);
    }

    @Test
    @DisplayName("revoke 写入 key=前缀+jti、value=1、TTL=剩余秒数")
    void shouldWriteKeyWithTtl_whenRevoke() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        tokenBlacklistService.revoke("jti-100", 3600L);

        verify(valueOperations).set(
                eq(KEY_PREFIX + "jti-100"), eq("1"), eq(Duration.ofSeconds(3600L)));
    }

    @Test
    @DisplayName("ttl<=0 时不写 Redis")
    void shouldNotWrite_whenTtlNotPositive() {
        tokenBlacklistService.revoke("jti-100", 0L);
        tokenBlacklistService.revoke("jti-101", -5L);

        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("jti 为空时不写 Redis")
    void shouldNotWrite_whenJtiBlank() {
        tokenBlacklistService.revoke(null, 60L);
        tokenBlacklistService.revoke("  ", 60L);

        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("key 存在时 isBlacklisted 返回 true")
    void shouldReturnTrue_whenJtiInBlacklist() {
        when(redisTemplate.hasKey(KEY_PREFIX + "jti-1")).thenReturn(true);

        assertThat(tokenBlacklistService.isBlacklisted("jti-1")).isTrue();
        verify(redisTemplate).hasKey(KEY_PREFIX + "jti-1");
    }

    @Test
    @DisplayName("key 不存在时 isBlacklisted 返回 false")
    void shouldReturnFalse_whenJtiNotBlacklisted() {
        when(redisTemplate.hasKey(KEY_PREFIX + "jti-2")).thenReturn(false);

        assertThat(tokenBlacklistService.isBlacklisted("jti-2")).isFalse();
    }

    @Test
    @DisplayName("jti 为空时 isBlacklisted 返回 false 且不查 Redis")
    void shouldReturnFalse_whenJtiBlank() {
        assertThat(tokenBlacklistService.isBlacklisted(null)).isFalse();
        assertThat(tokenBlacklistService.isBlacklisted(" ")).isFalse();

        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("Redis 写入异常时 revoke fail-open，不抛出")
    void shouldFailOpen_whenRevokeHitsRedisError() {
        when(redisTemplate.opsForValue()).thenThrow(new RuntimeException("redis down"));

        assertThatCode(() -> tokenBlacklistService.revoke("jti-3", 600L))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Redis 查询异常时 isBlacklisted fail-open 返回 false")
    void shouldFailOpen_whenCheckHitsRedisError() {
        when(redisTemplate.hasKey(anyString())).thenThrow(new RuntimeException("redis down"));

        assertThat(tokenBlacklistService.isBlacklisted("jti-4")).isFalse();
    }

    @Test
    @DisplayName("set 抛异常同样被吞掉")
    void shouldSwallow_whenSetThrows() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        org.mockito.Mockito.doThrow(new RuntimeException("write failed"))
                .when(valueOperations).set(anyString(), anyString(), any(Duration.class));

        assertThatCode(() -> tokenBlacklistService.revoke("jti-5", 60L))
                .doesNotThrowAnyException();
    }
}
