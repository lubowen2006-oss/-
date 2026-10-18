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
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：登录失败限流纯单元测试（5 次阈值 / TTL / 清零 / fail-open）。
 */
@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {

    private static final String KEY_PREFIX = "ent:auth:login:fail:";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private LoginAttemptService loginAttemptService;

    @BeforeEach
    void setUp() {
        loginAttemptService = new LoginAttemptService(redisTemplate);
    }

    private String key(String username) {
        return KEY_PREFIX + username;
    }

    @Test
    @DisplayName("失败次数达到 5 时 isBlocked 返回 true")
    void shouldBlock_whenFailuresReachThreshold() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(key("alice"))).thenReturn("5");

        assertThat(loginAttemptService.isBlocked("alice")).isTrue();
    }

    @Test
    @DisplayName("失败次数超过 5 时仍为 true")
    void shouldBlock_whenFailuresExceedThreshold() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(key("alice"))).thenReturn("9");

        assertThat(loginAttemptService.isBlocked("alice")).isTrue();
    }

    @Test
    @DisplayName("失败次数低于 5 时不限流")
    void shouldNotBlock_whenFailuresBelowThreshold() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(key("alice"))).thenReturn("4");

        assertThat(loginAttemptService.isBlocked("alice")).isFalse();
    }

    @Test
    @DisplayName("没有失败记录时不限流")
    void shouldNotBlock_whenNoFailureRecord() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(key("alice"))).thenReturn(null);

        assertThat(loginAttemptService.isBlocked("alice")).isFalse();
    }

    @Test
    @DisplayName("记录值不是数字时按未限流处理")
    void shouldNotBlock_whenCounterMalformed() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(key("alice"))).thenReturn("not-a-number");

        assertThat(loginAttemptService.isBlocked("alice")).isFalse();
    }

    @Test
    @DisplayName("首次失败 INCR 后设置 300 秒 TTL")
    void shouldSetTtl_whenFirstFailure() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(key("alice"))).thenReturn(1L);

        loginAttemptService.recordFailure("alice");

        verify(valueOperations).increment(key("alice"));
        verify(redisTemplate).expire(key("alice"), Duration.ofSeconds(300));
    }

    @Test
    @DisplayName("后续失败发现 TTL=-1 时补设 300 秒")
    void shouldRepairMissingTtl_whenSubsequentFailure() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(key("alice"))).thenReturn(2L);
        when(redisTemplate.getExpire(key("alice"), TimeUnit.SECONDS)).thenReturn(-1L);

        loginAttemptService.recordFailure("alice");

        verify(redisTemplate).expire(key("alice"), Duration.ofSeconds(300));
    }

    @Test
    @DisplayName("已有 TTL 的后续失败不重置窗口")
    void shouldKeepExistingTtl_whenSubsequentFailure() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(key("alice"))).thenReturn(3L);
        when(redisTemplate.getExpire(key("alice"), TimeUnit.SECONDS)).thenReturn(120L);

        loginAttemptService.recordFailure("alice");

        verify(redisTemplate, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("登录成功清零失败计数")
    void shouldDeleteCounter_whenLoginSucceeds() {
        loginAttemptService.clear("alice");

        verify(redisTemplate).delete(key("alice"));
    }

    @Test
    @DisplayName("用户名为空时不操作 Redis")
    void shouldDoNothing_whenUsernameBlank() {
        assertThat(loginAttemptService.isBlocked(null)).isFalse();
        assertThat(loginAttemptService.isBlocked(" ")).isFalse();
        loginAttemptService.recordFailure(" ");
        loginAttemptService.clear(null);

        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("Redis 查询异常时 isBlocked fail-open 返回 false")
    void shouldFailOpen_whenIsBlockedHitsRedisError() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenThrow(new RuntimeException("redis down"));

        assertThat(loginAttemptService.isBlocked("alice")).isFalse();
    }

    @Test
    @DisplayName("Redis INCR 异常时 recordFailure 不抛出")
    void shouldFailOpen_whenRecordFailureHitsRedisError() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(anyString())).thenThrow(new RuntimeException("redis down"));

        assertThatCode(() -> loginAttemptService.recordFailure("alice"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Redis delete 异常时 clear 不抛出")
    void shouldFailOpen_whenClearHitsRedisError() {
        when(redisTemplate.delete(anyString())).thenThrow(new RuntimeException("redis down"));

        assertThatCode(() -> loginAttemptService.clear("alice")).doesNotThrowAnyException();
    }
}
