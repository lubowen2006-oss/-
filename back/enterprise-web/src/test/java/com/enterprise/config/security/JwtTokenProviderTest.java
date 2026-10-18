package com.enterprise.config.security;

import com.enterprise.entity.SysUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WO-09：JWT 签发/解析纯单元测试。
 *
 * <p>使用测试专用密钥（≥32 字节），不打印 token 内容。</p>
 */
class JwtTokenProviderTest {

    private static final String TEST_SECRET = "wo09-unit-test-secret-key-0123456789-abcdef";

    private final JwtTokenProvider tokenProvider = new JwtTokenProvider(TEST_SECRET, 8);

    private SysUser user() {
        SysUser user = new SysUser();
        user.setId(42L);
        user.setUsername("bob");
        user.setRole("admin");
        user.setStatus(1);
        return user;
    }

    @Test
    @DisplayName("生成的 JWT 为 header.payload.signature 三段")
    void shouldGenerateThreeSegmentToken_whenGenerateToken() {
        String token = tokenProvider.generateToken(user());

        assertThat(token).isNotBlank();
        assertThat(token.split("\\.")).hasSize(3);
    }

    @Test
    @DisplayName("payload 中 subject=username、uid=用户ID、jti 非空")
    void shouldCarrySubjectUidAndJti_whenParseGeneratedToken() {
        String token = tokenProvider.generateToken(user());

        Claims claims = tokenProvider.parse(token);

        assertThat(claims.getSubject()).isEqualTo("bob");
        assertThat(claims.get("uid", Number.class).longValue()).isEqualTo(42L);
        assertThat(claims.getId()).isNotBlank();
        assertThat(claims.getIssuedAt()).isNotNull();
        assertThat(claims.getExpiration()).isAfter(new Date());
    }

    @Test
    @DisplayName("getUsername/getUserId/getJti/getExpiration 与 parse 结果一致")
    void shouldReturnSameClaims_whenUseConvenienceGetters() {
        String token = tokenProvider.generateToken(user());

        assertThat(tokenProvider.getUsername(token)).isEqualTo("bob");
        assertThat(tokenProvider.getUserId(token)).isEqualTo(42L);
        assertThat(tokenProvider.getJti(token)).isEqualTo(tokenProvider.parse(token).getId());
        long expectedExpiry = System.currentTimeMillis() + 8 * 3600_000L;
        assertThat(tokenProvider.getExpiration(token).getTime())
                .isBetween(expectedExpiry - 60_000L, expectedExpiry + 60_000L);
    }

    @Test
    @DisplayName("每次签发 jti 都不同（登出黑名单依赖 jti 唯一）")
    void shouldGenerateUniqueJti_whenGenerateTwice() {
        JwtTokenProvider provider = new JwtTokenProvider(TEST_SECRET, 8);

        String first = provider.generateToken(user());
        String second = provider.generateToken(user());

        assertThat(provider.getJti(first)).isNotEqualTo(provider.getJti(second));
    }

    @Test
    @DisplayName("签名被篡改的 token 解析抛 JwtException")
    void shouldThrowJwtException_whenSignatureTampered() {
        String token = tokenProvider.generateToken(user());
        String[] parts = token.split("\\.");
        char firstChar = parts[2].charAt(0);
        char replacement = firstChar == 'A' ? 'B' : 'A';
        parts[2] = replacement + parts[2].substring(1);
        String tampered = String.join(".", parts);

        assertThatThrownBy(() -> tokenProvider.parse(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("格式非法的 token 解析抛 JwtException")
    void shouldThrowJwtException_whenTokenMalformed() {
        assertThatThrownBy(() -> tokenProvider.parse("not-a-jwt"))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("过期 token 解析抛 ExpiredJwtException")
    void shouldThrowExpiredJwtException_whenTokenExpired() {
        JwtTokenProvider expiredProvider = new JwtTokenProvider(TEST_SECRET, -1);
        String expiredToken = expiredProvider.generateToken(user());

        assertThatThrownBy(() -> expiredProvider.parse(expiredToken))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("不同密钥签发的 token 无法通过校验")
    void shouldThrowJwtException_whenSecretDiffers() {
        JwtTokenProvider otherProvider =
                new JwtTokenProvider("another-unit-test-secret-key-0123456789-xyz", 8);
        String token = otherProvider.generateToken(user());

        assertThatThrownBy(() -> tokenProvider.parse(token))
                .isInstanceOf(JwtException.class);
    }
}
