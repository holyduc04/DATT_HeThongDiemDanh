package com.attendance.module.chatbot.engine.model;

/**
 * Loại hạt giống khởi tạo cho chuỗi quan hệ SubjectPipeline.
 */
public enum SeedType {
    SELF,
    NAMED_USER,
    NAMED_DEPARTMENT,
    NAMED_BRANCH,
    MY_AUTHORIZED_SCOPE,
    ALL_TENANT,
    CONTEXT_USER,
    CONTEXT_DEPARTMENT,
    CONTEXT_BRANCH
}
