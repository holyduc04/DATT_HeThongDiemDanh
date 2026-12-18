package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.RequestWithdrawalService;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.payroll.service.SalaryAdvanceService;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * ActionContract thu hồi các đơn tự phục vụ đang chờ duyệt
 * (Nghỉ phép, Làm thêm giờ, Đổi ca, Giải trình chấm công, Tạm ứng lương, Điểm danh từ xa).
 */
@Component
@NoArgsConstructor
public class CancelSubmittedRequestContract extends AbstractChatbotActionContract {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final List<EmployeeRequestType> REQUEST_TYPES = List.of(
            EmployeeRequestType.LEAVE,
            EmployeeRequestType.OVERTIME,
            EmployeeRequestType.SHIFT_CHANGE,
            EmployeeRequestType.ATTENDANCE_CORRECTION
    );

    private record PendingCandidate(
            String kind,
            String kindLabel,
            Long id,
            LocalDate startDate,
            LocalDate endDate,
            Integer month,
            Integer year,
            String periodLabel,
            String summaryText
    ) {}

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private SalaryAdvanceRepository salaryAdvanceRepository;

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Autowired(required = false)
    private RequestWithdrawalService requestWithdrawalService;

    @Autowired(required = false)
    private SalaryAdvanceService salaryAdvanceService;

    public CancelSubmittedRequestContract(
            EmployeeRequestRepository employeeRequestRepository,
            SalaryAdvanceRepository salaryAdvanceRepository,
            AttendanceRepository attendanceRepository,
            RequestWithdrawalService requestWithdrawalService,
            SalaryAdvanceService salaryAdvanceService) {
        this.employeeRequestRepository = employeeRequestRepository;
        this.salaryAdvanceRepository = salaryAdvanceRepository;
        this.attendanceRepository = attendanceRepository;
        this.requestWithdrawalService = requestWithdrawalService;
        this.salaryAdvanceService = salaryAdvanceService;
    }

    @Override
    public ActionType getActionType() {
        return ActionType.CANCEL_SUBMITTED_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Thu hồi đơn đã gửi";
    }

