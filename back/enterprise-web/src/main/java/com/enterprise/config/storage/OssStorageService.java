package com.enterprise.config.storage;

import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.PutObjectResult;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * 阿里云 OSS 对象存储访问层（只承载报销凭证）。
 *
 * <p>Bucket 保持私有，对象只能由后端 {@code GET /uploads/**} 代理读取；本类不提供
 * 列表/删除/预签名 URL 能力。日志只包含 bucket、objectKey、大小、受信任类型、
 * ETag 与异常类名，绝不包含 AccessKey 或文件内容。</p>
 *
 * <p>异常语义：</p>
 * <ul>
 *   <li>{@link StorageObjectNotFoundException}：对象不存在（HTTP 404）；</li>
 *   <li>{@link StorageUnavailableException}：未配置、连接失败、超时、权限或服务端错误
 *       （上传业务错误 / HTTP 503）。</li>
 * </ul>
 */
@Slf4j
@Service
public class OssStorageService {

    /** 本单唯一允许的 OSS 业务前缀；头像等其它上传禁止进入 OSS。 */
    private static final String REIMBURSEMENT_PREFIX = "reimbursement/";

    private static final int MAX_CONNECTIONS = 20;

    private final OssProperties properties;
    private final String bucket;
    private final OSS ossClient;
    private final boolean enabled;

    /**
     * Spring 构造器：运行期加载凭证；只有凭证完整时才构建 OSS 客户端。
     */
    @Autowired
    public OssStorageService(OssProperties properties, OssCredentialsLoader credentialsLoader) {
        this(properties, credentialsLoader.load());
    }

    /**
     * 凭证构造器：凭证不完整时禁用，不创建任何客户端、不访问网络。
     */
    OssStorageService(OssProperties properties, OssCredentials credentials) {
        this.properties = properties;
        this.bucket = credentials != null && StringUtils.hasText(credentials.getBucket())
                ? credentials.getBucket() : properties.getBucket();
        boolean usable = credentials != null && credentials.isEnabled()
                && StringUtils.hasText(credentials.getEndpoint())
                && StringUtils.hasText(credentials.getBucket())
                && StringUtils.hasText(credentials.getAccessKeyId())
                && StringUtils.hasText(credentials.getAccessKeySecret());
        if (usable) {
            this.ossClient = buildClient(properties, credentials);
            this.enabled = true;
        } else {
            this.ossClient = null;
            this.enabled = false;
        }
        log.info("OssStorageService 初始化完成 enabled={} endpoint={} bucket={} "
                        + "connectTimeout={}ms readTimeout={}ms maxObjectSize={}bytes",
                enabled,
                credentials != null && StringUtils.hasText(credentials.getEndpoint())
                        ? credentials.getEndpoint() : properties.getEndpoint(),
                bucket, properties.getConnectTimeoutMs(), properties.getReadTimeoutMs(),
                properties.getMaxObjectSize());
    }

    /**
     * 测试注入点：直接注入 Mock OSS 客户端，不启动真实网络客户端。
     */
    OssStorageService(OssProperties properties, OSS ossClient) {
        this.properties = properties;
        this.bucket = properties.getBucket();
        this.ossClient = ossClient;
        this.enabled = ossClient != null;
    }

    /**
     * OSS 是否已配置可用（未配置时上传返回业务错误、代理返回 503）。
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 写入对象。不设置 ACL（继承 Bucket 私有），metadata 只接受按扩展名生成的
     * 受信任图片类型，绝不回显客户端声明的 Content-Type。
     *
     * @param objectKey 必须为 {@code reimbursement/yyyyMMdd/<uuid>.<ext>}
     */
    public void put(String objectKey, MultipartFile file, String contentType) {
        if (!enabled || ossClient == null) {
            throw new StorageUnavailableException("OSS 存储未配置", null);
        }
        if (objectKey == null || !objectKey.startsWith(REIMBURSEMENT_PREFIX)) {
            log.warn("OSS 对象写入被拒绝：key 不在 reimbursement/ 前缀 bucket={}", bucket);
            throw new StorageUnavailableException("OSS 仅允许报销凭证对象", null);
        }

        String trustedContentType = trustedImageContentType(contentType, objectKey);
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentType(trustedContentType);
        metadata.setContentLength(file.getSize());

        try (InputStream in = file.getInputStream()) {
            PutObjectResult result = ossClient.putObject(bucket, objectKey, in, metadata);
            String etag = result == null ? null : result.getETag();
            log.info("OSS 对象写入成功 bucket={} objectKey={} size={}bytes contentType={} etag={}",
                    bucket, objectKey, file.getSize(), trustedContentType, etag);
        } catch (Exception e) {
            log.warn("OSS 对象写入失败 bucket={} objectKey={} size={}bytes exception={} errorCode={}",
                    bucket, objectKey, file.getSize(), e.getClass().getSimpleName(), errorCode(e));
            throw new StorageUnavailableException("OSS 存储服务暂不可用", e);
        }
    }

    /**
     * 读取对象：拒绝超过 5MB 的对象，异常归一化为 NotFound / Unavailable。
     */
    public StoredObject get(String objectKey) {
        if (!enabled || ossClient == null) {
            throw new StorageUnavailableException("OSS 存储未配置", null);
        }

        OSSObject object = null;
        try {
            object = ossClient.getObject(bucket, objectKey);
            if (object == null || object.getObjectMetadata() == null) {
                throw new StorageUnavailableException("OSS 返回空对象", null);
            }
            ObjectMetadata metadata = object.getObjectMetadata();
            long size = metadata.getContentLength();
            if (size > properties.getMaxObjectSize()) {
                log.warn("OSS 对象超过读取上限 bucket={} objectKey={} size={}bytes limit={}bytes",
                        bucket, objectKey, size, properties.getMaxObjectSize());
                throw new StorageUnavailableException("对象大小超出读取上限", null);
            }

            byte[] data = readBounded(object.getObjectContent(), properties.getMaxObjectSize());
            if (data.length == 0) {
                throw new StorageObjectNotFoundException(objectKey);
            }
            return new StoredObject(data, normalizeContentType(metadata.getContentType()));
        } catch (OSSException e) {
            String code = e.getErrorCode();
            if (isNotFoundCode(code)) {
                throw new StorageObjectNotFoundException(objectKey);
            }
            log.warn("OSS 对象读取失败 bucket={} objectKey={} errorCode={} exception={}",
                    bucket, objectKey, code, e.getClass().getSimpleName());
            throw new StorageUnavailableException("OSS 存储服务暂不可用", e);
        } catch (StorageObjectNotFoundException | StorageUnavailableException e) {
            throw e;
        } catch (ClientException e) {
            log.warn("OSS 对象读取失败 bucket={} objectKey={} exception={}",
                    bucket, objectKey, e.getClass().getSimpleName());
            throw new StorageUnavailableException("OSS 存储服务暂不可用", e);
        } catch (Exception e) {
            log.warn("OSS 对象读取失败 bucket={} objectKey={} exception={}",
                    bucket, objectKey, e.getClass().getSimpleName());
            throw new StorageUnavailableException("OSS 存储服务暂不可用", e);
        } finally {
            closeQuietly(object);
        }
    }

    /**
     * 关闭客户端；Spring 容器销毁时调用。
     */
    @PreDestroy
    public void shutdown() {
        if (ossClient != null) {
            try {
                ossClient.shutdown();
                log.info("OSS 客户端已关闭 bucket={}", bucket);
            } catch (RuntimeException e) {
                log.warn("OSS 客户端关闭失败 bucket={} exception={}", bucket, e.getClass().getSimpleName());
            }
        }
    }

    private static OSS buildClient(OssProperties properties, OssCredentials credentials) {
        ClientBuilderConfiguration configuration = new ClientBuilderConfiguration();
        configuration.setConnectionTimeout((int) Math.max(1L, properties.getConnectTimeoutMs()));
        configuration.setSocketTimeout((int) Math.max(1L, properties.getReadTimeoutMs()));
        configuration.setConnectionRequestTimeout((int) Math.max(1L, properties.getConnectTimeoutMs()));
        configuration.setMaxConnections(MAX_CONNECTIONS);
        // 构造客户端不会发起网络请求；真实连接在 put/get 时才建立
        return new OSSClientBuilder().build(
                credentials.getEndpoint(),
                credentials.getAccessKeyId(),
                credentials.getAccessKeySecret(),
                configuration);
    }

    private static byte[] readBounded(InputStream in, long max) throws IOException {
        int limit = (int) Math.min(max + 1, Integer.MAX_VALUE);
        byte[] data = in.readNBytes(limit);
        if (data.length > max) {
            throw new StorageUnavailableException("对象大小超出读取上限", null);
        }
        return data;
    }

    private static void closeQuietly(OSSObject object) {
        if (object != null) {
            try {
                object.close();
            } catch (IOException e) {
                // 关闭失败不影响响应，忽略
            }
        }
    }

    private static String errorCode(Throwable e) {
        if (e instanceof OSSException ossException) {
            return ossException.getErrorCode();
        }
        return null;
    }

    private static boolean isNotFoundCode(String code) {
        return "NoSuchKey".equals(code) || "NoSuchBucket".equals(code);
    }

    private static String normalizeContentType(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return "application/octet-stream";
        }
        return contentType;
    }

    /**
     * 只允许受信任的图片类型写入 metadata；传入值不可信时按 objectKey 扩展名兜底。
     */
    private static String trustedImageContentType(String contentType, String objectKey) {
        if (StringUtils.hasText(contentType)) {
            String normalized = contentType.strip().toLowerCase(Locale.ROOT);
            if ("image/jpeg".equals(normalized) || "image/png".equals(normalized)
                    || "image/gif".equals(normalized) || "image/webp".equals(normalized)) {
                return normalized;
            }
        }
        int dot = objectKey == null ? -1 : objectKey.lastIndexOf('.');
        String extension = dot >= 0 ? objectKey.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            default -> "application/octet-stream";
        };
    }

    /**
     * 读取结果：字节内容 + OSS metadata 中的 Content-Type。
     */
    public record StoredObject(byte[] data, String contentType) {
    }

    /**
     * 对象不存在（HTTP 404 语义）。
     */
    public static class StorageObjectNotFoundException extends RuntimeException {
        private final String objectKey;

        public StorageObjectNotFoundException(String objectKey) {
            super("OSS 对象不存在");
            this.objectKey = objectKey;
        }

        public String getObjectKey() {
            return objectKey;
        }
    }

    /**
     * OSS 未配置/不可用（上传业务错误 / HTTP 503 语义）。
     */
    public static class StorageUnavailableException extends RuntimeException {
        public StorageUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
