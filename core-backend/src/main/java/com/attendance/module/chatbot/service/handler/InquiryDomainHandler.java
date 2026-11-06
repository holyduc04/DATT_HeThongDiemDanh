package com.attendance.module.chatbot.service.handler;

import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;

public interface InquiryDomainHandler {
    boolean canHandle(UserInquiryContext context);
    ChatResponse handle(UserInquiryContext context);
    int getOrder();
}
