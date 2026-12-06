package com.attendance.module.chatbot.engine.evaluator.graph;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.evaluator.provider.DomainAttributeProvider;

import java.util.*;

/**
 * Node Gốc (Root Node) đại diện cho một Domain nghiệp vụ trên Đồ thị Năng lực (Domain Capability Graph).
 * Quản lý các Node Vệ tinh (Satellite Capability Nodes) thuộc quyền sở hữu của Domain đó.
 */
public class DomainNode {

    private final BusinessDomain domain;
    private final DomainAttributeProvider provider;
    private final Map<String, SatelliteCapabilityNode> capabilities = new LinkedHashMap<>();

    public DomainNode(BusinessDomain domain, DomainAttributeProvider provider) {
        this.domain = domain;
        this.provider = provider;
    }

    public BusinessDomain getDomain() {
        return domain;
    }

    public DomainAttributeProvider getProvider() {
        return provider;
    }

    public void addCapability(SatelliteCapabilityNode node) {
        if (node != null && node.getKey() != null) {
            this.capabilities.put(node.getKey().toLowerCase(), node);
        }
    }

    public Optional<SatelliteCapabilityNode> getCapability(String key) {
        if (key == null) return Optional.empty();
        return Optional.ofNullable(capabilities.get(key.toLowerCase()));
    }

    public Collection<SatelliteCapabilityNode> getCapabilities() {
        return Collections.unmodifiableCollection(capabilities.values());
    }

    @Override
    public String toString() {
        return "DomainNode{" +
                "domain=" + domain +
                ", capabilityCount=" + capabilities.size() +
                '}';
    }
}
