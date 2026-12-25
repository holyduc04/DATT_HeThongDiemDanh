package com.attendance.module.workday.domain.model;

/**
 * Hành động xử lý trực tiếp cho một ca đang ở trạng thái chưa hoàn tất trên bảng công nháp.
 * Không phải trạng thái nghiệp vụ mới, mà là mã gợi ý thao tác cho giao diện quản trị.
 */
public enum WorkdayResolutionAction {
    MANUAL_CHECKOUT,
    APPROVE_REMOTE,
    MARK_ABSENT
}
