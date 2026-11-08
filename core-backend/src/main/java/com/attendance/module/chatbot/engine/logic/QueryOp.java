package com.attendance.module.chatbot.engine.logic;

/**
 * Phép toán truy vấn vị từ (Hỏi, Xác thực, Liệt kê, Đếm...).
 */
public enum QueryOp {
    ASK,
    VERIFY,
    LIST,
    COUNT,
    ELIGIBILITY,
    MAX,
    MIN
}
