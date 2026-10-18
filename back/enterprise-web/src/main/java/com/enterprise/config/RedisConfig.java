package com.enterprise.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * WO-05：Spring Cache + Redis。
 *
 * <p>统一 key 前缀 {@code ent:cache:}，key 形如
 * {@code ent:cache:departmentList:enabled}。</p>
 *
 * <p>Redis 故障时由 {@link #errorHandler()} 以 WARN 记录并放行到数据库，
 * 不抛异常、不打 ERROR，接口不会 500。</p>
 */
@Configuration
@EnableCaching
public class RedisConfig implements CachingConfigurer {

    /** 缓存 key 统一前缀。 */
    public static final String CACHE_KEY_PREFIX = "ent:cache:";

    private static final Logger log = LoggerFactory.getLogger(RedisConfig.class);

    /**
     * 基础缓存配置：
     * <ul>
     *   <li>key 用 String，value 用带类型信息的 JSON（支持 List&lt;Department&gt; / List&lt;String&gt;）；</li>
     *   <li>不缓存 null；</li>
     *   <li>key 前缀固定为 ent:cache:{cacheName}:。</li>
     * </ul>
     */
    private RedisCacheConfiguration baseConfiguration() {
        return RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()
                .computePrefixWith(cacheName -> CACHE_KEY_PREFIX + cacheName + ":")
                .serializeKeysWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(redisValueSerializer()));
    }

    /**
     * value 序列化器：GenericJackson2JsonRedisSerializer + 受限的 polymorphic 白名单。
     * 只允许企业实体与 JDK 基础类型，避免反序列化任意类。
     */
    private RedisSerializer<Object> redisValueSerializer() {
        PolymorphicTypeValidator typeValidator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.enterprise.")
                .allowIfSubType("java.util.")
                .allowIfSubType("java.time.")
                .allowIfSubType("java.lang.")
                .build();

        ObjectMapper mapper = new ObjectMapper();
        // LocalDateTime 等 java.time 类型必须可序列化，且用 ISO 字符串而非时间戳
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        // 开启类型信息，保证 List<Department> 等泛型容器可以原样反序列化
        mapper.activateDefaultTyping(typeValidator,
                ObjectMapper.DefaultTyping.NON_FINAL, JsonTypeInfo.As.PROPERTY);
        return new GenericJackson2JsonRedisSerializer(mapper);
    }

    /**
     * RedisCacheManager：按缓存名设置 TTL（部门列表 10 分钟，其余 30 分钟）。
     */
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        RedisCacheConfiguration base = baseConfiguration();
        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(base)
                .withCacheConfiguration("departmentList", base.entryTtl(Duration.ofMinutes(10)))
                .withCacheConfiguration("departmentDetail", base.entryTtl(Duration.ofMinutes(30)))
                .withCacheConfiguration("announcementDetail", base.entryTtl(Duration.ofMinutes(30)))
                .withCacheConfiguration("userAuthorities", base.entryTtl(Duration.ofMinutes(30)))
                // WO-10A：假期额度缓存 30 分钟，扣减后按 userId:year 失效
                .withCacheConfiguration("leaveBalance", base.entryTtl(Duration.ofMinutes(30)))
                .build();
    }

    /**
     * 缓存读写异常处理：只记 WARN 并放行，业务自动回退数据库。
     */
    @Override
    @Bean
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
                log.warn("[cache] Redis 读取失败，回退数据库 cache={} key={} cause={}",
                        cache.getName(), key, exception.getClass().getSimpleName());
            }

            @Override
            public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
                log.warn("[cache] Redis 写入失败，忽略 cache={} key={} cause={}",
                        cache.getName(), key, exception.getClass().getSimpleName());
            }

            @Override
            public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
                log.warn("[cache] Redis 清除失败，忽略 cache={} key={} cause={}",
                        cache.getName(), key, exception.getClass().getSimpleName());
            }

            @Override
            public void handleCacheClearError(RuntimeException exception, Cache cache) {
                log.warn("[cache] Redis 清空失败，忽略 cache={} cause={}",
                        cache.getName(), exception.getClass().getSimpleName());
            }
        };
    }
}
