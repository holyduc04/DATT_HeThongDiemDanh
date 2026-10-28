package com.attendance.module.payroll.service;

import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.module.payroll.dto.SalaryAdvancePolicyRequest;
import com.attendance.module.payroll.dto.SalaryAdvancePolicyResponse;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SalaryAdvancePolicyService {
    private final JdbcTemplate jdbc;
    private final AuditLogService auditLogService;

    public List<SalaryAdvancePolicyResponse> list() {
        return jdbc.query("""
                SELECT id, effective_from, effective_to, max_per_request, max_per_month,
                       source_note, created_by FROM salary_advance_policies
                ORDER BY effective_from DESC, id DESC
                """, (rs, row) -> new SalaryAdvancePolicyResponse(
                rs.getLong("id"), rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getLong("max_per_request"), rs.getLong("max_per_month"),
                rs.getString("source_note"), rs.getLong("created_by")));
    }

    public SalaryAdvancePolicyResponse resolve(Integer month, Integer year) {
        if (month == null || month < 1 || month > 12 || year == null || year < 2020) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Kỳ tạm ứng không hợp lệ");
        }
        LocalDate period = LocalDate.of(year, month, 1);
        List<SalaryAdvancePolicyResponse> policies = jdbc.query("""
                SELECT id, effective_from, effective_to, max_per_request, max_per_month,
                       source_note, created_by FROM salary_advance_policies
                WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                """, (rs, row) -> new SalaryAdvancePolicyResponse(
                rs.getLong("id"), rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getLong("max_per_request"), rs.getLong("max_per_month"),
                rs.getString("source_note"), rs.getLong("created_by")), Date.valueOf(period), Date.valueOf(period));
        if (policies.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ tạm ứng chưa có chính sách hạn mức duy nhất có hiệu lực");
        }
        return policies.get(0);
    }

    @Transactional
    public SalaryAdvancePolicyResponse create(SalaryAdvancePolicyRequest request, Long actorId) {
        LocalDate from = request.effectiveFrom();
        LocalDate to = request.effectiveTo();
        if (from == null || from.getDayOfMonth() != 1 || to != null && !to.equals(to.withDayOfMonth(to.lengthOfMonth()))
                || to != null && to.isBefore(from) || request.maxPerRequest() == null
                || request.maxPerMonth() == null || request.maxPerRequest() <= 0
                || request.maxPerMonth() <= 0 || request.maxPerRequest() > request.maxPerMonth()
                || request.sourceNote() == null || request.sourceNote().isBlank()
                || request.sourceNote().trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chính sách tạm ứng cần kỳ hiệu lực trọn tháng, hạn mức hợp lệ và căn cứ tối đa 500 ký tự");
        }
        lockPolicy();
        List<Long> predecessors = jdbc.queryForList("""
                SELECT id FROM salary_advance_policies
                WHERE effective_to IS NULL AND effective_from < ?
                FOR UPDATE
                """, Long.class, Date.valueOf(from));
        if (predecessors.size() > 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Có nhiều chính sách tạm ứng đang mở; cần đối soát trước khi ban hành");
        }
        if (!predecessors.isEmpty()) {
            LocalDate previousEnd = from.minusDays(1);
            Long predecessorId = predecessors.get(0);
            jdbc.update("UPDATE salary_advance_policies SET effective_to = ? WHERE id = ?",
                    Date.valueOf(previousEnd), predecessorId);
            auditLogService.record("CLOSE_SALARY_ADVANCE_POLICY", "SalaryAdvancePolicy", predecessorId,
                    String.valueOf(actorId), "effectiveTo=NULL", "effectiveTo=" + previousEnd);
        }
        Integer overlap = jdbc.queryForObject("""
                SELECT COUNT(*) FROM salary_advance_policies
                WHERE (effective_to IS NULL OR effective_to >= ?)
                  AND (? IS NULL OR effective_from <= ?)
                """, Integer.class, Date.valueOf(from), to == null ? null : Date.valueOf(to),
                to == null ? null : Date.valueOf(to));
        if (overlap != null && overlap > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khoảng hiệu lực chính sách tạm ứng bị trùng");
        }
        jdbc.update("""
                INSERT INTO salary_advance_policies
                  (effective_from, effective_to, max_per_request, max_per_month, source_note, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, Date.valueOf(from), to == null ? null : Date.valueOf(to),
                request.maxPerRequest(), request.maxPerMonth(), request.sourceNote().trim(), actorId);
        SalaryAdvancePolicyResponse created = resolve(from.getMonthValue(), from.getYear());
        auditLogService.record("CREATE_SALARY_ADVANCE_POLICY", "SalaryAdvancePolicy", created.id(),
                String.valueOf(actorId), null, "effectiveFrom=" + from + "; effectiveTo=" + to
                        + "; maxPerRequest=" + request.maxPerRequest()
                        + "; maxPerMonth=" + request.maxPerMonth()
                        + "; sourceNote=" + request.sourceNote().trim());
        return created;
    }

    public void lockPolicy() {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
    }
}
