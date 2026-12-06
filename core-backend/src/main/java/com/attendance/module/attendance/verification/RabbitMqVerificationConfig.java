package com.attendance.module.attendance.verification;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "attendance.ai.verify-async-enabled", havingValue = "true")
public class RabbitMqVerificationConfig {

    @Bean
    public Queue verificationDlqQueue(@Value("${attendance.ai.queue.dlq:verify.dlq.q}") String dlqName) {
        return QueueBuilder.durable(dlqName).build();
    }

    @Bean
    public Queue verificationRequestQueue(
            @Value("${attendance.ai.queue.request:verify.request.q}") String requestQueueName,
            @Value("${attendance.ai.queue.dlq:verify.dlq.q}") String dlqName) {
        return QueueBuilder.durable(requestQueueName)
                .deadLetterExchange("")
                .deadLetterRoutingKey(dlqName)
                .build();
    }

    @Bean
    public Queue verificationResultQueue(@Value("${attendance.ai.queue.result:verify.result.q}") String resultQueueName) {
        return QueueBuilder.durable(resultQueueName).build();
    }
}
