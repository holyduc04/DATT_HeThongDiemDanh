package com.attendance.module.chatbot.engine.action;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kho đăng ký trung tâm các ActionContract trong toàn hệ thống.
 */
@Slf4j
@Component
public class ActionRegistry {

    private final Map<ActionType, ActionContract> contracts = new ConcurrentHashMap<>();

    public ActionRegistry(List<ActionContract> registeredContracts) {
        if (registeredContracts != null) {
            for (ActionContract contract : registeredContracts) {
                contracts.put(contract.getActionType(), contract);
                log.info("Đã đăng ký ActionContract: [{}] - {}",
                        contract.getActionType(), contract.getTitle());
            }
        }
    }

    public Optional<ActionContract> getContract(ActionType actionType) {
        return Optional.ofNullable(contracts.get(actionType));
    }

    public Optional<ActionContract> getContractByName(String actionTypeName) {
        if (actionTypeName == null || actionTypeName.isBlank()) {
            return Optional.empty();
        }
        try {
            return getContract(ActionType.valueOf(actionTypeName.trim().toUpperCase()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public boolean supports(ActionType actionType) {
        return contracts.containsKey(actionType);
    }

    public Collection<ActionContract> getAllContracts() {
        return Collections.unmodifiableCollection(contracts.values());
    }

    /**
     * Sinh danh sách tóm tắt năng lực tác vụ ngắn gọn phục vụ gợi ý chủ động khi người dùng tán gẫu/nêu tình huống.
     */
    public String buildCapabilitySummaryPrompt() {
        List<ActionContract> sorted = contracts.values().stream()
                .sorted(Comparator.comparing(c -> c.getActionType().name()))
                .toList();
        StringBuilder sb = new StringBuilder();
        for (ActionContract contract : sorted) {
            sb.append("- [").append(contract.getActionType().name()).append("] ")
                    .append(contract.getTitle())
                    .append(": ")
                    .append(contract.getDescription())
                    .append("\n");
        }
        return sb.toString();
    }

    /**
     * Sinh Schema Catalog tự mô tả phục vụ cho LLM NLU phân loại ý định và trích xuất Slot tổng quát.
     */
    public String buildCatalogSchemaPrompt() {
        StringBuilder sb = new StringBuilder();
        List<ActionContract> sorted = contracts.values().stream()
                .sorted(Comparator.comparing(c -> c.getActionType().name()))
                .toList();
        for (ActionContract contract : sorted) {
            sb.append("- ActionType: ").append(contract.getActionType().name())
              .append(" | Tên: ").append(contract.getTitle())
              .append(" | Mô tả: ").append(contract.getDescription()).append("\n");
            for (SlotDefinition slot : contract.getSlotDefinitions()) {
                sb.append("    * ").append(slot.key())
                  .append(" (").append(slot.required() ? "BẮT BUỘC" : "Tùy chọn")
                  .append(", kiểu ").append(slot.dataType().name())
                  .append(", nhãn: \"").append(slot.label()).append("\"): ")
                  .append(slot.llmHint()).append("\n");
            }
        }
        return sb.toString();
    }
}
