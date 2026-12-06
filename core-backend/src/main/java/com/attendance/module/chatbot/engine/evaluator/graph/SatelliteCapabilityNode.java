package com.attendance.module.chatbot.engine.evaluator.graph;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.evaluator.provider.AttributeDescriptor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;

import java.util.List;

/**
 * Node Vệ tinh (Satellite Capability Node) trên Đồ thị Năng lực.
 * Đại diện cho một thuộc tính/khả năng nghiệp vụ cụ thể, chứa các cạnh ngữ nghĩa (Aliases, Description)
 * và cạnh thực thi trực tiếp (Handler Method Reference).
 */
public class SatelliteCapabilityNode {

    private final AttributeDescriptor descriptor;
    private final DomainNode domainNode;

    public SatelliteCapabilityNode(AttributeDescriptor descriptor, DomainNode domainNode) {
        this.descriptor = descriptor;
        this.domainNode = domainNode;
    }

    public AttributeDescriptor getDescriptor() {
        return descriptor;
    }

    public DomainNode getDomainNode() {
        return domainNode;
    }

    public String getKey() {
        return descriptor.key();
    }

    public AttributeKey getAttributeKey() {
        return descriptor.attributeKey();
    }

    public BusinessDomain getDomain() {
        return descriptor.domain();
    }

    public String getDisplayName() {
        return descriptor.displayName();
    }

    public List<String> getSemanticAliases() {
        return descriptor.semanticAliases();
    }

    public String getDescription() {
        return descriptor.description();
    }

    public List<AttributeKey> getPreconditionKeys() {
        return descriptor.preconditionKeys();
    }

    public List<AttributeKey> getCompanionKeys() {
        return descriptor.companionKeys();
    }

    /**
     * Kích hoạt hàm xử lý gắn trên Node (Invocation Edge)
     */
    public Object execute(Long userId, TimeWindow window) {
        if (descriptor.handler() != null) {
            return descriptor.handler().resolve(userId, window);
        }
        if (domainNode != null && domainNode.getProvider() != null && descriptor.attributeKey() != null) {
            return domainNode.getProvider().resolveAttribute(userId, descriptor.attributeKey(), window);
        }
        return null;
    }

    @Override
    public String toString() {
        return "SatelliteCapabilityNode{" +
                "key='" + getKey() + '\'' +
                ", domain=" + getDomain() +
                ", displayName='" + getDisplayName() + '\'' +
                '}';
    }
}
