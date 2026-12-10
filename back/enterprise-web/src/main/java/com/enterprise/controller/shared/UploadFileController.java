package com.enterprise.controller.shared;

import com.enterprise.config.UploadProperties;
import com.enterprise.config.storage.MinioStorageService;
import com.enterprise.config.storage.OssStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 静态图片访问：保持 GET /uploads/** 不变（WO-12 不新增任何 mapping）。
 *
 * <p>先查本地历史文件（WO-06 之前的 uploads/ 目录），本地不存在时回退到 MinIO；
 * {@code /uploads/oss/...} 走 OSS 代理分支（私有 Bucket 唯一读取入口）。
 * 对象不存在返回 404，存储不可用返回 503（绝不返回 500）。</p>
 */
@Slf4j
@Tag(name = "静态文件下载", description = "已上传图片的静态资源访问")
@RestController
public class UploadFileController {

    private static final String PREFIX = "/uploads/";

    /** F1：禁止浏览器把响应内容当 HTML/脚本嗅探执行 */
    private static final String NOSNIFF = "nosniff";

    /** 拒绝编码后的 . / / \ NUL，防止 URL 编码绕过 */
    private static final Pattern UNSAFE_ENCODED = Pattern.compile("(?i)%(2e|2f|5c|00)");

    /** MinIO 对象 key 白名单：yyyyMMdd/<uuid>.<ext>，不含任何路径符号 */
    private static final Pattern SAFE_OBJECT_KEY =
            Pattern.compile("^\\d{8}/[0-9a-zA-Z-]{8,64}\\.(?:jpg|jpeg|png|gif|webp)$");

    /** WO-12：OSS 代理前缀（相对 /uploads/） */
    private static final String OSS_PREFIX = "oss/";

    /** WO-12：OSS 对象 key 白名单，固定 reimbursement/yyyyMMdd/<uuid>.<ext> */
    private static final Pattern SAFE_OSS_OBJECT_KEY = Pattern.compile(
            "^reimbursement/\\d{8}/[0-9a-zA-Z-]{8,64}\\.(?:jpg|jpeg|png|gif|webp)$");

    /** WO-12：私有报销凭证禁止共享缓存 */
    private static final String OSS_CACHE_CONTROL = "private, no-store";

    private static final int MAX_RELATIVE_PATH_LENGTH = 128;

    @Autowired
    private UploadProperties uploadProperties;

    @Autowired
    private MinioStorageService minioStorage;

    @Autowired
    private OssStorageService ossStorage;

