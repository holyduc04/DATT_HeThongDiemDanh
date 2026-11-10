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

    public boolean supports(ActionType actionType) {
        return contracts.containsKey(actionType);
    }

    public Collection<ActionContract> getAllContracts() {
        return Collections.unmodifiableCollection(contracts.values());
    }
}
