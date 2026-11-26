package com.attendance.module.chatbot.engine.tool;

import java.util.Map;
import java.util.Optional;

/**
 * Hợp đồng đóng góp ngữ cảnh cô lập cho Blackboard liên-domain.
 * Mỗi domain tự kiểm tra requirement trong {@link DomainContextRequest#attributes()} và tự thực thi MDO-RBAC.
 */
public interface DomainContextContributor {

    String domain();

    Optional<Map<String, Object>> contribute(DomainContextRequest request);
}
