package com.attendance.module.payroll.reconciliation;

import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.fasterxml.jackson.core.type.TypeReference;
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
import java.util.List;

@Slf4j
@Component
@ConditionalOnProperty(name = "attendance.bank-reconciliation.async-enabled", havingValue = "true")
@RequiredArgsConstructor
public class BankReconciliationResultConsumer {

    private final BankReconciliationJobService jobService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "${attendance.bank-reconciliation.queue.result:bank.reconciliation.result.q}")
    public void onBankSettlementResult(Message amqpMessage, Channel channel) throws Exception {
        long deliveryTag = amqpMessage.getMessageProperties().getDeliveryTag();
        String raw = new String(amqpMessage.getBody(), StandardCharsets.UTF_8);
        Long jobId = null;
        try {
            JsonNode node = objectMapper.readTree(raw);
            if (!node.hasNonNull("jobId") || !node.hasNonNull("orderId") || !node.has("items")) {
                log.warn("Nhận kết quả ngân hàng thiếu trường bắt buộc trên bank.reconciliation.result.q");
                channel.basicNack(deliveryTag, false, false);
                return;
            }
            jobId = node.get("jobId").asLong();
            Long tenantId = node.hasNonNull("tenantId") ? node.get("tenantId").asLong() : 1L;
            Long orderId = node.get("orderId").asLong();
            String bankBatchTransactionId = node.hasNonNull("bankBatchTransactionId")
                    ? node.get("bankBatchTransactionId").asText()
                    : null;
            List<SignedBankDisbursementResultRequest> signedItems = objectMapper.convertValue(
                    node.get("items"), new TypeReference<List<SignedBankDisbursementResultRequest>>() {});
            jobService.ingestBankResultBatch(jobId, tenantId, orderId, bankBatchTransactionId, signedItems);
            channel.basicAck(deliveryTag, false);
        } catch (Exception ex) {
            log.error("Lỗi xử lý kết quả từ ngân hàng cho job #{}, chuyển sang DLQ: {}", jobId, ex.getMessage(), ex);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
