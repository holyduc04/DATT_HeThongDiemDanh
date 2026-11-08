package com.attendance.module.chatbot.engine.subject;

/**
 * Lực lượng hình thái của Chủ thể truy vấn (Subject Form / Cardinality).
 */
public enum SubjectForm {
    INDIVIDUAL,   // Đơn thể: Đúng 1 cá nhân (Self, Manager, hay NV cụ thể)
    COLLECTIVE    // Tập thể: Một tập hợp người (Department, Branch, Company, Custom list)
}
