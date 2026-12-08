package com.enterprise.config.mq;

import com.enterprise.entity.SysAuditEvent;
import com.enterprise.mapper.SysAuditEventMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WO-09：审批审计消费者纯单元测试（入库 / 幂等 / 非法拒绝 / 异常语义）。
 *
 * <p>只 mock Mapper 与 ObjectMapper，不连接 MySQL/RabbitMQ。</p>
 */
@ExtendWith(MockitoExtension.class)
class ApprovalAuditConsumerTest {

    @Mock
    private SysAuditEventMapper sysAuditEventMapper;

    private final ObjectMapper objectMapper =
            JsonMapper.builder().addModule(new JavaTimeModule()).build();

    private ApprovalAuditConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new ApprovalAuditConsumer(sysAuditEventMapper, objectMapper);
    }

    private ApprovalEvent event() {
        return new ApprovalEvent(
                "evt-1001",
                "leave.approved",
                100L,
                5L,
                9L,
                "approved",
                "同意",
                LocalDateTime.of(2026, 12, 10, 10, 0));
    }

    @Test
    @DisplayName("合法事件写入审计表，字段与 payload 完整")
    void shouldPersistAuditEvent_whenEventValid() {
        when(sysAuditEventMapper.selectCount(any())).thenReturn(0L);
        when(sysAuditEventMapper.insert(any(SysAuditEvent.class))).thenReturn(1);

        consumer.onApproval(event());

        ArgumentCaptor<SysAuditEvent> captor = ArgumentCaptor.forClass(SysAuditEvent.class);
        verify(sysAuditEventMapper).insert(captor.capture());
        SysAuditEvent saved = captor.getValue();
        assertThat(saved.getEventId()).isEqualTo("evt-1001");
        assertThat(saved.getEventType()).isEqualTo("leave.approved");
        assertThat(saved.getBizId()).isEqualTo(100L);
        assertThat(saved.getApplicantId()).isEqualTo(5L);
        assertThat(saved.getApproverId()).isEqualTo(9L);
        assertThat(saved.getStatus()).isEqualTo("approved");
        assertThat(saved.getPayload()).contains("\"eventId\":\"evt-1001\"");
        assertThat(saved.getPayload()).contains("leave.approved");
        assertThat(saved.getConsumedAt()).isNotNull();
        assertThat(saved.getCreateTime()).isNotNull();
    }

    @Test
    @DisplayName("eventId 已存在时直接忽略，不插入")
    void shouldSkipInsert_whenEventDuplicated() {
        when(sysAuditEventMapper.selectCount(any())).thenReturn(1L);

        consumer.onApproval(event());

        verify(sysAuditEventMapper).selectCount(any());
        verify(sysAuditEventMapper, never()).insert(any(SysAuditEvent.class));
    }

    @Test
    @DisplayName("唯一键冲突（并发重复投递）被吞掉，视为已处理")
    void shouldSwallowDuplicateKey_whenConcurrentInsert() {
        when(sysAuditEventMapper.selectCount(any())).thenReturn(0L);
        when(sysAuditEventMapper.insert(any(SysAuditEvent.class)))
                .thenThrow(new DuplicateKeyException("uk_event_id"));

        assertThatCode(() -> consumer.onApproval(event())).doesNotThrowAnyException();
        verify(sysAuditEventMapper).insert(any(SysAuditEvent.class));
    }

    @Test
    @DisplayName("其它数据库异常继续抛出，交给 listener retry/DLQ")
    void shouldRethrowDataAccessException_whenInsertFails() {
        when(sysAuditEventMapper.selectCount(any())).thenReturn(0L);
        when(sysAuditEventMapper.insert(any(SysAuditEvent.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> consumer.onApproval(event()))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test
    @DisplayName("非法 eventType 抛 AmqpRejectAndDontRequeueException 且不查库")
    void shouldReject_whenEventTypeNotAllowed() {
        ApprovalEvent event = event();
        event.setEventType("leave.pending");

        assertThatThrownBy(() -> consumer.onApproval(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("非法审批事件");
        verifyNoInteractions(sysAuditEventMapper);
    }

    @Test
    @DisplayName("eventId 为空时拒绝")
    void shouldReject_whenEventIdBlank() {
        ApprovalEvent event = event();
        event.setEventId(" ");

        assertThatThrownBy(() -> consumer.onApproval(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(sysAuditEventMapper);
    }

    @Test
    @DisplayName("eventId 超过 64 字符时拒绝")
    void shouldReject_whenEventIdTooLong() {
        ApprovalEvent event = event();
        event.setEventId("x".repeat(65));

        assertThatThrownBy(() -> consumer.onApproval(event))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(sysAuditEventMapper);
    }

    @Test
    @DisplayName("bizId 为空/非正数、status 为空、event 为 null 均拒绝")
    void shouldReject_whenRequiredFieldsMissing() {
        ApprovalEvent noBizId = event();
        noBizId.setBizId(null);
        ApprovalEvent zeroBizId = event();
        zeroBizId.setBizId(0L);
        ApprovalEvent noStatus = event();
        noStatus.setStatus(" ");

        assertThatThrownBy(() -> consumer.onApproval(noBizId))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consumer.onApproval(zeroBizId))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consumer.onApproval(noStatus))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consumer.onApproval(null))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(sysAuditEventMapper);
    }

    @Test
    @DisplayName("事件序列化失败时拒绝（进入 DLQ）")
    void shouldReject_whenSerializationFails() throws Exception {
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any()))
                .thenThrow(new JsonProcessingException("boom") { });
        ApprovalAuditConsumer failingConsumer =
                new ApprovalAuditConsumer(sysAuditEventMapper, failingMapper);
        when(sysAuditEventMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> failingConsumer.onApproval(event()))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining("序列化失败");
        verify(sysAuditEventMapper, never()).insert(any(SysAuditEvent.class));
    }
}
