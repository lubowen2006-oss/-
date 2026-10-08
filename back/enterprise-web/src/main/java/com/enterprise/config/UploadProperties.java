package com.enterprise.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Data
@Component
@ConfigurationProperties(prefix = "app.upload")
public class UploadProperties {

    /**
     * 文件保存目录（相对项目运行目录或绝对路径）
     */
    private String path = "./uploads";

    /**
     * 对外访问基础 URL，用于生成存入数据库的绝对路径
     */
    private String baseUrl = "http://localhost:8432";

    /**
     * 允许的图片扩展名
     */
    private String allowedTypes = "jpg,jpeg,png,gif,webp";

    private Path absolutePath;

    @PostConstruct
    public void init() throws IOException {
        absolutePath = Paths.get(path).toAbsolutePath().normalize();
        Files.createDirectories(absolutePath);
    }

    public Path getAbsolutePath() {
        if (absolutePath == null) {
            absolutePath = Paths.get(path).toAbsolutePath().normalize();
        }
        return absolutePath;
    }

    public String getBaseUrl() {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "http://localhost:8432";
        }
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
