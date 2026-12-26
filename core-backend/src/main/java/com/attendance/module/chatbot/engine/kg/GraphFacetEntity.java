package com.attendance.module.chatbot.engine.kg;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Đánh dấu một JPA Entity tự động tham gia vào Knowledge Graph Ontology ({@link GraphOntologyRegistry}).
 * Khi thêm cột mới vào bảng tương ứng, {@link GraphOntologyRegistry} tự quét từ {@code information_schema.COLUMNS}
 * lúc khởi động và {@code SchemaDrivenFacetLoader} tự động nạp vào nút {@code USER} mà không cần sửa code Chatbot.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface GraphFacetEntity {

    /** Miền nghiệp vụ sở hữu bảng (vd: PAYROLL, ATTENDANCE, LEAVE, SCHEDULE, ORG). */
    String domain();

    /** Khóa lưu trên UserNodeState / JSON kết quả (vd: employmentProfile, contractSalaryVersions). */
    String facetKey();

    /** Mã quyền tối thiểu để đọc facet này qua GraphSecurityGate (để trống nếu là dữ liệu công vụ công khai). */
    String requiredPermission() default "";

    /** Cột khóa ngoại trỏ về bảng users.id. */
    String userIdColumn() default "user_id";

    /** Cột ngày bắt đầu hiệu lực (để trống nếu không phải bảng theo thời gian). */
    String effectiveFromColumn() default "";

    /** Cột ngày kết thúc hiệu lực (tùy chọn). */
    String effectiveToColumn() default "";

    /** Cột sắp xếp giảm dần khi lấy bản ghi mới nhất. */
    String orderByColumn() default "id";

    /** True nếu chỉ lấy 1 bản ghi hiệu lực mới nhất cho mỗi user; false để trả danh sách. */
    boolean latestOnly() default true;

    /** Danh sách cột nhạy cảm hoặc kỹ thuật bổ sung cần loại khỏi Graph. */
    String[] excludedColumns() default {};
}
