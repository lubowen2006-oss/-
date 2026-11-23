package com.enterprise.config.storage;

/**
 * OSS 运行期凭证（内存对象）。
 *
 * <p>AccessKeyId / AccessKeySecret 只在进程内存中存在；{@link #toString()} 完全脱敏，
 * 任何日志、异常或测试断言都不得输出真实值。</p>
 */
public final class OssCredentials {

    private final String endpoint;
    private final String bucket;
    private final String accessKeyId;
    private final String accessKeySecret;
    private final boolean enabled;

    public OssCredentials(String endpoint, String bucket,
                          String accessKeyId, String accessKeySecret, boolean enabled) {
        this.endpoint = endpoint;
        this.bucket = bucket;
        this.accessKeyId = accessKeyId;
        this.accessKeySecret = accessKeySecret;
        this.enabled = enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getBucket() {
        return bucket;
    }

    public String getAccessKeyId() {
        return accessKeyId;
    }

    public String getAccessKeySecret() {
        return accessKeySecret;
    }

    /**
     * endpoint/bucket/accessKeyId/accessKeySecret 四项均非空时才允许启用 OSS。
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 完全不输出 AccessKey 明/密文，避免凭证进入日志、异常栈或报告。
     */
    @Override
    public String toString() {
        return "OssCredentials{endpoint='" + endpoint + '\''
                + ", bucket='" + bucket + '\''
                + ", accessKeyId='***'"
                + ", accessKeySecret='***'"
                + ", enabled=" + enabled
                + '}';
    }
}
