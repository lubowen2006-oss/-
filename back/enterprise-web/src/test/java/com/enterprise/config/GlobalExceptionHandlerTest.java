package com.enterprise.config;

import com.enterprise.common.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WO-10B F3：客户端参数异常统一返回 HTTP 200 + body code=400，且由 GlobalExceptionHandler
 * 以 WARN 处理（不落 ERROR）。纯单元测试，不启动 Spring、不连外部服务。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private void assertClientError(ResponseEntity<Result<?>> response, String expectedMessage) {
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(400);
        assertThat(response.getBody().getMessage()).isEqualTo(expectedMessage);
    }

    @Test
    @DisplayName("空/畸形 JSON：HTTP 200 + code=400")
    void shouldReturn400_whenMessageNotReadable() {
        HttpMessageNotReadableException e = new HttpMessageNotReadableException(
                "JSON parse error: Unexpected end-of-input",
                new MockHttpInputMessage(new byte[]{'{'}));

        assertClientError(handler.handleMessageNotReadable(e), "请求体格式不正确");
    }

    @Test
    @DisplayName("路径参数类型不匹配：HTTP 200 + code=400")
    void shouldReturn400_whenArgumentTypeMismatch() throws Exception {
        Method sample = GlobalExceptionHandlerTest.class.getDeclaredMethod("sampleParam", Long.class);
        MethodArgumentTypeMismatchException e = new MethodArgumentTypeMismatchException(
                "abc", Long.class, "bizId", new MethodParameter(sample, 0),
                new NumberFormatException("abc"));

        assertClientError(handler.handleTypeMismatch(e), "请求参数类型不正确");
    }

    @Test
    @DisplayName("缺少必要查询参数：HTTP 200 + code=400")
    void shouldReturn400_whenMissingParameter() {
        MissingServletRequestParameterException e =
                new MissingServletRequestParameterException("taskId", "Long");

        assertClientError(handler.handleMissingParameter(e), "缺少必要请求参数");
    }

    @Test
    @DisplayName("@Valid 校验失败：HTTP 200 + code=400")
    void shouldReturn400_whenBeanValidationFails() throws Exception {
        Method sample = GlobalExceptionHandlerTest.class.getDeclaredMethod("sample", String.class);
        BeanPropertyBindingResult bindingResult =
                new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.reject("invalid", "参数非法");
        MethodArgumentNotValidException e =
                new MethodArgumentNotValidException(new MethodParameter(sample, 0), bindingResult);

        assertClientError(handler.handleValidation(e), "请求参数校验失败");
    }

    @Test
    @DisplayName("WO-12：上传超过 5MB：业务错误，不返回 500")
    void shouldReturnBusinessError_whenUploadTooLarge() {
        MaxUploadSizeExceededException e = new MaxUploadSizeExceededException(5L * 1024 * 1024);

        Result<?> result = handler.handleMaxUploadSize(e);

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("图片大小不能超过5MB");
    }

    @SuppressWarnings("unused")
    private void sample(String value) {
        // 仅用于构造 MethodParameter
    }

    @SuppressWarnings("unused")
    private void sampleParam(Long bizId) {
        // 仅用于构造 MethodParameter
    }
}
