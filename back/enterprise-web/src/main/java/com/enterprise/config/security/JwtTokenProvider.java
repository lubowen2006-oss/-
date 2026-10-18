package com.enterprise.config.security;

import com.enterprise.entity.SysUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 签发与校验。
 * 密钥与有效期来自 app.security.jwt.*，密钥长度必须 >= 32 字节；
 * jjwt 会按密钥长度选择 HMAC 算法（32–47 字节 HS256，48–63 字节 HS384，>=64 字节 HS512）。
 *
 * <p>WO-05：token 增加 jti，用于登出黑名单；subject/uid/iat/exp 语义不变。</p>
 */
@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final long expirationMillis;

    public JwtTokenProvider(
            @Value("${app.security.jwt.secret}") String secret,
            @Value("${app.security.jwt.expiration-hours:8}") long hours) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMillis = hours * 3600_000L;
    }

    /**
     * 登录成功后签发 JWT：subject=username，uid=用户ID，jti=随机 UUID，带签发时间与过期时间。
     */
    public String generateToken(SysUser user) {
        Date now = new Date();
        return Jwts.builder()
                .subject(user.getUsername())
                .id(UUID.randomUUID().toString())
                .claim("uid", user.getId())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expirationMillis))
                .signWith(key)
                .compact();
    }

    /**
     * 校验签名与过期时间并返回 payload；签名错误/过期会抛出 JwtException。
     */
    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token).getPayload();
    }

    public String getUsername(String token) {
        return parse(token).getSubject();
    }

    public Long getUserId(String token) {
        Object uid = parse(token).get("uid");
        return uid instanceof Number n ? n.longValue() : null;
    }

    /**
     * 读取 jti；旧 token（WO-05 之前签发）没有 jti 时返回 null。
     */
    public String getJti(String token) {
        return parse(token).getId();
    }

    /**
     * 读取过期时间，用于计算黑名单 TTL。
     */
    public Date getExpiration(String token) {
        return parse(token).getExpiration();
    }
}
