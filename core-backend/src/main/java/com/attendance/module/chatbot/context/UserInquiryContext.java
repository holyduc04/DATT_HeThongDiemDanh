package com.attendance.module.chatbot.context;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Ngữ cảnh nghiệp vụ tổng hợp đa chiều (Multi-Domain Composite Context Tree).
 * Hỗ trợ nhận diện đồng thời nhiều Domain qua Set<BusinessDomain> activeDomains (quan hệ AND).
 */
public record UserInquiryContext(
        String rawMessage,
        User currentUser,
        Set<BusinessDomain> activeDomains,
        SubjectContext subject,
        TemporalFactCheckContext temporal,
        ShiftScheduleContext shift,
        AttendanceSummaryContext attendance,
        LeaveSummaryContext leave,
        DirectoryDomainContext directory,
        PayrollSummaryContext payroll,
        AdjustmentSummaryContext adjustment,
        DepartmentManagementContext departmentMgmt,
        List<ChatResponse.SourceItem> relevantPolicySources,
        String policyContextContent,
        boolean privacyViolationDetected,
        String privacyViolationMessage,
        Map<String, Object> metadata
) {
    public boolean hasDomain(BusinessDomain domain) {
        return activeDomains != null && activeDomains.contains(domain);
    }

    public boolean isSingleDomain(BusinessDomain domain) {
        return activeDomains != null && activeDomains.size() == 1 && activeDomains.contains(domain);
    }

    public UserInquiryContext withActiveDomains(Set<BusinessDomain> newDomains) {
        return new UserInquiryContext(
                rawMessage,
                currentUser,
                newDomains != null ? newDomains : EnumSet.of(BusinessDomain.GENERAL),
                subject,
                temporal,
                shift,
                attendance,
                leave,
                directory,
                payroll,
                adjustment,
                departmentMgmt,
                relevantPolicySources,
                policyContextContent,
                privacyViolationDetected,
                privacyViolationMessage,
                metadata
        );
    }
}
