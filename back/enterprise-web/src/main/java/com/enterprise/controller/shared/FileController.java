package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.config.UploadProperties;
import com.enterprise.config.storage.MinioStorageService;
import com.enterprise.config.storage.OssStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 图片上传：校验规则与响应结构保持不变，默认写入 MinIO，返回的 url/path 仍是 /uploads/...。
 *
 * <p>WO-12：新增可选 {@code storage} 参数（minio 默认 / oss）；只有报销凭证传 oss，
 * 对象 key 固定 {@code reimbursement/yyyyMMdd/<uuid>.<ext>}，代理路径为
 * {@code /uploads/oss/reimbursement/...}。头像等其它上传不传 storage，仍走 MinIO。</p>
 *
 * <p>F1 加固：不信任客户端声明的 Content-Type；按扩展名生成受信任类型，
 * 并在写入前校验文件头（magic bytes）。内容与扩展名不符直接拒绝，
 * 避免上传 HTML/脚本伪装成图片造成存储型 XSS / Content-Type 混淆。</p>
 */
@Slf4j
@Tag(name = "文件上传", description = "图片上传，支持 jpg/jpeg/png/gif/webp，单文件上限 5MB")
@RestController
@RequestMapping("/api/file")
public class FileController {

    /** 读取文件头长度：WEBP 需要 12 字节（RIFF....WEBP） */
    private static final int SIGNATURE_READ_LENGTH = 12;

    @Autowired
    private UploadProperties uploadProperties;

    @Autowired
    private MinioStorageService minioStorage;

    @Autowired
    private OssStorageService ossStorage;

