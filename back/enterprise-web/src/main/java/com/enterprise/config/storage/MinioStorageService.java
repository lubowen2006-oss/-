package com.enterprise.config.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.ErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.Locale;

/**
 * MinIO 对象存储访问层。
 *
 * <p>只负责对象读写与异常归一化，不记录密钥与对象内容：日志最多包含 objectKey、
 * 大小、contentType 与异常类名。</p>
 *
 * <p>异常语义：</p>
 * <ul>
 *   <li>{@link StorageObjectNotFoundException}：对象/桶不存在（对应 HTTP 404）；</li>
 *   <li>{@link StorageUnavailableException}：连接失败、超时、权限或服务端错误（对应 HTTP 503 / 上传业务错误）。</li>
 * </ul>
 */
@Slf4j
@Service
public class MinioStorageService {

    private final MinioClient minioClient;
    private final MinioProperties properties;

    /**
     * bucket 就绪标记，避免每次上传都调用 bucketExists；调用失败时复位以便下次重试。
     */
    private volatile boolean bucketReady = false;

    public MinioStorageService(MinioClient minioClient, MinioProperties properties) {
        this.minioClient = minioClient;
        this.properties = properties;
    }

    /**
     * 流式写入对象。
     *
     * <p>F1：对象 metadata 只接受由上传端按扩展名生成、并经 magic bytes 校验的
     * 受信任图片 contentType，禁止使用 {@code MultipartFile.getContentType()}。</p>
     *
     * @param objectKey 形如 yyyyMMdd/&lt;uuid&gt;.&lt;ext&gt; 的安全相对路径
     * @param file      multipart 文件
     * @param contentType 受信任的图片类型（image/jpeg|png|gif|webp）
     */
    public void put(String objectKey, MultipartFile file, String contentType) {
        String trustedContentType = trustedImageContentType(contentType, objectKey);
        ensureBucket();
        try (InputStream in = file.getInputStream()) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .stream(in, file.getSize(), -1)
                    .contentType(trustedContentType)
                    .build());
            log.info("MinIO 对象写入成功 objectKey={} size={}bytes contentType={}",
                    objectKey, file.getSize(), trustedContentType);
        } catch (Exception e) {
            // 连接/超时类失败后复位标记，MinIO 恢复后下次上传会重新确认 bucket
            bucketReady = false;
            log.warn("MinIO 对象写入失败 objectKey={} size={}bytes exception={}",
                    objectKey, file.getSize(), e.getClass().getSimpleName());
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        }
    }

    /**
     * 读取对象：statObject 取 contentType/size，再流式读取全部字节（上限 5MB）。
     */
    public StoredObject get(String objectKey) {
        try {
            StatObjectResponse stat = minioClient.statObject(StatObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
            long size = stat.size();
            if (size <= 0) {
                throw new StorageObjectNotFoundException(objectKey);
            }
            if (size > properties.getMaxObjectSize()) {
                log.warn("MinIO 对象超过读取上限 objectKey={} size={}bytes limit={}bytes",
                        objectKey, size, properties.getMaxObjectSize());
                throw new StorageUnavailableException("对象大小超出读取上限", null);
            }

            String contentType = normalizeContentType(stat.contentType());

            try (GetObjectResponse response = minioClient.getObject(GetObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build())) {
                byte[] data = response.readAllBytes();
                return new StoredObject(data, contentType);
            }
        } catch (ErrorResponseException e) {
            String code = errorCode(e);
            if (isNotFoundCode(code)) {
                throw new StorageObjectNotFoundException(objectKey);
            }
            log.warn("MinIO 对象读取失败 objectKey={} code={} exception={}",
                    objectKey, code, e.getClass().getSimpleName());
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        } catch (StorageObjectNotFoundException | StorageUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.warn("MinIO 对象读取失败 objectKey={} exception={}",
                    objectKey, e.getClass().getSimpleName());
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        }
    }

    /**
     * 判断对象是否存在（不存在返回 false，服务不可用抛 {@link StorageUnavailableException}）。
     */
    public boolean exists(String objectKey) {
        try {
            minioClient.statObject(StatObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
            return true;
        } catch (ErrorResponseException e) {
            String code = errorCode(e);
            if (isNotFoundCode(code)) {
                return false;
            }
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        } catch (Exception e) {
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        }
    }

    /**
     * 删除对象（仅用于测试清理）。
     */
    public void delete(String objectKey) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
            log.info("MinIO 对象删除成功 objectKey={}", objectKey);
        } catch (Exception e) {
            log.warn("MinIO 对象删除失败 objectKey={} exception={}",
                    objectKey, e.getClass().getSimpleName());
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        }
    }

    /**
     * 幂等确认 bucket 存在；BucketAlreadyOwnedByYou/BucketAlreadyExists 视为成功。
     */
    private void ensureBucket() {
        if (bucketReady) {
            return;
        }
        String bucket = properties.getBucket();
        try {
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder()
                    .bucket(bucket)
                    .build());
            if (!exists) {
                try {
                    minioClient.makeBucket(MakeBucketArgs.builder()
                            .bucket(bucket)
                            .region(properties.getRegion())
                            .build());
                    log.info("MinIO bucket 创建成功 bucket={}", bucket);
                } catch (ErrorResponseException e) {
                    String code = errorCode(e);
                    if (!"BucketAlreadyOwnedByYou".equals(code) && !"BucketAlreadyExists".equals(code)) {
                        throw e;
                    }
                }
            }
            bucketReady = true;
        } catch (Exception e) {
            bucketReady = false;
            log.warn("MinIO bucket 检查失败 bucket={} exception={}", bucket, e.getClass().getSimpleName());
            throw new StorageUnavailableException("对象存储服务暂不可用", e);
        }
    }

    private static String errorCode(ErrorResponseException e) {
        ErrorResponse response = e.errorResponse();
        return response == null ? null : response.code();
    }

    private static boolean isNotFoundCode(String code) {
        return "NoSuchKey".equals(code) || "NoSuchBucket".equals(code);
    }

    private static String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        return contentType;
    }

    /**
     * F1：只允许受信任的图片类型写入对象 metadata。
     * 传入值不是 image/jpeg|png|gif|webp 时，按 objectKey 扩展名兜底生成，
     * 绝不回退到客户端声明的类型。
     */
    private static String trustedImageContentType(String contentType, String objectKey) {
        if (contentType != null) {
            String normalized = contentType.trim().toLowerCase(Locale.ROOT);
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
     * 读取结果：字节内容 + content-type。
     */
    public record StoredObject(byte[] data, String contentType) {
    }

    /**
     * 对象不存在（HTTP 404 语义）。
     */
    public static class StorageObjectNotFoundException extends RuntimeException {
        private final String objectKey;

        public StorageObjectNotFoundException(String objectKey) {
            super("对象不存在");
            this.objectKey = objectKey;
        }

        public String getObjectKey() {
            return objectKey;
        }
    }

    /**
     * 对象存储不可用（连接失败/超时/权限/服务端错误，HTTP 503 语义）。
     */
    public static class StorageUnavailableException extends RuntimeException {
        public StorageUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
