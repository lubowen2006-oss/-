package com.enterprise.config.storage;

import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.PutObjectResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-12：OSS 存储服务纯单元测试（Mock OSS 客户端，不连真实 OSS）。
 */
@ExtendWith(MockitoExtension.class)
class OssStorageServiceTest {

    private static final String BUCKET = "wangyanshi";
    private static final String KEY = "reimbursement/20261210/0123456789abcdef0123456789abcdef.png";
    private static final byte[] PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4
    };

    @Mock
    private OSS oss;

    private OssProperties properties;
    private OssStorageService service;

    @BeforeEach
    void setUp() {
        properties = new OssProperties();
        properties.setEndpoint("https://oss-cn-beijing.aliyuncs.com");
        properties.setBucket(BUCKET);
        properties.setConnectTimeoutMs(3000L);
        properties.setReadTimeoutMs(5000L);
        properties.setMaxObjectSize(5L * 1024 * 1024);
        service = new OssStorageService(properties, oss);
    }

    private MockMultipartFile pngFile() {
        return new MockMultipartFile("file", "login_page.png", "image/png", PNG_BYTES);
    }

    private OSSObject object(byte[] data, String contentType) {
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(data.length);
        metadata.setContentType(contentType);
        OSSObject object = new OSSObject();
        object.setObjectMetadata(metadata);
        object.setObjectContent(new ByteArrayInputStream(data));
        return object;
    }

    @Test
    @DisplayName("put：bucket/key/metadata 正确，metadata 只含受信任图片类型，无 ACL 调用")
    void shouldPutWithTrustedMetadata() throws Exception {
        when(oss.putObject(eq(BUCKET), eq(KEY), any(InputStream.class), any(ObjectMetadata.class)))
                .thenReturn(new PutObjectResult());

        service.put(KEY, pngFile(), "image/png");

        ArgumentCaptor<ObjectMetadata> metadataCaptor = ArgumentCaptor.forClass(ObjectMetadata.class);
        verify(oss).putObject(eq(BUCKET), eq(KEY), any(InputStream.class), metadataCaptor.capture());
        assertThat(metadataCaptor.getValue().getContentType()).isEqualTo("image/png");
        assertThat(metadataCaptor.getValue().getContentLength()).isEqualTo(PNG_BYTES.length);
        // 只允许一次 putObject，不存在 setObjectAcl 等额外调用
        verify(oss, org.mockito.Mockito.times(1))
                .putObject(eq(BUCKET), eq(KEY), any(InputStream.class), any(ObjectMetadata.class));
    }

    @Test
    @DisplayName("put：客户端声明 text/html 时按扩展名收敛为 image/png")
    void shouldIgnoreUntrustedContentType() throws Exception {
        when(oss.putObject(eq(BUCKET), eq(KEY), any(InputStream.class), any(ObjectMetadata.class)))
                .thenReturn(new PutObjectResult());

        service.put(KEY, pngFile(), "text/html");

        ArgumentCaptor<ObjectMetadata> metadataCaptor = ArgumentCaptor.forClass(ObjectMetadata.class);
        verify(oss).putObject(eq(BUCKET), eq(KEY), any(InputStream.class), metadataCaptor.capture());
        assertThat(metadataCaptor.getValue().getContentType()).isEqualTo("image/png");
    }

    @Test
    @DisplayName("put：网络失败归一化为 StorageUnavailableException，不抛出底层异常")
    void shouldWrapPutFailure() {
        when(oss.putObject(eq(BUCKET), eq(KEY), any(InputStream.class), any(ObjectMetadata.class)))
                .thenThrow(new ClientException("network down"));

        assertThatThrownBy(() -> service.put(KEY, pngFile(), "image/png"))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);
    }

    @Test
    @DisplayName("put：非 reimbursement/ 前缀拒绝且不访问 OSS")
    void shouldRejectNonReimbursementKey() {
        assertThatThrownBy(() -> service.put(
                "20261210/0123456789abcdef0123456789abcdef.png", pngFile(), "image/png"))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);

        verifyNoInteractions(oss);
    }

    @Test
    @DisplayName("get：返回字节与 metadata Content-Type")
    void shouldGetObjectBytes() {
        when(oss.getObject(BUCKET, KEY)).thenReturn(object(PNG_BYTES, "image/png"));

        OssStorageService.StoredObject result = service.get(KEY);

        assertThat(result.data()).isEqualTo(PNG_BYTES);
        assertThat(result.contentType()).isEqualTo("image/png");
        verify(oss).getObject(BUCKET, KEY);
        verify(oss, never()).putObject(anyString(), anyString(), any(InputStream.class), any(ObjectMetadata.class));
    }

    @Test
    @DisplayName("get：对象超过 5MB 拒绝读取")
    void shouldRejectOversizeObject() {
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(5L * 1024 * 1024 + 1);
        OSSObject object = new OSSObject();
        object.setObjectMetadata(metadata);
        object.setObjectContent(new ByteArrayInputStream(new byte[0]));
        when(oss.getObject(BUCKET, KEY)).thenReturn(object);

        assertThatThrownBy(() -> service.get(KEY))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);
    }

    @Test
    @DisplayName("get：NoSuchKey/NoSuchBucket 归一化为 NotFound")
    void shouldMapNotFoundCode() {
        when(oss.getObject(BUCKET, KEY)).thenThrow(
                new OSSException("not found", "NoSuchKey", "req", "host", null, "object", "GET"));

        assertThatThrownBy(() -> service.get(KEY))
                .isInstanceOf(OssStorageService.StorageObjectNotFoundException.class);
    }

    @Test
    @DisplayName("get：权限/网络/服务端错误归一化为 Unavailable")
    void shouldMapServiceErrorToUnavailable() {
        when(oss.getObject(BUCKET, KEY)).thenThrow(
                new OSSException("denied", "AccessDenied", "req", "host", null, "object", "GET"));

        assertThatThrownBy(() -> service.get(KEY))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);
    }

    @Test
    @DisplayName("get：ClientException（网络）归一化为 Unavailable")
    void shouldMapClientExceptionToUnavailable() {
        when(oss.getObject(BUCKET, KEY)).thenThrow(new ClientException("timeout"));

        assertThatThrownBy(() -> service.get(KEY))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);
    }

    @Test
    @DisplayName("disabled：put/get 抛业务异常且不访问网络")
    void shouldNotAccessNetworkWhenDisabled() {
        OssStorageService disabled = new OssStorageService(properties,
                new OssCredentials(null, BUCKET, null, null, false));

        assertThat(disabled.isEnabled()).isFalse();
        assertThatThrownBy(() -> disabled.put(KEY, pngFile(), "image/png"))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);
        assertThatThrownBy(() -> disabled.get(KEY))
                .isInstanceOf(OssStorageService.StorageUnavailableException.class);
        verifyNoInteractions(oss);
    }
}
