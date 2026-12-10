package com.enterprise.controller.shared;

import com.enterprise.config.UploadProperties;
import com.enterprise.config.storage.MinioStorageService;
import com.enterprise.config.storage.OssStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-12：GET /uploads/** 代理读取纯单元测试。
 *
 * <p>覆盖 OSS 200 响应头、404/503、路径穿越、非法 key 与 MinIO 原逻辑回归；
 * 不新增 mapping、不启动 Spring、不连接真实 OSS/MinIO。</p>
 */
@ExtendWith(MockitoExtension.class)
class UploadFileControllerTest {

    private static final String OSS_KEY =
            "reimbursement/20261210/0123456789abcdef0123456789abcdef.png";
    private static final String OSS_URI = "/uploads/oss/" + OSS_KEY;
    private static final byte[] PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4
    };

    @Mock
    private UploadProperties uploadProperties;

    @Mock
    private MinioStorageService minioStorage;

    @Mock
    private OssStorageService ossStorage;

    @InjectMocks
    private UploadFileController uploadFileController;

    @TempDir
    Path uploadRoot;

    @BeforeEach
    void setUp() {
        lenient().when(uploadProperties.getAbsolutePath()).thenReturn(uploadRoot);
    }

    private MockHttpServletRequest request(String uri) {
        return new MockHttpServletRequest("GET", uri);
    }

    private ResponseEntity<Resource> serve(String uri) {
        return uploadFileController.serveUpload(request(uri));
    }

    @Test
    @DisplayName("OSS 200：image/png + nosniff + private,no-store，不调用 MinIO")
    void shouldServeOssObjectWithPrivateHeaders() {
        when(ossStorage.isEnabled()).thenReturn(true);
        when(ossStorage.get(OSS_KEY))
                .thenReturn(new OssStorageService.StoredObject(PNG_BYTES, "text/html"));

        ResponseEntity<Resource> response = serve(OSS_URI);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        // Content-Type 只按扩展名收敛，忽略 OSS metadata 中的 text/html
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(response.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("private, no-store");
        assertThat(response.getBody()).isInstanceOf(ByteArrayResource.class);
        assertThat(((ByteArrayResource) response.getBody()).getByteArray()).isEqualTo(PNG_BYTES);
        verify(ossStorage).get(OSS_KEY);
        verifyNoInteractions(minioStorage);
    }

    @Test
    @DisplayName("OSS 对象不存在：404")
    void shouldReturn404WhenOssObjectMissing() {
        when(ossStorage.isEnabled()).thenReturn(true);
        when(ossStorage.get(OSS_KEY))
                .thenThrow(new OssStorageService.StorageObjectNotFoundException(OSS_KEY));

        ResponseEntity<Resource> response = serve(OSS_URI);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(response.getBody()).isNull();
    }

    @Test
    @DisplayName("OSS 不可用：503，不 500")
    void shouldReturn503WhenOssUnavailable() {
        when(ossStorage.isEnabled()).thenReturn(true);
        when(ossStorage.get(OSS_KEY))
                .thenThrow(new OssStorageService.StorageUnavailableException("down", null));

        ResponseEntity<Resource> response = serve(OSS_URI);

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).isNull();
    }

    @Test
    @DisplayName("OSS 未配置：503，且不调用 get")
    void shouldReturn503WhenOssDisabled() {
        when(ossStorage.isEnabled()).thenReturn(false);

        ResponseEntity<Resource> response = serve(OSS_URI);

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        verify(ossStorage, never()).get(anyString());
        verifyNoInteractions(minioStorage);
    }

    @Test
    @DisplayName("非法 OSS key（缺少 reimbursement 前缀 / 日期或 uuid 不合法）：404 且不读存储")
    void shouldReturn404ForInvalidOssKeys() {
        assertThat(serve("/uploads/oss/20261210/0123456789abcdef0123456789abcdef.png")
                .getStatusCode().value()).isEqualTo(404);
        assertThat(serve("/uploads/oss/reimbursement/2026121/0123456789abcdef0123456789abcdef.png")
                .getStatusCode().value()).isEqualTo(404);
        assertThat(serve("/uploads/oss/reimbursement/20261210/short.png")
                .getStatusCode().value()).isEqualTo(404);
        assertThat(serve("/uploads/oss/reimbursement/20261210/0123456789abcdef0123456789abcdef.svg")
                .getStatusCode().value()).isEqualTo(404);

        verifyNoInteractions(ossStorage, minioStorage);
    }

    @Test
    @DisplayName("路径穿越（..、编码绕过）：404，不读任何存储")
    void shouldReturn404ForTraversal() {
        assertThat(serve("/uploads/oss/reimbursement/20261210/../../etc/passwd")
                .getStatusCode().value()).isEqualTo(404);
        assertThat(serve("/uploads/oss/reimbursement/20261210/%2e%2e/%2e%2e/etc/passwd")
                .getStatusCode().value()).isEqualTo(404);
        assertThat(serve("/uploads/oss/..%2freimbursement/20261210/0123456789abcdef0123456789abcdef.png")
                .getStatusCode().value()).isEqualTo(404);

        verifyNoInteractions(ossStorage, minioStorage);
    }

    @Test
    @DisplayName("原 MinIO 路径不回归：200 image/png + public 缓存；不调用 OSS")
    void shouldKeepMinioPathBehavior() {
        String relativePath = "20261210/0123456789abcdef0123456789abcdef.png";
        when(minioStorage.get(relativePath))
                .thenReturn(new MinioStorageService.StoredObject(PNG_BYTES, "text/html"));

        ResponseEntity<Resource> response = serve("/uploads/" + relativePath);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(response.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("public, max-age=86400");
        verifyNoInteractions(ossStorage);
    }

    @Test
    @DisplayName("本地历史文件优先：200 且不调用 MinIO/OSS")
    void shouldServeLocalLegacyFileFirst() throws Exception {
        Path local = uploadRoot.resolve("20261210/legacy_photo.png");
        Files.createDirectories(local.getParent());
        Files.write(local, PNG_BYTES);

        ResponseEntity<Resource> response = serve("/uploads/20261210/legacy_photo.png");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        verifyNoInteractions(minioStorage, ossStorage);
    }

    @Test
    @DisplayName("原 MinIO 404/503 语义不变")
    void shouldKeepMinioErrorSemantics() {
        String missing = "20261210/0123456789abcdef0123456789abcdef.png";
        when(minioStorage.get(missing))
                .thenThrow(new MinioStorageService.StorageObjectNotFoundException(missing));
        assertThat(serve("/uploads/" + missing).getStatusCode().value()).isEqualTo(404);

        String down = "20261210/fedcba9876543210fedcba9876543210.png";
        doThrow(new MinioStorageService.StorageUnavailableException("down", null))
                .when(minioStorage).get(down);
        assertThat(serve("/uploads/" + down).getStatusCode().value()).isEqualTo(503);
        verifyNoInteractions(ossStorage);
    }
}
