package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kho đăng ký trung tâm các ActionContract trong toàn hệ thống (hỗ trợ cả ActionCode động và ActionType legacy).
 */
@Slf4j
@Component
public class ActionRegistry {

    private final Map<String, ActionContract> contracts = new ConcurrentHashMap<>();

    public ActionRegistry(List<ActionContract> registeredContracts) {
        if (registeredContracts != null) {
            for (ActionContract contract : registeredContracts) {
                String code = resolveCode(contract);
                if (!code.isEmpty()) {
                    contracts.put(code, contract);
                    log.info("Đã đăng ký ActionContract: [{}] - {}", code, contract.getTitle());
                }
            }
        }
    }

    private String resolveCode(ActionContract contract) {
        if (contract == null) return "";
        String code = contract.getActionCode();
        if ((code == null || code.isBlank()) && contract.getActionType() != null) {
            code = contract.getActionType().name();
        }
        return normalizeCode(code);
    }

    private String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    public Optional<ActionContract> getContract(ActionType actionType) {
        return actionType == null ? Optional.empty() : getContractByName(actionType.name());
    }

    public Optional<ActionContract> getContractByName(String actionCode) {
        String key = normalizeCode(actionCode);
        return key.isEmpty() ? Optional.empty() : Optional.ofNullable(contracts.get(key));
    }

    public boolean supports(ActionType actionType) {
        return actionType != null && supports(actionType.name());
    }

    public boolean supports(String actionCode) {
        String key = normalizeCode(actionCode);
        return !key.isEmpty() && contracts.containsKey(key);
    }

    public Collection<ActionContract> getAllContracts() {
        return Collections.unmodifiableCollection(contracts.values());
    }

    public List<ActionContract> getAuthorizedContracts(User user, DataScopeService dataScopeService) {
        return contracts.values().stream()
                .filter(c -> {
                    String perm = c.getRequiredPermission();
                    if (perm == null || perm.isBlank()) {
                        return true;
                    }
                    if (user == null || dataScopeService == null) {
                        return false;
                    }
                    return dataScopeService.canAccessUser(user.getId(), perm);
                })
                .sorted(Comparator.comparing(this::resolveCode))
                .toList();
    }

    /**
     * Sinh danh sách tóm tắt năng lực tác vụ ngắn gọn phục vụ gợi ý chủ động khi người dùng tán gẫu/nêu tình huống.
     */
    public String buildCapabilitySummaryPrompt() {
        return buildCapabilitySummaryPrompt(null, null);
    }

    public String buildCapabilitySummaryPrompt(User user, DataScopeService dataScopeService) {
        List<ActionContract> sorted = (user != null && dataScopeService != null)
                ? getAuthorizedContracts(user, dataScopeService)
                : contracts.values().stream()
                .sorted(Comparator.comparing(this::resolveCode))
                .toList();
        StringBuilder sb = new StringBuilder();
        for (ActionContract contract : sorted) {
            sb.append("- [").append(resolveCode(contract)).append("] ")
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
                .sorted(Comparator.comparing(this::resolveCode))
                .toList();
        for (ActionContract contract : sorted) {
            sb.append("- ActionType: ").append(resolveCode(contract))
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
