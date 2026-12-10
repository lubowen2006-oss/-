package com.enterprise.config.storage;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MinIO 对象存储配置（app.storage.minio.*）。
 *
 * <p>敏感字段（accessKey/secretKey）不参与 toString，避免密钥被写入日志或异常信息；
 * 生产环境必须通过 MINIO_ACCESS_KEY / MINIO_SECRET_KEY 环境变量覆盖默认值。</p>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.storage.minio")
public class MinioProperties {

    /**
     * MinIO 服务端点（仅本机/内网，不暴露公网）
     */
    private String endpoint = "http://127.0.0.1:9000";

    /**
     * 访问密钥，支持 MINIO_ACCESS_KEY 覆盖
     */
    private String accessKey = "minioadmin";

    /**
     * 私密密钥，支持 MINIO_SECRET_KEY 覆盖；禁止打印到日志/报告
     */
    private String secretKey = "minioadmin123";

    /**
     * 目标 bucket，默认 enterprise-uploads（private）
     */
    private String bucket = "enterprise-uploads";

    /**
     * 区域，MinIO 默认 us-east-1
     */
    private String region = "us-east-1";

    /**
     * 连接超时（毫秒）：MinIO 故障时快速失败，避免请求挂起
     */
    private long connectTimeoutMs = 3000L;

    /**
     * 读/写超时（毫秒）
     */
    private long readTimeoutMs = 5000L;

    /**
     * 单对象读取上限（字节），与上传 5MB 限制保持一致
     */
    private long maxObjectSize = 5L * 1024 * 1024;

    @Override
    public String toString() {
        return "MinioProperties{endpoint='" + endpoint + '\''
                + ", bucket='" + bucket + '\''
                + ", region='" + region + '\''
                + ", connectTimeoutMs=" + connectTimeoutMs
                + '}';
    }
}
