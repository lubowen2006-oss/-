package com.enterprise.config.storage;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 阿里云 OSS 配置（app.storage.oss.*）。
 *
 * <p>只保存非敏感配置；AccessKey 由 {@link OssCredentialsLoader} 在运行期从环境变量或
 * credentials 文件加载，绝不写入 yml、日志或 toString。</p>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.storage.oss")
public class OssProperties {

    /**
     * OSS 服务端点（华北2/北京），支持 OSS_ENDPOINT 覆盖
     */
    private String endpoint = "https://oss-cn-beijing.aliyuncs.com";

    /**
     * 目标 Bucket，默认 wangyanshi（私有），支持 OSS_BUCKET 覆盖
     */
    private String bucket = "wangyanshi";

    /**
     * 凭证文件路径，支持 OSS_CREDENTIALS_FILE 覆盖；
     * 默认相对于后端工作目录（项目代码/back）
     */
    private String credentialsFile = "../../_runtime/oss/credentials.txt";

    /**
     * 连接超时（毫秒）：OSS 故障时快速失败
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

    /**
     * 绝不输出任何 AccessKey；只输出端点、Bucket 与超时。
     */
    @Override
    public String toString() {
        return "OssProperties{endpoint='" + endpoint + '\''
                + ", bucket='" + bucket + '\''
                + ", credentialsFile='" + credentialsFile + '\''
                + ", connectTimeoutMs=" + connectTimeoutMs
                + ", readTimeoutMs=" + readTimeoutMs
                + ", maxObjectSize=" + maxObjectSize
                + '}';
    }
}
