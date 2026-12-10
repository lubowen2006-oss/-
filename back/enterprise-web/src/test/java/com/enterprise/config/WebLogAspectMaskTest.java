package com.enterprise.config;

import com.enterprise.config.mongo.ApiAccessLogService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * WO-09：WebLogAspect 查询串脱敏纯单元测试。
 *
 * <p>生产方法保持 private，通过 {@link ReflectionTestUtils} 调用，不改生产可见性。</p>
 */
class WebLogAspectMaskTest {

    private final WebLogAspect webLogAspect = new WebLogAspect(mock(ApiAccessLogService.class));

    private String maskQuery(String query) {
        // 显式包成 Object[]，确保入参为 null 时按“一个 null 参数”调用
        return ReflectionTestUtils.invokeMethod(webLogAspect, "maskQuery", new Object[]{query});
    }

    @Test
    @DisplayName("password/token/authorization/apiKey 的值全部替换为 ***")
    void shouldMaskSensitiveParams_whenQueryContainsSecrets() {
        String query = "username=bob&password=p@ssw0rd&token=abc123"
                + "&authorization=Bearer%20xyz&apiKey=k-999&page=1";

        String masked = maskQuery(query);

        assertThat(masked).isEqualTo(
                "username=bob&password=***&token=***&authorization=***&apiKey=***&page=1");
        assertThat(masked).doesNotContain("p@ssw0rd", "abc123", "k-999");
    }

    @Test
    @DisplayName("passwd/pwd/api_key 等别名同样脱敏，且大小写不敏感")
    void shouldMaskAliases_caseInsensitive() {
        String masked = maskQuery("PASSWD=1&Pwd=2&API_KEY=3&TOKEN=4");

        assertThat(masked).isEqualTo("PASSWD=***&Pwd=***&API_KEY=***&TOKEN=***");
    }

    @Test
    @DisplayName("无查询串（null/空/空白）返回 \"-\"")
    void shouldReturnDash_whenQueryBlank() {
        assertThat(maskQuery(null)).isEqualTo("-");
        assertThat(maskQuery("")).isEqualTo("-");
        assertThat(maskQuery("   ")).isEqualTo("-");
    }

    @Test
    @DisplayName("普通查询串保持原样")
    void shouldKeepQuery_whenNoSensitiveParam() {
        String query = "page=1&size=10&keyword=abc";

        assertThat(maskQuery(query)).isEqualTo(query);
    }

    @Test
    @DisplayName("超过 300 字符截断并追加省略号")
    void shouldTruncate_whenQueryTooLong() {
        String query = "keyword=" + "x".repeat(400);

        String masked = maskQuery(query);

        assertThat(masked).hasSize(303);
        assertThat(masked).startsWith("keyword=" + "x".repeat(292));
        assertThat(masked).endsWith("...");
    }

    @Test
    @DisplayName("换行/回车被替换为空格，避免日志注入")
    void shouldStripNewlines_whenQueryContainsControlChars() {
        String masked = maskQuery("a=1\r\nb=2");

        assertThat(masked).isEqualTo("a=1  b=2");
        assertThat(masked).doesNotContain("\r", "\n");
    }
}
