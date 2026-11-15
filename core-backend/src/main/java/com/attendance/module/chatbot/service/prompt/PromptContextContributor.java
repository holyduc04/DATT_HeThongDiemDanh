package com.attendance.module.chatbot.service.prompt;

import java.util.Optional;

/**
 * Hợp đồng chuẩn OCP để đóng góp một khối dữ liệu Ground-Truth vào Prompt cho Model.
 */
public interface PromptContextContributor {

    /** Thứ tự ưu tiên xuất hiện trong Prompt (nhỏ hơn đứng trước). */
    int order();

    /** Đóng góp một khối dữ liệu nếu ngữ cảnh hiện tại có thông tin phù hợp. */
    Optional<PromptSection> contribute(PromptAssemblyContext context);
}
