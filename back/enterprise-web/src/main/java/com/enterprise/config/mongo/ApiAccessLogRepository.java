package com.enterprise.config.mongo;

import org.springframework.data.mongodb.repository.MongoRepository;

/**
 * API 访问日志仓库。只做写入，不对外暴露查询接口。
 */
public interface ApiAccessLogRepository extends MongoRepository<ApiAccessLog, String> {
}
