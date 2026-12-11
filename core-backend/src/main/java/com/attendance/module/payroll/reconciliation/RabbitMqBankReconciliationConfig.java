package com.attendance.module.payroll.reconciliation;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "attendance.bank-reconciliation.async-enabled", havingValue = "true")
public class RabbitMqBankReconciliationConfig {

    @Bean
    public Queue bankReconciliationDlqQueue(
            @Value("${attendance.bank-reconciliation.queue.dlq:bank.reconciliation.dlq.q}") String dlqName) {
        return QueueBuilder.durable(dlqName).build();
    }

    @Bean
    public Queue bankReconciliationQueue(
            @Value("${attendance.bank-reconciliation.queue.request:bank.reconciliation.q}") String queueName,
            @Value("${attendance.bank-reconciliation.queue.dlq:bank.reconciliation.dlq.q}") String dlqName) {
        return QueueBuilder.durable(queueName)
                .deadLetterExchange("")
                .deadLetterRoutingKey(dlqName)
                .build();
    }

    @Bean
    public Queue bankTransferRequestQueue(
            @Value("${attendance.bank-reconciliation.queue.transfer-request:bank.transfer.request.q}") String queueName,
            @Value("${attendance.bank-reconciliation.queue.dlq:bank.reconciliation.dlq.q}") String dlqName) {
        return QueueBuilder.durable(queueName)
                .deadLetterExchange("")
                .deadLetterRoutingKey(dlqName)
                .build();
    }

    @Bean
    public Queue bankReconciliationResultQueue(
            @Value("${attendance.bank-reconciliation.queue.result:bank.reconciliation.result.q}") String queueName,
            @Value("${attendance.bank-reconciliation.queue.dlq:bank.reconciliation.dlq.q}") String dlqName) {
        return QueueBuilder.durable(queueName)
                .deadLetterExchange("")
                .deadLetterRoutingKey(dlqName)
                .build();
    }
}
