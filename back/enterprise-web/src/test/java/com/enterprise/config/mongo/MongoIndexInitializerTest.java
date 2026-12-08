package com.enterprise.config.mongo;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.ApplicationArguments;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WO-09：Mongo 索引初始化纯单元测试（3 个索引 / Mongo 异常不抛）。
 */
@ExtendWith(MockitoExtension.class)
class MongoIndexInitializerTest {

    @Mock
    private MongoTemplate mongoTemplate;

    @Mock
    private IndexOperations indexOperations;

    @Mock
    private ApplicationArguments applicationArguments;

    private MongoIndexInitializer mongoIndexInitializer;

    @BeforeEach
    void setUp() {
        mongoIndexInitializer = new MongoIndexInitializer(mongoTemplate);
    }

    @Test
    @DisplayName("run 创建 TTL + userId/time + uri/time 三个索引")
    void shouldCreateThreeIndexes_whenRun() {
        when(mongoTemplate.indexOps(ApiAccessLog.class)).thenReturn(indexOperations);

        mongoIndexInitializer.run(applicationArguments);

        ArgumentCaptor<Index> captor = ArgumentCaptor.forClass(Index.class);
        verify(indexOperations, times(3)).ensureIndex(captor.capture());
        List<Index> indexes = captor.getAllValues();

        assertThat(indexes).extracting(index -> index.getIndexOptions().getString("name"))
                .containsExactly("ttl_timestamp", "idx_user_time", "idx_uri_time");

        Index ttlIndex = indexes.get(0);
        assertThat(ttlIndex.getIndexKeys()).isEqualTo(new Document("timestamp", 1));
        assertThat(ttlIndex.getIndexOptions().get("expireAfterSeconds")).isEqualTo(604800L);

        assertThat(indexes.get(1).getIndexKeys())
                .isEqualTo(new Document("userId", 1).append("timestamp", -1));
        assertThat(indexes.get(2).getIndexKeys())
                .isEqualTo(new Document("uri", 1).append("timestamp", -1));
    }

    @Test
    @DisplayName("Mongo 不可用时只 WARN，应用继续启动")
    void shouldSwallowException_whenMongoUnavailable() {
        when(mongoTemplate.indexOps(ApiAccessLog.class))
                .thenThrow(new RuntimeException("mongo down"));

        assertThatCode(() -> mongoIndexInitializer.run(applicationArguments))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("ensureIndex 抛异常时同样不向上抛出")
    void shouldSwallowException_whenEnsureIndexFails() {
        when(mongoTemplate.indexOps(ApiAccessLog.class)).thenReturn(indexOperations);
        when(indexOperations.ensureIndex(org.mockito.ArgumentMatchers.any(Index.class)))
                .thenThrow(new RuntimeException("index creation failed"));

        assertThatCode(() -> mongoIndexInitializer.run(applicationArguments))
                .doesNotThrowAnyException();
    }
}
