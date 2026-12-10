package com.enterprise.config.mongo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：Mongo 访问日志异步写入纯单元测试。
 *
 * <p>线程池用 Mockito 的同步应答替代，不启动真实异步线程，也不连接 MongoDB。</p>
 */
@ExtendWith(MockitoExtension.class)
class ApiAccessLogServiceTest {

    @Mock
    private ApiAccessLogRepository repository;

    @Mock
    private ThreadPoolTaskExecutor executor;

    private ApiAccessLogService apiAccessLogService;

    @BeforeEach
    void setUp() {
        apiAccessLogService = new ApiAccessLogService(repository, executor);
    }

    private ApiAccessLog accessLog() {
        return ApiAccessLog.builder()
                .traceId("trace-1")
                .method("GET")
                .uri("/api/user/list")
                .query("page=1")
                .userId(5L)
                .role("admin")
                .code(200)
                .costMs(12L)
                .clientIp("127.0.0.1")
                .build();
    }

    private void runTaskSynchronously() {
        doAnswer(invocation -> {
            invocation.getArgument(0, Runnable.class).run();
            return null;
        }).when(executor).execute(any(Runnable.class));
    }

    @Test
    @DisplayName("executor 执行任务时调用 repository.save")
    void shouldSaveLog_whenExecutorRunsTask() {
        runTaskSynchronously();
        ApiAccessLog log = accessLog();

        apiAccessLogService.saveAsync(log);

        verify(executor).execute(any(Runnable.class));
        verify(repository).save(log);
    }

    @Test
    @DisplayName("repository 写入异常被吞掉，不影响调用方")
    void shouldSwallowException_whenRepositorySaveFails() {
        runTaskSynchronously();
        when(repository.save(any(ApiAccessLog.class)))
                .thenThrow(new RuntimeException("mongo down"));

        assertThatCode(() -> apiAccessLogService.saveAsync(accessLog()))
                .doesNotThrowAnyException();
        verify(repository).save(any(ApiAccessLog.class));
    }

    @Test
    @DisplayName("线程池拒绝时只 WARN，不抛出")
    void shouldSwallowException_whenExecutorRejects() {
        doThrow(new TaskRejectedException("queue full"))
                .when(executor).execute(any(Runnable.class));

        assertThatCode(() -> apiAccessLogService.saveAsync(accessLog()))
                .doesNotThrowAnyException();
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("executor 其它运行时异常同样被吞掉")
    void shouldSwallowRuntimeException_whenExecutorThrows() {
        doThrow(new IllegalStateException("executor broken"))
                .when(executor).execute(any(Runnable.class));

        assertThatCode(() -> apiAccessLogService.saveAsync(accessLog()))
                .doesNotThrowAnyException();
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("入参为 null 时直接返回，不提交任务")
    void shouldDoNothing_whenAccessLogNull() {
        apiAccessLogService.saveAsync(null);

        verifyNoInteractions(executor, repository);
    }

    @Test
    @DisplayName("safeCause 会把 mongodb 连接串整体打码")
    void shouldMaskMongoUri_whenBuildSafeCause() {
        RuntimeException error = new RuntimeException(
                "connect failed mongodb://mongo:27017/enterprise_logs");

        String cause = ApiAccessLogService.safeCause(error);

        assertThat(cause).startsWith("RuntimeException");
        assertThat(cause).contains("mongodb://***");
        assertThat(cause).doesNotContain("mongo:27017");
    }
}
