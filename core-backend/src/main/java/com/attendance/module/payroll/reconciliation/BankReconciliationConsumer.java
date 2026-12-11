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
public class BankReconciliationConsumer {

    private final BankReconciliationJobService jobService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "${attendance.bank-reconciliation.queue.request:bank.reconciliation.q}")
    public void onReconciliationJob(Message amqpMessage, Channel channel) throws Exception {
        long deliveryTag = amqpMessage.getMessageProperties().getDeliveryTag();
        String raw = new String(amqpMessage.getBody(), StandardCharsets.UTF_8);
        Long jobId = null;
        try {
            JsonNode node = objectMapper.readTree(raw);
            if (!node.hasNonNull("jobId")) {
                log.warn("Nhận message thiếu jobId trên bank.reconciliation.q: {}", raw);
                channel.basicNack(deliveryTag, false, false);
                return;
            }
            jobId = node.get("jobId").asLong();
            Long tenantId = node.hasNonNull("tenantId") ? node.get("tenantId").asLong() : 1L;
            jobService.processJob(jobId, tenantId);
            channel.basicAck(deliveryTag, false);
        } catch (Exception ex) {
            log.error("Lỗi xử lý job đối soát #{}, chuyển sang DLQ: {}", jobId, ex.getMessage(), ex);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
