package com.enterprise.common.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WO-09：ThreadLocal 用户上下文的纯单元测试。
 */
class UserContextTest {

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("set/get userId、role、departmentId 保持原值")
    void shouldStoreAndReadAllFields_whenSetInSameThread() {
        UserContext.setUserId(1001L);
        UserContext.setRole("admin");
        UserContext.setDepartmentId(20L);

        assertThat(UserContext.getUserId()).isEqualTo(1001L);
        assertThat(UserContext.getRole()).isEqualTo("admin");
        assertThat(UserContext.getDepartmentId()).isEqualTo(20L);
    }

    @Test
    @DisplayName("clear 后三个字段均为 null")
    void shouldClearAllFields_whenClearCalled() {
        UserContext.setUserId(1L);
        UserContext.setRole("employee");
        UserContext.setDepartmentId(2L);

        UserContext.clear();

        assertThat(UserContext.getUserId()).isNull();
        assertThat(UserContext.getRole()).isNull();
        assertThat(UserContext.getDepartmentId()).isNull();
    }

    @Test
    @DisplayName("ThreadLocal 线程隔离：其它线程读不到本线程写入的值")
    void shouldIsolateValues_whenReadFromAnotherThread() throws InterruptedException {
        UserContext.setUserId(99L);
        UserContext.setRole("admin");
        UserContext.setDepartmentId(9L);

        AtomicReference<Long> otherUserId = new AtomicReference<>(-1L);
        AtomicReference<String> otherRole = new AtomicReference<>("none");
        AtomicReference<Long> otherDepartmentId = new AtomicReference<>(-1L);
        Thread worker = new Thread(() -> {
            otherUserId.set(UserContext.getUserId());
            otherRole.set(UserContext.getRole());
            otherDepartmentId.set(UserContext.getDepartmentId());
        }, "user-context-isolation");

        worker.start();
        worker.join(5_000L);

        assertThat(worker.isAlive()).isFalse();
        assertThat(otherUserId.get()).isNull();
        assertThat(otherRole.get()).isNull();
        assertThat(otherDepartmentId.get()).isNull();
        // 原线程数据不受影响
        assertThat(UserContext.getUserId()).isEqualTo(99L);
        assertThat(UserContext.getRole()).isEqualTo("admin");
    }

    @Test
    @DisplayName("同一线程可覆盖写入，后写生效")
    void shouldOverride_whenSetTwice() {
        UserContext.setUserId(1L);
        UserContext.setUserId(2L);

        assertThat(UserContext.getUserId()).isEqualTo(2L);
    }
}
