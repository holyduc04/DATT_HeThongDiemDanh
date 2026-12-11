package com.attendance.module.payroll.reconciliation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@ConditionalOnProperty(name = "attendance.bank-reconciliation.async-enabled", havingValue = "true")
@RequiredArgsConstructor
public class BankReconciliationDlqConsumer {

    private final BankReconciliationJobService jobService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "${attendance.bank-reconciliation.queue.dlq:bank.reconciliation.dlq.q}")
    public void onDeadLetter(Message amqpMessage, Channel channel) throws Exception {
        long deliveryTag = amqpMessage.getMessageProperties().getDeliveryTag();
        String raw = new String(amqpMessage.getBody(), StandardCharsets.UTF_8);
        try {
            JsonNode node = objectMapper.readTree(raw);
            if (node.hasNonNull("jobId")) {
                long jobId = node.get("jobId").asLong();
                jobService.markJobFailedFromDlq(jobId, "Tiến trình đối soát gặp lỗi hệ thống và đã chuyển vào DLQ");
            }
        } catch (Exception ex) {
            log.error("Lỗi đọc DLQ message đối soát ngân hàng: {}", ex.getMessage(), ex);
        } finally {
            channel.basicAck(deliveryTag, false);
        }
    }
}
