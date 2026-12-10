package com.enterprise.controller.shared;

import com.enterprise.common.Result;
import com.enterprise.config.UploadProperties;
import com.enterprise.config.storage.MinioStorageService;
import com.enterprise.config.storage.OssStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * WO-12：上传 Controller 纯单元测试。
 *
 * <p>覆盖默认 MinIO、storage=oss、非法 storage、OSS 失败、坏 magic bytes、超限与
 * MinIO 失败回归；不启动 Spring、不连接任何真实存储。</p>
 */
@ExtendWith(MockitoExtension.class)
class FileControllerTest {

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
    private FileController fileController;

    @BeforeEach
    void setUp() {
        lenient().when(uploadProperties.getAllowedTypes()).thenReturn("jpg,jpeg,png,gif,webp");
        lenient().when(uploadProperties.getBaseUrl()).thenReturn("http://localhost:8432");
    }

    private MockMultipartFile pngFile(String originalName) {
        return new MockMultipartFile("file", originalName, "image/png", PNG_BYTES);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> dataOf(Result<?> result) {
        return (Map<String, String>) result.getData();
    }

    @Test
    @DisplayName("默认 MinIO：只调用 Minio，storage=minio，path=/uploads/yyyyMMdd/...")
    void shouldUseMinioByDefault() {
        MockMultipartFile file = pngFile("login_page.png");

        Result<?> result = fileController.upload(file, "minio");

        assertThat(result.getCode()).isEqualTo(200);
        Map<String, String> data = dataOf(result);
        assertThat(data.get("storage")).isEqualTo("minio");
        assertThat(data.get("path")).matches("^/uploads/\\d{8}/[0-9a-f]{32}\\.png$");
        assertThat(data.get("url")).isEqualTo("http://localhost:8432" + data.get("path"));
        String objectKey = data.get("path").substring("/uploads/".length());
        verify(minioStorage).put(objectKey, file, "image/png");
        verifyNoInteractions(ossStorage);
    }

    @Test
    @DisplayName("storage=oss：只调用 Oss，key 以 reimbursement/ 开头，path=/uploads/oss/...")
    void shouldUseOssWhenRequested() {
        MockMultipartFile file = pngFile("login_page.png");

        Result<?> result = fileController.upload(file, "oss");

        assertThat(result.getCode()).isEqualTo(200);
        Map<String, String> data = dataOf(result);
        assertThat(data.get("storage")).isEqualTo("oss");
        assertThat(data.get("path"))
                .matches("^/uploads/oss/reimbursement/\\d{8}/[0-9a-f]{32}\\.png$");
        assertThat(data.get("url")).isEqualTo("http://localhost:8432" + data.get("path"));

        String objectKey = data.get("path").substring("/uploads/oss/".length());
        assertThat(objectKey).startsWith("reimbursement/");
        verify(ossStorage).put(objectKey, file, "image/png");
        verifyNoInteractions(minioStorage);
    }

    @Test
    @DisplayName("storage 大小写/空格归一化：' OSS ' 走 OSS")
    void shouldNormalizeStorageValue() {
        Result<?> result = fileController.upload(pngFile("login_page.png"), " OSS ");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(dataOf(result).get("storage")).isEqualTo("oss");
        verifyNoInteractions(minioStorage);
    }

    @Test
    @DisplayName("非法 storage：业务错误，不调用任何存储")
    void shouldRejectUnknownStorage() {
        Result<?> result = fileController.upload(pngFile("login_page.png"), "ftp");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("不支持的文件存储类型");
        assertThat(result.getData()).isNull();
        verifyNoInteractions(minioStorage, ossStorage);
    }

    @Test
    @DisplayName("OSS 不可用：HTTP 200 + 业务错误，不回落 MinIO")
    void shouldReturnBusinessErrorWhenOssUnavailable() {
        MockMultipartFile file = pngFile("login_page.png");
        doThrow(new OssStorageService.StorageUnavailableException("down", null))
                .when(ossStorage).put(anyString(), any(), anyString());

        Result<?> result = fileController.upload(file, "oss");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("报销凭证存储服务暂不可用，请稍后重试");
        verifyNoInteractions(minioStorage);
    }

    @Test
    @DisplayName("OSS 运行时异常同样归一化为业务错误，不 500")
    void shouldNotPropagateUnexpectedOssException() {
        doThrow(new IllegalStateException("boom"))
                .when(ossStorage).put(anyString(), any(), anyString());

        Result<?> result = fileController.upload(pngFile("login_page.png"), "oss");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("报销凭证存储服务暂不可用，请稍后重试");
        verifyNoInteractions(minioStorage);
    }

    @Test
    @DisplayName("坏 magic bytes：拒绝且不写任何存储")
    void shouldRejectBadMagicBytes() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "fake.png", "image/png", "not-an-image".getBytes());

        Result<?> result = fileController.upload(file, "oss");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("文件内容不是有效图片");
        verifyNoInteractions(minioStorage, ossStorage);
    }

    @Test
    @DisplayName("超过 5MB：拒绝且不写任何存储")
    void shouldRejectOversizeFile() {
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile(
                "file", "big.png", "image/png", big);

        Result<?> result = fileController.upload(file, "oss");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("图片大小不能超过5MB");
        verifyNoInteractions(minioStorage, ossStorage);
    }

    @Test
    @DisplayName("不支持的扩展名：拒绝")
    void shouldRejectUnsupportedExtension() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "photo.bmp", "image/bmp", PNG_BYTES);

        Result<?> result = fileController.upload(file, "minio");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).startsWith("仅支持上传图片：");
        verifyNoInteractions(minioStorage, ossStorage);
    }

    @Test
    @DisplayName("MinIO 失败：保持原业务错误文案（回归）")
    void shouldKeepMinioErrorBehavior() {
        doThrow(new MinioStorageService.StorageUnavailableException("down", null))
                .when(minioStorage).put(anyString(), any(), anyString());

        Result<?> result = fileController.upload(pngFile("login_page.png"), "minio");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("文件存储服务暂不可用，请稍后重试");
        verifyNoInteractions(ossStorage);
    }

    @Test
    @DisplayName("OSS key 由服务端生成，前端 filename 不参与路径")
    void shouldGenerateOssKeyServerSide() {
        MockMultipartFile file = pngFile("../../evil.png");

        Result<?> result = fileController.upload(file, "oss");

        assertThat(result.getCode()).isEqualTo(200);
        String path = dataOf(result).get("path");
        assertThat(path).doesNotContain("..");
        assertThat(path).matches("^/uploads/oss/reimbursement/\\d{8}/[0-9a-f]{32}\\.png$");
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(ossStorage).put(keyCaptor.capture(), eq(file), eq("image/png"));
        assertThat(keyCaptor.getValue()).matches(
                "^reimbursement/\\d{8}/[0-9a-f]{32}\\.png$");
    }
}
