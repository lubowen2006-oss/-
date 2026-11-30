package com.enterprise.config.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WO-12：OSS 凭证加载器纯单元测试。
 *
 * <p>使用 {@link TempDir} 与 dummy 凭证，不读取真实 credentials 文件、不打印任何密钥。</p>
 */
class OssCredentialsLoaderTest {

    private static final String DUMMY_ID = "dummy-access-key-id";
    private static final String DUMMY_SECRET = "dummy-access-key-secret";

    @TempDir
    Path tempDir;

    private OssProperties properties(Path file) {
        OssProperties properties = new OssProperties();
        properties.setEndpoint("https://oss-cn-beijing.aliyuncs.com");
        properties.setBucket("wangyanshi");
        properties.setCredentialsFile(file == null ? null : file.toString());
        return properties;
    }

    private Path credentialsFile(String content) throws Exception {
        Path file = tempDir.resolve("credentials.txt");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        return file;
    }

    private OssCredentials load(OssProperties properties, Map<String, String> env) {
        return new OssCredentialsLoader(properties, env::get).load();
    }

    @Test
    @DisplayName("解析 4 个标签：enabled=true，字段正确")
    void shouldParseAllFourTags() throws Exception {
        Path file = credentialsFile("""
                # 阿里云 OSS 凭证（dummy）
                OSS_ENDPOINT=https://oss-cn-beijing.aliyuncs.com
                OSS_BUCKET=wangyanshi

                OSS_ACCESS_KEY_ID=%s
                OSS_ACCESS_KEY_SECRET=%s
                UNKNOWN_TAG=ignored
                """.formatted(DUMMY_ID, DUMMY_SECRET));

        OssCredentials credentials = load(properties(file), Map.of());

        assertThat(credentials.isEnabled()).isTrue();
        assertThat(credentials.getEndpoint()).isEqualTo("https://oss-cn-beijing.aliyuncs.com");
        assertThat(credentials.getBucket()).isEqualTo("wangyanshi");
        assertThat(credentials.getAccessKeyId()).isEqualTo(DUMMY_ID);
        assertThat(credentials.getAccessKeySecret()).isEqualTo(DUMMY_SECRET);
    }

    @Test
    @DisplayName("兼容空格与可选引号")
    void shouldTrimAndUnquoteValues() throws Exception {
        Path file = credentialsFile("""
                OSS_ENDPOINT = "https://oss-cn-beijing.aliyuncs.com"
                OSS_BUCKET='wangyanshi'
                OSS_ACCESS_KEY_ID = '%s'
                OSS_ACCESS_KEY_SECRET="%s"
                """.formatted(DUMMY_ID, DUMMY_SECRET));

        OssCredentials credentials = load(properties(file), Map.of());

        assertThat(credentials.isEnabled()).isTrue();
        assertThat(credentials.getEndpoint()).isEqualTo("https://oss-cn-beijing.aliyuncs.com");
        assertThat(credentials.getBucket()).isEqualTo("wangyanshi");
        assertThat(credentials.getAccessKeyId()).isEqualTo(DUMMY_ID);
        assertThat(credentials.getAccessKeySecret()).isEqualTo(DUMMY_SECRET);
    }

    @Test
    @DisplayName("文件不存在：enabled=false，回落 yml endpoint/bucket，应用可启动")
    void shouldDisableWhenFileMissing() {
        Path missing = tempDir.resolve("missing.txt");

        OssCredentials credentials = load(properties(missing), Map.of());

        assertThat(credentials.isEnabled()).isFalse();
        assertThat(credentials.getEndpoint()).isEqualTo("https://oss-cn-beijing.aliyuncs.com");
        assertThat(credentials.getBucket()).isEqualTo("wangyanshi");
        assertThat(credentials.getAccessKeyId()).isNull();
        assertThat(credentials.getAccessKeySecret()).isNull();
    }

    @Test
    @DisplayName("文件缺少 Secret：enabled=false")
    void shouldDisableWhenSecretMissing() throws Exception {
        Path file = credentialsFile("""
                OSS_ACCESS_KEY_ID=%s
                """.formatted(DUMMY_ID));

        OssCredentials credentials = load(properties(file), Map.of());

        assertThat(credentials.isEnabled()).isFalse();
        assertThat(credentials.getAccessKeyId()).isEqualTo(DUMMY_ID);
        assertThat(credentials.getAccessKeySecret()).isNull();
    }

    @Test
    @DisplayName("文件缺少 AccessKeyId：enabled=false")
    void shouldDisableWhenIdMissing() throws Exception {
        Path file = credentialsFile("""
                OSS_ACCESS_KEY_SECRET=%s
                """.formatted(DUMMY_SECRET));

        OssCredentials credentials = load(properties(file), Map.of());

        assertThat(credentials.isEnabled()).isFalse();
        assertThat(credentials.getAccessKeyId()).isNull();
        assertThat(credentials.getAccessKeySecret()).isEqualTo(DUMMY_SECRET);
    }

    @Test
    @DisplayName("环境变量优先于文件与 yml")
    void shouldPreferEnvironmentOverFile() throws Exception {
        Path file = credentialsFile("""
                OSS_ENDPOINT=https://file-endpoint.example.com
                OSS_BUCKET=file-bucket
                OSS_ACCESS_KEY_ID=file-id
                OSS_ACCESS_KEY_SECRET=file-secret
                """);
        Map<String, String> env = new HashMap<>();
        env.put("OSS_ENDPOINT", "https://env-endpoint.example.com");
        env.put("OSS_BUCKET", "env-bucket");
        env.put("OSS_ACCESS_KEY_ID", "env-id");
        env.put("OSS_ACCESS_KEY_SECRET", "env-secret");

        OssCredentials credentials = load(properties(file), env);

        assertThat(credentials.isEnabled()).isTrue();
        assertThat(credentials.getEndpoint()).isEqualTo("https://env-endpoint.example.com");
        assertThat(credentials.getBucket()).isEqualTo("env-bucket");
        assertThat(credentials.getAccessKeyId()).isEqualTo("env-id");
        assertThat(credentials.getAccessKeySecret()).isEqualTo("env-secret");
    }

    @Test
    @DisplayName("文件权限过宽（644）只告警，不影响加载")
    void shouldStillLoadWhenPermissionsTooWide() throws Exception {
        Path file = credentialsFile("""
                OSS_ACCESS_KEY_ID=%s
                OSS_ACCESS_KEY_SECRET=%s
                """.formatted(DUMMY_ID, DUMMY_SECRET));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));

        OssCredentials credentials = load(properties(file), Map.of());

        assertThat(credentials.isEnabled()).isTrue();
        assertThat(credentials.getAccessKeyId()).isEqualTo(DUMMY_ID);
    }

    @Test
    @DisplayName("toString 完全脱敏：不包含 AccessKeyId/Secret")
    void shouldMaskSecretsInToString() throws Exception {
        Path file = credentialsFile("""
                OSS_ACCESS_KEY_ID=%s
                OSS_ACCESS_KEY_SECRET=%s
                """.formatted(DUMMY_ID, DUMMY_SECRET));

        OssCredentials credentials = load(properties(file), Map.of());
        String text = credentials.toString();

        assertThat(text).contains("***");
        assertThat(text).doesNotContain(DUMMY_ID);
        assertThat(text).doesNotContain(DUMMY_SECRET);
    }
}
