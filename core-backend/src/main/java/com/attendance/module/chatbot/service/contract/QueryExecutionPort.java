package com.attendance.module.chatbot.service.contract;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;

/**
 * Port thực thi truy vấn dữ liệu & đóng gói CoreFactEnvelope (ISP/DIP).
 */
public interface QueryExecutionPort {

    QueryPlanExecutor.ExecutionResult execute(String rawQuery, User currentUser);

    CoreFactEnvelope toFactEnvelope(QueryPlanExecutor.ExecutionResult result, User currentUser);
}
