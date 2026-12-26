package com.attendance.module.chatbot.engine.kg;

import java.util.Set;

/**
 * Hợp đồng chuẩn cho mỗi lớp cạnh động (Operational Facet) trên Knowledge Graph.
 * Mọi loader đều hoạt động theo BATCH trên toàn bộ {@code subgraph.userIds()} —
 * dùng chung duy nhất 1 code path cho cả 1 cá nhân lẫn cả phòng ban/chi nhánh/toàn công ty (0 N+1).
 */
public interface GraphFacetLoader {

    /** Tên miền chuẩn hóa viết hoa (vd: SCHEDULE, LEAVE, ATTENDANCE). */
    String facet();

    /** Các facet tiền điều kiện cần được nạp trước trong DAG (Topological Order). */
    default Set<String> dependsOn() {
        return Set.of();
    }

    /** Nạp dữ liệu theo batch và gắn trực tiếp vào từng {@link UserNodeState} trong {@code subgraph}. */
    void hydrate(MaterializedSubgraph subgraph);
}
