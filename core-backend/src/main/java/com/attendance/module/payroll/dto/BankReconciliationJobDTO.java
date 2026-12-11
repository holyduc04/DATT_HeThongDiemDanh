package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.BankReconciliationJob;
import com.attendance.module.payroll.model.BankReconciliationJobItem;

import java.time.LocalDateTime;
import java.util.List;

public record BankReconciliationJobDTO(
        Long id,
        Long orderId,
        String fileName,
        String status,
        int totalItems,
        int processedItems,
        int succeededItems,
        int skippedDuplicateItems,
        int failedItems,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime startedAt,
        LocalDateTime expectedSettlementAt,
        LocalDateTime completedAt,
        List<JobItemView> items) {

    public record JobItemView(
            Long id,
            int itemIndex,
            Long disbursementItemId,
            String eventId,
            String status,
            String errorMessage,
            LocalDateTime processedAt) {
        public static JobItemView fromEntity(BankReconciliationJobItem item) {
            return new JobItemView(
                    item.getId(),
                    item.getItemIndex(),
                    item.getDisbursementItemId(),
                    item.getEventId(),
                    item.getStatus(),
                    item.getErrorMessage(),
                    item.getProcessedAt());
        }
    }

    public static BankReconciliationJobDTO fromEntity(BankReconciliationJob job, List<BankReconciliationJobItem> items) {
        return new BankReconciliationJobDTO(
                job.getId(),
                job.getOrderId(),
                job.getFileName(),
                job.getStatus(),
                job.getTotalItems() == null ? 0 : job.getTotalItems(),
                job.getProcessedItems() == null ? 0 : job.getProcessedItems(),
                job.getSucceededItems() == null ? 0 : job.getSucceededItems(),
                job.getSkippedDuplicateItems() == null ? 0 : job.getSkippedDuplicateItems(),
                job.getFailedItems() == null ? 0 : job.getFailedItems(),
                job.getErrorMessage(),
                job.getCreatedAt(),
                job.getStartedAt(),
                job.getExpectedSettlementAt(),
                job.getCompletedAt(),
                items == null ? List.of() : items.stream().map(JobItemView::fromEntity).toList());
    }
}
