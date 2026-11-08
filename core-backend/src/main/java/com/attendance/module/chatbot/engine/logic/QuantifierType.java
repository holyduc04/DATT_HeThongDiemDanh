package com.attendance.module.chatbot.engine.logic;

/**
 * Lượng từ logic tập hợp trong câu hỏi truy vấn:
 * - INDIVIDUAL_LIST: Liệt kê chi tiết từng người (mặc định)
 * - COUNT: Đếm số lượng thỏa mãn điều kiện
 * - EXISTS_ANY: Tồn tại ít nhất một người (True/False + dẫn chứng)
 * - UNIVERSAL_ALL: Tất cả mọi người đều thỏa mãn (True/False + người chưa đạt)
 */
public enum QuantifierType {
    INDIVIDUAL_LIST,
    COUNT,
    EXISTS_ANY,
    UNIVERSAL_ALL
}
