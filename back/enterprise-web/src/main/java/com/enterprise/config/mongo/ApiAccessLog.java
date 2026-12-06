package com.enterprise.config.mongo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * API 访问日志文档（MongoDB：enterprise_logs.api_access_logs）。
 *
 * <p>只保存访问元数据，<b>不包含</b>请求体、响应体、headers、Authorization、token、密码。
 * {@code query} 只保存 {@code WebLogAspect.maskQuery} 脱敏后的结果。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "api_access_logs")
public class ApiAccessLog {

    @Id
    private String id;

    private String traceId;

    private String method;

    private String uri;

    /** 已脱敏的查询串；无查询串时为 "-"。 */
    private String query;

    private Long userId;

    private String role;

    private Integer code;

    private Long costMs;

    private String clientIp;

    private Instant timestamp;
}