    @Operation(summary = "上传图片", description = "form-data 上传 file 字段，校验扩展名与文件签名后写入对象存储；"
            + "storage 可选 minio（默认，头像等）或 oss（仅报销凭证），返回可访问的 url 与相对 path")
    @PostMapping("/upload")
    public Result<?> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "storage", required = false, defaultValue = "minio") String storage) {
        // WO-12：storage 只允许 minio/oss；其它值直接业务错误，不落任何存储
        String targetStorage = storage == null ? "minio" : storage.trim().toLowerCase(Locale.ROOT);
        if (!"minio".equals(targetStorage) && !"oss".equals(targetStorage)) {
            log.warn("图片上传失败：不支持的存储类型 storage={}", storage);
            return Result.error("不支持的文件存储类型");
        }

        if (file == null || file.isEmpty()) {
            log.warn("图片上传失败：文件为空");
            return Result.error("请选择要上传的图片");
        }

        String originalName = file.getOriginalFilename();
        if (!StringUtils.hasText(originalName) || !originalName.contains(".")) {
            log.warn("图片上传失败：文件名无效");
            return Result.error("文件名无效");
        }

        String extension = originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        Set<String> allowed = new HashSet<>(Arrays.asList(uploadProperties.getAllowedTypes().split(",")));
        if (!allowed.contains(extension)) {
            log.warn("图片上传失败：不支持的扩展名 extension={}", extension);
            return Result.error("仅支持上传图片：" + uploadProperties.getAllowedTypes());
        }

        if (file.getSize() > 5 * 1024 * 1024) {
            log.warn("图片上传失败：文件过大 extension={} size={}bytes", extension, file.getSize());
            return Result.error("图片大小不能超过5MB");
        }

        // F1：文件头必须与扩展名对应的真实图片签名一致，否则不落对象/不写本地
        if (!hasValidImageSignature(file, extension)) {
            log.warn("图片上传失败：文件内容不是有效图片 extension={} size={}bytes",
                    extension, file.getSize());
            return Result.error("文件内容不是有效图片");
        }

        // F1：只使用按扩展名生成的受信任类型，忽略 MultipartFile.getContentType()
        String trustedContentType = trustedImageContentType(extension);
        String dateDir = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + extension;

        if ("oss".equals(targetStorage)) {
            // WO-12：报销凭证固定 reimbursement/ 前缀；OSS 失败返回 HTTP 200 + 业务错误，不 500
            String objectKey = "reimbursement/" + dateDir + "/" + fileName;
            try {
                ossStorage.put(objectKey, file, trustedContentType);
            } catch (OssStorageService.StorageUnavailableException e) {
                log.warn("报销凭证上传失败：OSS 不可用 objectKey={} exception={}",
                        objectKey, e.getClass().getSimpleName());
                return Result.error("报销凭证存储服务暂不可用，请稍后重试");
            } catch (RuntimeException e) {
                // 兜底：OSS 分支任何运行时异常都归一化为业务错误，避免 500
                log.warn("报销凭证上传失败：OSS 异常 objectKey={} exception={}",
                        objectKey, e.getClass().getSimpleName());
                return Result.error("报销凭证存储服务暂不可用，请稍后重试");
            }

            String relativePath = "/uploads/oss/" + objectKey;
            String absoluteUrl = uploadProperties.getBaseUrl() + relativePath;

            Map<String, String> data = new HashMap<>();
            data.put("url", absoluteUrl);
            data.put("path", relativePath);
            data.put("storage", "oss");
            // 只记录 objectKey、扩展名、大小与受信任 contentType，不记录 AccessKey/文件内容
            log.info("报销凭证上传成功 extension={} size={}bytes objectKey={} storage=oss contentType={}",
                    extension, file.getSize(), objectKey, trustedContentType);
            return Result.success("上传成功", data);
        }

        // 默认 minio 分支：保持原逻辑完全不变（头像/旧图）
        String objectKey = dateDir + "/" + fileName;
        try {
            // 流式写入 MinIO；本地 uploads/ 不再落盘
            minioStorage.put(objectKey, file, trustedContentType);
        } catch (MinioStorageService.StorageUnavailableException e) {
            // MinIO 不可用时只记录 WARN（不写 ERROR、不打印堆栈与密钥），HTTP 仍为 200
            log.warn("图片上传失败：对象存储不可用 objectKey={} exception={}",
                    objectKey, e.getClass().getSimpleName());
            return Result.error("文件存储服务暂不可用，请稍后重试");
        }

        String relativePath = "/uploads/" + objectKey;
        String absoluteUrl = uploadProperties.getBaseUrl() + relativePath;

        Map<String, String> data = new HashMap<>();
        data.put("url", absoluteUrl);
        data.put("path", relativePath);
        data.put("storage", "minio");
        // 只记录 objectKey、扩展名、大小与受信任 contentType，不记录密钥/完整对象内容
        log.info("图片上传成功 extension={} size={}bytes objectKey={} storage=minio contentType={}",
                extension, file.getSize(), objectKey, trustedContentType);
        return Result.success("上传成功", data);
    }

    /**
     * 按扩展名生成受信任的 Content-Type（白名单已在前面校验）。
     */
    private static String trustedImageContentType(String extension) {
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            default -> "application/octet-stream";
        };
    }

    /**
     * 读取文件头并校验 magic bytes。
     */
    private boolean hasValidImageSignature(MultipartFile file, String extension) {
        byte[] header;
        try (InputStream in = file.getInputStream()) {
            header = in.readNBytes(SIGNATURE_READ_LENGTH);
        } catch (IOException e) {
            log.warn("图片上传失败：读取文件头异常 extension={} exception={}",
                    extension, e.getClass().getSimpleName());
            return false;
        }
        return matchesImageSignature(extension, header);
    }

    /**
     * magic bytes 白名单：
     * JPEG = FF D8 FF；PNG = 89 50 4E 47 0D 0A 1A 0A；
     * GIF = "GIF87a"/"GIF89a"；WEBP = "RIFF"...."WEBP"。
     */
    private static boolean matchesImageSignature(String extension, byte[] header) {
        if (header == null) {
            return false;
        }
        switch (extension) {
            case "jpg":
            case "jpeg":
                return header.length >= 3
                        && (header[0] & 0xFF) == 0xFF
                        && (header[1] & 0xFF) == 0xD8
                        && (header[2] & 0xFF) == 0xFF;
            case "png":
                return header.length >= 8
                        && (header[0] & 0xFF) == 0x89
                        && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47
                        && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A;
            case "gif":
                return header.length >= 6
                        && header[0] == 'G' && header[1] == 'I' && header[2] == 'F' && header[3] == '8'
                        && (header[4] == '7' || header[4] == '9') && header[5] == 'a';
            case "webp":
                return header.length >= 12
                        && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                        && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
            default:
                return false;
        }
    }
}
