package com.attendance.module.chatbot.engine.kg.gate;

/**
 * Outbound/Core Gate Port đối xứng với {@code ActionValidationRule} (nhánh Ghi) cho nhánh Đọc của Lõi Hexagon:
 * mọi truy vấn đồ thị ({@code query_domain_graph}) đều phải đi qua chuỗi {@link PreQueryGate}
 * theo thứ tự {@link #order()} tăng dần trước khi chạm DB/Adapter.
 */
public interface PreQueryGate {

    int order();

    String name();

    GateDecision evaluate(PreQueryContext context);
}
