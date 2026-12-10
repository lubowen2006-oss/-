package com.enterprise.config.mongo;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 启动时幂等创建 API 访问日志索引。
 *
 * <p>TTL：{@code timestamp} 7 天（604800s）；
 * 复合索引：{@code {userId:1, timestamp:-1}}、{@code {uri:1, timestamp:-1}}。
 * Mongo 不可用时只 WARN，应用仍正常启动。</p>
 */
@Slf4j
@Component
public class MongoIndexInitializer implements ApplicationRunner {

    private static final long TTL_SECONDS = 604800L;

    private final MongoTemplate mongoTemplate;

    public MongoIndexInitializer(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            IndexOperations indexOps = mongoTemplate.indexOps(ApiAccessLog.class);
            indexOps.ensureIndex(new Index().on("timestamp", Sort.Direction.ASC)
                    .named("ttl_timestamp")
                    .expire(Duration.ofSeconds(TTL_SECONDS)));
            indexOps.ensureIndex(new Index().on("userId", Sort.Direction.ASC)
                    .on("timestamp", Sort.Direction.DESC)
                    .named("idx_user_time"));
            indexOps.ensureIndex(new Index().on("uri", Sort.Direction.ASC)
                    .on("timestamp", Sort.Direction.DESC)
                    .named("idx_uri_time"));
            log.info("Mongo 访问日志索引就绪 collection=api_access_logs ttl={}s indexes=ttl_timestamp,idx_user_time,idx_uri_time",
                    TTL_SECONDS);
        } catch (RuntimeException e) {
            // Mongo 停机时不影响应用启动；恢复后索引仍在（首次成功启动时已创建）
            log.warn("Mongo 访问日志索引初始化失败（Mongo 可能不可用，应用继续启动） cause={}",
                    ApiAccessLogService.safeCause(e));
        }
    }
}
