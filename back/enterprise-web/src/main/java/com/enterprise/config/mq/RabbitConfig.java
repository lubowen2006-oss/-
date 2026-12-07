package com.enterprise.config.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * WO-07：审批事件 RabbitMQ 拓扑。
 *
 * <p>交换机、队列、绑定全部 durable，由 Spring Boot 自动配置的 {@code RabbitAdmin}
 * 在连接建立后声明；应用启动阶段不手工连接 RabbitMQ。</p>
 *
 * <p>审计队列绑定死信交换机：消费失败（含非法 JSON、类型转换失败、重试耗尽）
 * 的消息会路由到 DLQ，不会在消费端无限 requeue。</p>
 */
@Configuration
@EnableRabbit
public class RabbitConfig {

    /** 审批事件话题交换机。 */
    public static final String EXCHANGE = "enterprise.approval.exchange";
    /** 审批审计队列。 */
    public static final String AUDIT_QUEUE = "enterprise.approval.audit";
    /** 审计队列绑定模式。 */
    public static final String ROUTING_PATTERN = "approval.#";
    /** 死信交换机。 */
    public static final String DLX = "enterprise.approval.dlx";
    /** 死信队列。 */
    public static final String DLQ = "enterprise.approval.audit.dlq";
    /** 死信路由键。 */
    public static final String DLQ_ROUTING_KEY = "approval.audit.dlq";

    /** 入站类型只信任本项目包，避免任意类反序列化。 */
    private static final String TRUSTED_PACKAGE = "com.enterprise";

    @Bean
    public TopicExchange approvalExchange() {
        return ExchangeBuilder.topicExchange(EXCHANGE).durable(true).build();
    }

    @Bean
    public Queue approvalAuditQueue() {
        return QueueBuilder.durable(AUDIT_QUEUE)
                .deadLetterExchange(DLX)
                .deadLetterRoutingKey(DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public DirectExchange approvalDlx() {
        return ExchangeBuilder.directExchange(DLX).durable(true).build();
    }

    @Bean
    public Queue approvalAuditDlq() {
        return QueueBuilder.durable(DLQ).build();
    }

    @Bean
    public Binding approvalAuditBinding(
            @Qualifier("approvalAuditQueue") Queue queue,
            @Qualifier("approvalExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(ROUTING_PATTERN);
    }

    @Bean
    public Binding approvalDlqBinding(
            @Qualifier("approvalAuditDlq") Queue queue,
            @Qualifier("approvalDlx") DirectExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(DLQ_ROUTING_KEY);
    }

    /**
     * 使用 Spring Boot 的 ObjectMapper（已注册 JavaTimeModule 与项目时间格式），
     * 入站类型仅信任 {@code com.enterprise} 包。
     */
    @Bean
    public MessageConverter approvalJsonMessageConverter(ObjectMapper objectMapper) {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper typeMapper =
                new org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper();
        typeMapper.setTrustedPackages(TRUSTED_PACKAGE);
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

    /** 显式使用 JSON converter，保证消息 content_type=application/json。 */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory,
                                         MessageConverter approvalJsonMessageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(approvalJsonMessageConverter);
        return template;
    }

    /**
     * 使用 Boot 的配置器保留 yml 中的 ack/retry/requeue 语义，同时关闭容器级 autoDeclare：
     * 拓扑由 RabbitAdmin 在连接建立后声明；Rabbit 停机期间容器不再反复重声明并刷 ERROR。
     */
    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setContainerCustomizer(container -> container.setAutoDeclare(false));
        return factory;
    }
}
