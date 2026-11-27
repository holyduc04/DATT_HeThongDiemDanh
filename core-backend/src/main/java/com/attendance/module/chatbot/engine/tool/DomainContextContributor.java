package com.attendance.module.chatbot.engine.tool;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Khuôn cố định (Fixed Domain Spec) của một Domain trên kiến trúc Turn Blackboard:
 * <ul>
 *   <li>{@link #domain()}: Tên domain cố định.</li>
 *   <li>{@link #requiredInputKeys()}: Bộ khóa đầu vào cố định của domain (không sinh key theo câu hỏi).</li>
 *   <li>{@link #requiredPermission()}: Quyền MDO-RBAC cố định để cổng Permission trên Blackboard kiểm tra tập trung.</li>
 *   <li>{@link #enrichesDomains()} & {@link #causalOrder()}: Khai báo vị trí trên đồ thị nhân-quả (domain này làm rõ tiền điều kiện cho domain nào).</li>
 * </ul>
 */
public interface DomainContextContributor {

    String domain();

    default Set<String> requiredInputKeys() {
        return Set.of(
                DomainContextRequest.KEY_USER_ID,
                DomainContextRequest.KEY_START_DATE,
                DomainContextRequest.KEY_END_DATE
        );
    }

    default String requiredPermission() {
        return null;
    }

    default Set<String> enrichesDomains() {
        return Set.of();
    }

    default int causalOrder() {
        return 100;
    }

    Optional<Map<String, Object>> contribute(DomainContextRequest request);
}