    @Override
    public String getDescription() {
        return "Thu hồi hoặc hủy đơn đã gửi đang chờ phê duyệt (đơn nghỉ phép, làm thêm giờ, đổi ca, giải trình chấm công, tạm ứng lương, điểm danh từ xa).";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận thu hồi đơn";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of();
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("targetKind", "requestId", "targetDate", "reason");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.optional("targetKind", "Loại đơn cần thu hồi", SlotDefinition.SlotDataType.TEXT,
                        "LEAVE | OVERTIME | SHIFT_CHANGE | ATTENDANCE_CORRECTION | SALARY_ADVANCE | REMOTE_CHECKIN (nếu người dùng có nêu)"),
                SlotDefinition.optional("targetDate", "Ngày của đơn", SlotDefinition.SlotDataType.DATE,
                        "Ngày của đơn cần thu hồi định dạng YYYY-MM-DD nếu người dùng có nêu"),
                SlotDefinition.optional("requestId", "Mã đơn", SlotDefinition.SlotDataType.NUMBER,
                        "ID đơn cần thu hồi nếu người dùng có nêu"),
                SlotDefinition.optional("reason", "Lý do thu hồi", SlotDefinition.SlotDataType.TEXT,
                        "Lý do thu hồi đơn nếu người dùng có nêu")
        );
    }

    @Override
    protected ActionEvaluationResult evaluateBusinessRules(User user, Map<String, Object> enriched) {
        String normalizedKind = normalizeTargetKind(enriched.get("targetKind"));
        Long requestedId = parseLong(enriched.get("requestId"));
        LocalDate targetDate = parseDate(enriched.get("targetDate"));

        List<PendingCandidate> candidates = loadPendingCandidates(user.getId());
        if (candidates.isEmpty()) {
            return ActionEvaluationResult.noActionNeeded(
                    "Hiện tại bạn không có đơn nào đang ở trạng thái chờ phê duyệt để thu hồi.", enriched);
        }

        List<PendingCandidate> filtered = candidates.stream()
                .filter(c -> normalizedKind == null || c.kind().equals(normalizedKind))
                .filter(c -> requestedId == null || Objects.equals(c.id(), requestedId))
                .filter(c -> targetDate == null || matchesDate(c, targetDate))
                .toList();

        if (filtered.isEmpty()) {
            String summary = formatCandidateList(candidates);
            return ActionEvaluationResult.noActionNeeded(
                    "Không tìm thấy đơn chờ duyệt khớp điều kiện bạn nêu. Các đơn hiện đang chờ duyệt của bạn gồm:\n" + summary,
                    enriched);
        }

        if (filtered.size() > 1) {
            String summary = formatCandidateList(filtered);
            return ActionEvaluationResult.rejected(
                    "Bạn đang có " + filtered.size() + " đơn chờ phê duyệt khớp điều kiện:\n" + summary
                            + "\nVui lòng nêu rõ loại đơn và ngày của đơn muốn thu hồi để tránh thu hồi nhầm.");
        }

        PendingCandidate match = filtered.get(0);
        // Kiểm tra khóa kỳ công sớm ngay tại Pre-flight Gate (dùng cổng chung từ AbstractChatbotActionContract)
        if (!"SALARY_ADVANCE".equals(match.kind()) && match.startDate() != null) {
            String gateError = checkTimesheetGate(user, match.startDate(), match.endDate());
            if (gateError != null) {
                return ActionEvaluationResult.rejected(
                        "Không thể thu hồi " + match.kindLabel() + " (" + match.periodLabel() + "): " + gateError);
            }
        }

        enriched.put("resolvedKind", match.kind());
        enriched.put("resolvedId", match.id());
        enriched.put("resolvedSummary", match.summaryText());

        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        fields.add(new ActionEvaluationResult.DisplayField("Loại đơn", match.kindLabel()));
        fields.add(new ActionEvaluationResult.DisplayField("Thời gian / Kỳ", match.periodLabel()));
        fields.add(new ActionEvaluationResult.DisplayField("Nội dung đơn", match.summaryText()));
        fields.add(new ActionEvaluationResult.DisplayField("Trạng thái hiện tại", "Chờ phê duyệt"));
        if (enriched.get("reason") != null && !String.valueOf(enriched.get("reason")).isBlank()) {
            fields.add(new ActionEvaluationResult.DisplayField("Lý do thu hồi", String.valueOf(enriched.get("reason")).trim()));
        }

        String note = match.kindLabel() + " (" + match.periodLabel()
                + ") đang ở trạng thái Chờ phê duyệt và đủ điều kiện thu hồi.";
        return ActionEvaluationResult.ready("Thu hồi " + match.kindLabel(), note, enriched, fields);
    }

    @Override
    protected Long executeBusinessAction(User actor, Map<String, Object> safePayload) {
        String kind = normalizeTargetKind(safePayload.get("resolvedKind"));
        Long id = parseLong(safePayload.get("resolvedId"));
        if (kind == null || id == null) {
            ActionEvaluationResult reeval = evaluatePrerequisites(actor, safePayload);
            if (!reeval.valid() || reeval.enrichedSlots() == null) {
                throw new IllegalStateException(reeval.advisoryFactText() != null
                        ? reeval.advisoryFactText()
                        : "Không xác định được đơn cần thu hồi");
            }
            kind = normalizeTargetKind(reeval.enrichedSlots().get("resolvedKind"));
            id = parseLong(reeval.enrichedSlots().get("resolvedId"));
        }
        String reason = safePayload.get("reason") != null ? String.valueOf(safePayload.get("reason")).trim() : null;

        switch (kind) {
            case "LEAVE", "OVERTIME" -> {
                if (requestWithdrawalService == null) {
                    throw new IllegalStateException("Dịch vụ thu hồi đơn nghỉ/OT chưa sẵn sàng");
                }
                requestWithdrawalService.cancelPendingLeaveOrOvertime(id, actor, reason);
                return id;
            }
            case "SHIFT_CHANGE" -> {
                if (requestWithdrawalService == null) {
                    throw new IllegalStateException("Dịch vụ thu hồi đơn đổi ca chưa sẵn sàng");
                }
                requestWithdrawalService.cancelShiftChange(id, actor, reason);
                return id;
            }
            case "ATTENDANCE_CORRECTION" -> {
                if (requestWithdrawalService == null) {
                    throw new IllegalStateException("Dịch vụ thu hồi đơn giải trình chưa sẵn sàng");
                }
                requestWithdrawalService.cancelAttendanceCorrection(id, actor, reason);
                return id;
            }
            case "SALARY_ADVANCE" -> {
                if (salaryAdvanceService == null) {
                    throw new IllegalStateException("Dịch vụ thu hồi tạm ứng chưa sẵn sàng");
                }
                salaryAdvanceService.cancelAdvance(id, actor, reason);
                return id;
            }
            case "REMOTE_CHECKIN" -> {
                if (requestWithdrawalService == null) {
                    throw new IllegalStateException("Dịch vụ thu hồi chấm công từ xa chưa sẵn sàng");
                }
                requestWithdrawalService.cancelRemoteCheckIn(id, actor, reason);
                return null;
            }
            default -> throw new IllegalArgumentException("Loại đơn không hỗ trợ thu hồi: " + kind);
        }
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        String kind = slots != null ? normalizeTargetKind(slots.get("resolvedKind")) : null;
        if ("SALARY_ADVANCE".equals(kind)) {
            return "/employee/compensation";
        }
        if ("REMOTE_CHECKIN".equals(kind)) {
            return "/employee/dashboard";
        }
        return "/employee/leaves";
    }

    private List<PendingCandidate> loadPendingCandidates(Long userId) {
        List<PendingCandidate> out = new ArrayList<>();
        if (employeeRequestRepository != null) {
            List<EmployeeRequest> reqs = employeeRequestRepository
                    .findByRequestTypeInAndUserIdOrderByCreatedAtDesc(REQUEST_TYPES, userId);
            for (EmployeeRequest r : reqs) {
                if (r == null || r.getStatus() != ApprovalStatus.PENDING) continue;
                String kind = r.getRequestType().name();
                LocalDate start = r.getStartDate() != null ? r.getStartDate().toLocalDate() : null;
                LocalDate end = r.getEndDate() != null ? r.getEndDate().toLocalDate() : start;
                String periodLabel = formatDateRange(start, end);
                out.add(new PendingCandidate(
                        kind,
                        labelForKind(kind),
                        r.getId(),
                        start,
                        end,
                        null,
                        null,
                        periodLabel,
                        r.getReason() != null && !r.getReason().isBlank() ? r.getReason() : labelForKind(kind)
                ));
            }
        }
        if (salaryAdvanceRepository != null) {
            for (SalaryAdvance sa : salaryAdvanceRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
                if (sa == null || sa.getStatus() != ApprovalStatus.PENDING) continue;
                if (!"PENDING".equalsIgnoreCase(sa.getDisbursementStatus())) continue;
                String periodLabel = String.format("Kỳ %02d/%d", sa.getMonth(), sa.getYear());
                String summary = String.format("Tạm ứng %,d VNĐ%s",
                        sa.getAmount() != null ? sa.getAmount() : 0L,
                        sa.getReason() != null && !sa.getReason().isBlank() ? " — " + sa.getReason() : "");
                out.add(new PendingCandidate(
                        "SALARY_ADVANCE",
                        labelForKind("SALARY_ADVANCE"),
                        sa.getId(),
                        null,
                        null,
                        sa.getMonth(),
                        sa.getYear(),
                        periodLabel,
                        summary
                ));
            }
        }
        if (attendanceRepository != null) {
            for (Attendance att : attendanceRepository.findByUserIdAndStatusOrderByDateDesc(userId, AttendanceStatus.PENDING_REMOTE)) {
                if (att == null) continue;
                LocalDate d = att.getDate() != null ? att.getDate().toLocalDate() : null;
                out.add(new PendingCandidate(
                        "REMOTE_CHECKIN",
                        labelForKind("REMOTE_CHECKIN"),
                        att.getId(),
                        d,
                        d,
                        null,
                        null,
                        d != null ? d.format(DATE_FMT) : "Hôm nay",
                        att.getNote() != null && !att.getNote().isBlank() ? att.getNote() : "Điểm danh làm từ xa"
                ));
            }
        }
        return out;
    }

    private static boolean matchesDate(PendingCandidate c, LocalDate targetDate) {
        if (c.startDate() != null) {
            LocalDate end = c.endDate() != null ? c.endDate() : c.startDate();
            return !targetDate.isBefore(c.startDate()) && !targetDate.isAfter(end);
        }
        if (c.month() != null && c.year() != null) {
            return targetDate.getMonthValue() == c.month() && targetDate.getYear() == c.year();
        }
        return false;
    }

    private static String formatCandidateList(List<PendingCandidate> candidates) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < candidates.size(); i++) {
            PendingCandidate c = candidates.get(i);
            sb.append(i + 1).append(". **").append(c.kindLabel()).append("** (")
                    .append(c.periodLabel()).append("): ").append(c.summaryText()).append("\n");
        }
        return sb.toString().trim();
    }

    private static String formatDateRange(LocalDate start, LocalDate end) {
        if (start == null) return "Chưa rõ ngày";
        if (end == null || start.equals(end)) return start.format(DATE_FMT);
        return start.format(DATE_FMT) + " → " + end.format(DATE_FMT);
    }

    private static String labelForKind(String kind) {
        return switch (kind) {
            case "LEAVE" -> "Đơn xin nghỉ phép";
            case "OVERTIME" -> "Đơn đăng ký làm thêm giờ";
            case "SHIFT_CHANGE" -> "Đơn đổi / đăng ký ca";
            case "ATTENDANCE_CORRECTION" -> "Đơn giải trình chấm công";
            case "SALARY_ADVANCE" -> "Đơn đề nghị tạm ứng lương";
            case "REMOTE_CHECKIN" -> "Yêu cầu điểm danh từ xa";
            default -> "Đơn từ";
        };
    }

    private static String normalizeTargetKind(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return null;
        String upper = s.toUpperCase(Locale.ROOT);
        if (Set.of("LEAVE", "OVERTIME", "SHIFT_CHANGE", "ATTENDANCE_CORRECTION", "SALARY_ADVANCE", "REMOTE_CHECKIN")
                .contains(upper)) {
            return upper;
        }
        String ascii = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd');
        if (ascii.contains("tam ung") || ascii.contains("ung luong")) return "SALARY_ADVANCE";
        if (ascii.contains("tu xa") || ascii.contains("remote")) return "REMOTE_CHECKIN";
        if (ascii.contains("giai trinh") || ascii.contains("sua cong")) return "ATTENDANCE_CORRECTION";
        if (ascii.contains("doi ca") || ascii.contains("chuyen ca") || ascii.contains("dang ky ca")) return "SHIFT_CHANGE";
        if (ascii.contains("tang ca") || ascii.contains("lam them") || ascii.contains("ot")) return "OVERTIME";
        if (ascii.contains("nghi")) return "LEAVE";
        return null;
    }

    private static Long parseLong(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) return n.longValue();
        try {
            String s = String.valueOf(raw).trim();
            return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : Long.parseLong(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static LocalDate parseDate(Object raw) {
        if (raw == null) return null;
        try {
            String s = String.valueOf(raw).trim();
            return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : LocalDate.parse(s);
        } catch (Exception e) {
            return null;
        }
    }
}
