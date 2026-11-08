package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;

import java.util.Collections;
import java.util.List;

/**
 * Descriptor mô tả siêu dữ liệu (Metadata) và hàm xử lý của một năng lực thuộc tính.
 * Đóng vai trò là Node Vệ tinh (Satellite Capability Node) trên Đồ thị Năng lực của Bot.
 */
public record AttributeDescriptor(
        AttributeKey attributeKey,
        String key,
        BusinessDomain domain,
        String displayName,
        List<String> semanticAliases,
        String description,
        AttributeResolverHandler handler
) {
    public AttributeDescriptor {
        if (key == null && attributeKey != null) {
            key = attributeKey.name().toLowerCase();
        }
        if (semanticAliases == null) {
            semanticAliases = Collections.emptyList();
        }
        if (displayName == null) {
            displayName = key != null ? key : (attributeKey != null ? attributeKey.name() : "");
        }
    }

    /**
     * Constructor thuận tiện liên kết trực tiếp với AttributeKey chuẩn.
     */
    public AttributeDescriptor(
            AttributeKey attributeKey,
            BusinessDomain domain,
            String displayName,
            List<String> semanticAliases,
            String description,
            AttributeResolverHandler handler
    ) {
        this(attributeKey, attributeKey != null ? attributeKey.name().toLowerCase() : null,
                domain, displayName, semanticAliases, description, handler);
    }

    /**
     * Constructor thuận tiện cho các thuộc tính động mở rộng bằng chuỗi key tự do.
     */
    public AttributeDescriptor(
            String key,
            BusinessDomain domain,
            String displayName,
            List<String> semanticAliases,
            String description,
            AttributeResolverHandler handler
    ) {
        this(null, key, domain, displayName, semanticAliases, description, handler);
    }
}