    @Operation(summary = "下载已上传文件", description = "按 /uploads/日期目录/文件名 访问，先查本地历史文件，再从 MinIO 读取；"
            + "/uploads/oss/reimbursement/... 由后端代理私有 OSS 对象；对象不存在返回 404，存储不可用返回 503")
    @GetMapping("/uploads/**")
    public ResponseEntity<Resource> serveUpload(HttpServletRequest request) {
        String relativePath = resolveSafeRelativePath(request);
        if (relativePath == null) {
            // 路径非法（穿越/绝对路径/编码绕过）视为不存在，避免暴露任何本机文件
            return ResponseEntity.notFound().build();
        }

        // WO-12：oss/ 前缀走 OSS 代理分支，仍是同一个 GET /uploads/** mapping
        if (relativePath.startsWith(OSS_PREFIX)) {
            return serveOssObject(relativePath.substring(OSS_PREFIX.length()));
        }

        Path uploadRoot = uploadProperties.getAbsolutePath();
        Path file = uploadRoot.resolve(relativePath).normalize();
        if (file.startsWith(uploadRoot) && Files.isRegularFile(file)) {
            return localFileResponse(file);
        }

        // 只有形如 yyyyMMdd/uuid.ext 的安全 key 才回退到 MinIO
        if (!SAFE_OBJECT_KEY.matcher(relativePath).matches()) {
            return ResponseEntity.notFound().build();
        }

        try {
            MinioStorageService.StoredObject object = minioStorage.get(relativePath);
            // F1：忽略 MinIO metadata 中的 contentType，按扩展名收敛，防止旧对象回显 text/html
            return ResponseEntity.ok()
                    .contentType(resolveMediaType(relativePath))
                    .header(HttpHeaders.CACHE_CONTROL, "public, max-age=86400")
                    .header("X-Content-Type-Options", NOSNIFF)
                    .body(new ByteArrayResource(object.data()));
        } catch (MinioStorageService.StorageObjectNotFoundException e) {
            return ResponseEntity.notFound().build();
        } catch (MinioStorageService.StorageUnavailableException e) {
            // MinIO 故障：返回 503，绝不落到全局异常处理变成 500
            log.warn("MinIO 对象读取失败 objectKey={} exception={}",
                    relativePath, e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    /**
     * WO-12：私有 OSS 报销凭证代理读取。
     *
     * <p>key 必须命中 reimbursement/yyyyMMdd/&lt;uuid&gt;.&lt;ext&gt; 白名单；Content-Type
     * 只按扩展名生成，忽略 OSS metadata；响应禁止共享缓存并加 nosniff。</p>
     */
    private ResponseEntity<Resource> serveOssObject(String objectKey) {
        if (!SAFE_OSS_OBJECT_KEY.matcher(objectKey).matches()) {
            // 不记录非法 key 原文，避免把用户可控内容写入日志
            log.warn("OSS 代理请求被拒绝：对象 key 不符合白名单");
            return ResponseEntity.notFound().build();
        }
        if (!ossStorage.isEnabled()) {
            log.warn("OSS 未配置，无法代理读取报销凭证 objectKey={}", objectKey);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        try {
            OssStorageService.StoredObject object = ossStorage.get(objectKey);
            // 忽略 OSS metadata 的 Content-Type，按扩展名收敛
            return ResponseEntity.ok()
                    .contentType(resolveMediaType(objectKey))
                    .header(HttpHeaders.CACHE_CONTROL, OSS_CACHE_CONTROL)
                    .header("X-Content-Type-Options", NOSNIFF)
                    .body(new ByteArrayResource(object.data()));
        } catch (OssStorageService.StorageObjectNotFoundException e) {
            return ResponseEntity.notFound().build();
        } catch (OssStorageService.StorageUnavailableException e) {
            log.warn("OSS 对象读取失败 objectKey={} exception={}",
                    objectKey, e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }

    private ResponseEntity<Resource> localFileResponse(Path file) {
        Resource resource = new FileSystemResource(file);
        // F1：本地文件同样按扩展名收敛，不使用 probeContentType 或用户可控类型
        return ResponseEntity.ok()
                .contentType(resolveMediaType(file.getFileName().toString()))
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=86400")
                .header("X-Content-Type-Options", NOSNIFF)
                .body(resource);
    }

    /**
     * 从请求 URI 解析出安全的相对路径；任何可疑形式都返回 null。
     */
    private String resolveSafeRelativePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith(PREFIX)) {
            return null;
        }
        String raw = uri.substring(PREFIX.length());
        if (raw.isEmpty() || raw.length() > MAX_RELATIVE_PATH_LENGTH) {
            return null;
        }
        if (UNSAFE_ENCODED.matcher(raw).find()) {
            return null;
        }

        String decoded;
        try {
            decoded = URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null; // 非法百分号编码
        }

        if (decoded.isEmpty() || decoded.length() > MAX_RELATIVE_PATH_LENGTH) {
            return null;
        }
        if (decoded.contains("%")) {
            return null; // 二次编码
        }
        if (decoded.indexOf('\\') >= 0 || decoded.indexOf('\0') >= 0) {
            return null; // 反斜杠 / NUL
        }
        if (decoded.startsWith("/") || decoded.startsWith("~")) {
            return null; // 绝对路径 / 用户目录
        }
        if (decoded.contains("..")) {
            return null; // 路径穿越
        }
        if (decoded.contains(":") || decoded.contains("//")) {
            return null; // 盘符/协议/空段
        }
        return decoded;
    }

    /**
     * F1：只按扩展名映射图片类型，未知扩展名统一 application/octet-stream。
     * 绝不回显客户端或 MinIO metadata 中声明的 Content-Type。
     */
    private MediaType resolveMediaType(String fileName) {
        String extension = "";
        int dot = fileName.lastIndexOf('.');
        if (dot >= 0 && dot < fileName.length() - 1) {
            extension = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        return switch (extension) {
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "png" -> MediaType.IMAGE_PNG;
            case "gif" -> MediaType.IMAGE_GIF;
            case "webp" -> MediaType.parseMediaType("image/webp");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
    }
}
