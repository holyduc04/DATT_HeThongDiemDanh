package com.attendance.module.chatbot.engine.subject;

/**
 * Nguồn định vị hạt giống (Resolution Origin / Source Mode).
 */
public enum SeedOrigin {
    SELF,                   // Người dùng đang đăng nhập trong phiên (Session user)
    EXPLICIT_NAME,          // Tên hoặc mã được nhắc tới trong câu hỏi
    CONVERSATION_CONTEXT,   // Kế thừa thực thể từ turn chat trước (Memory)
    AUTHORIZED_SCOPE,       // Toàn bộ phạm vi mà người dùng có quyền xem
    ALL                     // Toàn bộ hệ thống (Tenant-wide)
}
