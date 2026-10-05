package com.enterprise.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WO-09：统一返回体 Result 的纯单元测试。
 */
class ResultTest {

    @Test
    @DisplayName("success(data) 返回 200/操作成功/原数据")
    void shouldReturn200AndData_whenSuccessWithData() {
        Result<String> result = Result.success("payload");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("操作成功");
        assertThat(result.getData()).isEqualTo("payload");
    }

    @Test
    @DisplayName("success(message,data) 保留自定义消息")
    void shouldKeepCustomMessage_whenSuccessWithMessage() {
        Result<Integer> result = Result.success("审批完成", 42);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("审批完成");
        assertThat(result.getData()).isEqualTo(42);
    }

    @Test
    @DisplayName("success() 无数据时 data 为 null")
    void shouldReturnNullData_whenSuccessWithoutData() {
        Result<Object> result = Result.success();

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getMessage()).isEqualTo("操作成功");
        assertThat(result.getData()).isNull();
    }

    @Test
    @DisplayName("error(message) 返回 500 且 data 为 null")
    void shouldReturn500_whenErrorWithMessage() {
        Result<Object> result = Result.error("请假记录不存在");

        assertThat(result.getCode()).isEqualTo(500);
        assertThat(result.getMessage()).isEqualTo("请假记录不存在");
        assertThat(result.getData()).isNull();
    }

    @Test
    @DisplayName("error(code,message) 使用指定业务码")
    void shouldUseGivenCode_whenErrorWithCode() {
        Result<Object> result = Result.error(400, "参数不合法");

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).isEqualTo("参数不合法");
        assertThat(result.getData()).isNull();
    }

    @Test
    @DisplayName("全参构造按入参填充字段")
    void shouldFillAllFields_whenUseAllArgsConstructor() {
        Result<String> result = new Result<>(201, "created", "id-1");

        assertThat(result.getCode()).isEqualTo(201);
        assertThat(result.getMessage()).isEqualTo("created");
        assertThat(result.getData()).isEqualTo("id-1");
    }
}
