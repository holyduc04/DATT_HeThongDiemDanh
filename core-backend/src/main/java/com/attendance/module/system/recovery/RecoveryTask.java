package com.attendance.module.system.recovery;

/**
 * SPI cho các tác vụ phục hồi dữ liệu định kỳ (idempotent) chạy nền khi ứng dụng khởi động lại sau sự cố/tắt máy.
 * Các implementation được đánh dấu {@code @Order} để chạy đúng thứ tự phụ thuộc trên luồng nền riêng.
 */
public interface RecoveryTask {

    String taskName();

    void recover();
}
