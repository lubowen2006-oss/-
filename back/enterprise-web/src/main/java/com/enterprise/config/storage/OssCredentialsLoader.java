package com.enterprise.config.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * OSS 凭证加载器。
 *
 * <p>优先级：环境变量（OSS_ENDPOINT / OSS_BUCKET / OSS_ACCESS_KEY_ID / OSS_ACCESS_KEY_SECRET）
 * &gt; credentials 文件 &gt; application.yml 的 endpoint/bucket 默认值。</p>
 *
 * <p>安全约束：</p>
 * <ul>
 *   <li>文件不存在/不可读/缺少 AccessKeyId 或 Secret 时返回 {@code enabled=false}，
 *       应用继续启动，只记录 WARN（仅路径，不含文件内容）；</li>
 *   <li>文件权限过宽（group/other 有任何权限）只 WARN，不阻断；</li>
 *   <li>任何日志、异常、toString 均不包含 AccessKey。</li>
 * </ul>
 */
@Slf4j
@Component
public class OssCredentialsLoader {

    static final String ENV_ENDPOINT = "OSS_ENDPOINT";
    static final String ENV_BUCKET = "OSS_BUCKET";
    static final String ENV_ACCESS_KEY_ID = "OSS_ACCESS_KEY_ID";
    static final String ENV_ACCESS_KEY_SECRET = "OSS_ACCESS_KEY_SECRET";

    private static final Set<String> SUPPORTED_KEYS =
            Set.of(ENV_ENDPOINT, ENV_BUCKET, ENV_ACCESS_KEY_ID, ENV_ACCESS_KEY_SECRET);

    private final OssProperties properties;
    private final Function<String, String> environment;

    @Autowired
    public OssCredentialsLoader(OssProperties properties) {
        this(properties, System::getenv);
    }

    /**
     * 测试注入点：允许用固定 Map 代替进程环境变量，避免依赖运行环境。
     */
    OssCredentialsLoader(OssProperties properties, Function<String, String> environment) {
        this.properties = properties;
        this.environment = environment;
    }

    /**
     * 加载并合并凭证；任何缺失都降级为禁用，绝不抛异常阻断应用启动。
     */
    public OssCredentials load() {
        Map<String, String> fileValues = readCredentialsFile();

        String endpoint = pick(environment.apply(ENV_ENDPOINT), fileValues.get(ENV_ENDPOINT),
                properties.getEndpoint());
        String bucket = pick(environment.apply(ENV_BUCKET), fileValues.get(ENV_BUCKET),
                properties.getBucket());
        String accessKeyId = pick(environment.apply(ENV_ACCESS_KEY_ID), fileValues.get(ENV_ACCESS_KEY_ID), null);
        String accessKeySecret = pick(environment.apply(ENV_ACCESS_KEY_SECRET), fileValues.get(ENV_ACCESS_KEY_SECRET), null);

        boolean enabled = StringUtils.hasText(endpoint)
                && StringUtils.hasText(bucket)
                && StringUtils.hasText(accessKeyId)
                && StringUtils.hasText(accessKeySecret);

        if (enabled) {
            // 只输出端点、Bucket 与文件路径；绝不输出 AccessKey
            log.info("OSS 凭证加载完成 enabled=true endpoint={} bucket={} credentialsFile={}",
                    endpoint, bucket, properties.getCredentialsFile());
        } else {
            // 只输出路径与各字段是否存在，绝不输出文件内容或部分密钥
            log.warn("OSS 凭证不完整，OSS 功能已禁用 endpointConfigured={} bucketConfigured={} "
                            + "accessKeyIdPresent={} accessKeySecretPresent={} credentialsFile={}",
                    StringUtils.hasText(endpoint), StringUtils.hasText(bucket),
                    StringUtils.hasText(accessKeyId), StringUtils.hasText(accessKeySecret),
                    properties.getCredentialsFile());
        }
        return new OssCredentials(endpoint, bucket, accessKeyId, accessKeySecret, enabled);
    }

    /**
     * 读取 credentials 文件：KEY=VALUE，忽略注释/空行，trim，兼容可选引号；
     * 只识别 4 个 OSS 标签。文件不可读时返回空 Map，不抛异常。
     */
    private Map<String, String> readCredentialsFile() {
        Map<String, String> values = new HashMap<>();
        String configuredPath = properties.getCredentialsFile();
        if (!StringUtils.hasText(configuredPath)) {
            log.warn("OSS 凭证文件未配置，OSS 功能已禁用");
            return values;
        }

        Path path;
        try {
            path = Paths.get(configuredPath.trim()).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            log.warn("OSS 凭证文件路径非法，OSS 功能已禁用 exception={}", e.getClass().getSimpleName());
            return values;
        }

        if (!Files.isRegularFile(path)) {
            log.warn("OSS 凭证文件不存在或不是普通文件，OSS 功能已禁用 path={}", path);
            return values;
        }

        warnIfPermissionsTooWide(path);

        try {
            for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (raw == null) {
                    continue;
                }
                String line = raw.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int separator = line.indexOf('=');
                if (separator <= 0) {
                    continue;
                }
                String key = line.substring(0, separator).strip();
                if (!SUPPORTED_KEYS.contains(key)) {
                    continue;
                }
                values.put(key, unquote(line.substring(separator + 1).strip()));
            }
        } catch (IOException | RuntimeException e) {
            // 不记录异常 message（可能包含路径之外的信息），只记录类型与路径
            log.warn("OSS 凭证文件读取失败，OSS 功能已禁用 path={} exception={}",
                    path, e.getClass().getSimpleName());
            return new HashMap<>();
        }
        return values;
    }

    /**
     * 权限检查：600 为推荐值；group/other 有任何权限只 WARN，不阻断启动。
     */
    private static void warnIfPermissionsTooWide(Path path) {
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path);
            EnumSet<PosixFilePermission> groupOrOther = EnumSet.noneOf(PosixFilePermission.class);
            for (PosixFilePermission permission : permissions) {
                if (permission.name().startsWith("GROUP_") || permission.name().startsWith("OTHERS_")) {
                    groupOrOther.add(permission);
                }
            }
            if (!groupOrOther.isEmpty()) {
                log.warn("OSS 凭证文件权限过宽（建议 600），请执行 chmod 600 path={} mode={}",
                        path, PosixFilePermissions.toString(permissions));
            }
        } catch (UnsupportedOperationException | IOException e) {
            // 非 POSIX 文件系统或读取权限失败：不影响凭证加载
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
                return value.substring(1, value.length() - 1).strip();
            }
        }
        return value;
    }

    private static String pick(String environmentValue, String fileValue, String defaultValue) {
        if (StringUtils.hasText(environmentValue)) {
            return environmentValue.strip();
        }
        if (StringUtils.hasText(fileValue)) {
            return fileValue.strip();
        }
        return StringUtils.hasText(defaultValue) ? defaultValue.strip() : null;
    }
}
