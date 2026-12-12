package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@NoArgsConstructor
public class LeaveRequestContract implements ActionContract {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private ActionDependencyEvaluator actionDependencyEvaluator;

    public LeaveRequestContract(ActionDependencyEvaluator actionDependencyEvaluator) {
        this.actionDependencyEvaluator = actionDependencyEvaluator;
    }

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_LEAVE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn xin nghỉ phép";
    }

    @Override
    public String getDescription() {
        return "Tạo đơn xin nghỉ phép năm, nghỉ ốm, nghỉ việc riêng hoặc nghỉ không hưởng lương theo một hoặc nhiều khoảng ngày cụ thể.";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("startDate", "endDate");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("dateRanges", "excludedDates", "leaveTypeName", "reason", "acceptUnpaidExcess");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("startDate", "Ngày bắt đầu nghỉ", SlotDefinition.SlotDataType.DATE,
                        "Ngày bắt đầu nghỉ định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ ngày, tuyệt đối không tự đoán)")
                        .withAliases("fromDate", "from", "leaveDate", "date", "start"),
                SlotDefinition.required("endDate", "Ngày kết thúc nghỉ", SlotDefinition.SlotDataType.DATE,
                        "Ngày kết thúc nghỉ định dạng YYYY-MM-DD (nếu nghỉ 1 ngày thì bằng startDate; chỉ điền khi người dùng nêu rõ ngày)")
                        .withAliases("toDate", "to", "end"),
                SlotDefinition.optional("dateRanges", "Danh sách khoảng ngày nghỉ rời nhau", SlotDefinition.SlotDataType.TEXT,
                        "Mảng [{startDate, endDate}] khi nhân viên xin nghỉ nhiều khoảng rời nhau"),
                SlotDefinition.optional("excludedDates", "Ngày loại trừ (vẫn đi làm)", SlotDefinition.SlotDataType.TEXT,
                        "Mảng YYYY-MM-DD các ngày nhân viên vẫn đi làm trong khoảng xin nghỉ"),
                SlotDefinition.optional("leaveTypeName", "Loại hình nghỉ", SlotDefinition.SlotDataType.TEXT,
                        "Nghỉ phép năm | Nghỉ ốm | Nghỉ việc riêng | Nghỉ không hưởng lương")
                        .withAliases("leaveType", "type"),
                SlotDefinition.optional("reason", "Lý do xin nghỉ", SlotDefinition.SlotDataType.TEXT,
                        "Lý do xin nghỉ cụ thể do nhân viên cung cấp")
        );
    }

    @Override
    public List<SlotDefinition> getMissingRequiredSlots(Map<String, Object> collectedSlots) {
        if (collectedSlots != null && !parseDateRanges(collectedSlots).isEmpty()) {
            return List.of();
        }
        return ActionContract.super.getMissingRequiredSlots(collectedSlots);
    }

    @Override
    public Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        Map<String, Object> enriched = ActionContract.super.enrichDefaults(user, payload);
        List<LocalDate[]> parsedRanges = parseDateRanges(enriched);
        if (!parsedRanges.isEmpty()) {
            LocalDate firstStart = parsedRanges.get(0)[0];
            LocalDate lastEnd = parsedRanges.get(parsedRanges.size() - 1)[1];
            enriched.putIfAbsent("startDate", firstStart.toString());
            enriched.putIfAbsent("endDate", lastEnd.toString());
        } else if (enriched.get("startDate") != null
                && (enriched.get("endDate") == null || String.valueOf(enriched.get("endDate")).isBlank())) {
            enriched.put("endDate", enriched.get("startDate"));
        }
        enriched.putIfAbsent("leaveTypeName", "Nghỉ phép năm");
        enriched.putIfAbsent("reason", "Việc cá nhân");
        return enriched;
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        List<LocalDate[]> rawRanges = parseDateRanges(enriched);
        if (rawRanges.isEmpty()) {
            return ActionEvaluationResult.rejected("Định dạng ngày nghỉ không hợp lệ. Vui lòng cung cấp lại ngày bắt đầu và ngày kết thúc.");
        }
        Set<LocalDate> excludedDates = parseExcludedDates(enriched.get("excludedDates"));

        String rawReason = String.valueOf(enriched.getOrDefault("reason", "Việc cá nhân"));
        boolean hasExplicitReason = rawReason != null && !rawReason.isBlank() && !"Việc cá nhân".equalsIgnoreCase(rawReason);

        String titleOverride = getTitle();
        String draftStatus = "READY_TO_SUBMIT";
        List<ActionDependencyEvaluator.DateSegment> effectiveSegments = new ArrayList<>();
        String holeNote = null;
        String summaryNote;

        if (actionDependencyEvaluator != null && user != null) {
            var report = actionDependencyEvaluator.evaluateMultiRangeLeaveDependencies(
                    user, rawRanges, excludedDates, rawReason, hasExplicitReason);
            enriched.put("managerName", report.getManagerName());
            enriched.put("managerEmail", report.getManagerEmail());
            enriched.put("availableLeaveDays", report.getAvailableLeaveDays());
            enriched.put("workingDays", report.getDeductibleWorkingDays());
            enriched.put("hasShiftAssigned", report.isHasShiftAssigned());
            enriched.put("shortNotice", report.isShortNotice());
            enriched.put("advanceNoticeHours", report.getAdvanceNoticeHours());
            holeNote = report.getHolePunchingExplanation();

            if (report.isAllHoles()) {
                return ActionEvaluationResult.noActionNeeded(report.getFormattedAdvisoryText(), enriched);
            }

            if (report.getOverlappingRequestsCount() > 0) {
                return ActionEvaluationResult.rejected(report.getFormattedAdvisoryText());
            }

            effectiveSegments = report.getEffectiveSegments();
            long remainingAnnual = Math.max(0, report.getAvailableLeaveDays());
            List<Map<String, Object>> serializedSegments = new ArrayList<>();
            boolean hasPaidSegment = false;
            boolean hasUnpaidSegment = false;

            for (ActionDependencyEvaluator.DateSegment seg : effectiveSegments) {
                Map<String, Object> segMap = new LinkedHashMap<>();
                segMap.put("startDate", seg.startDate().toString());
                segMap.put("endDate", seg.endDate().toString());
                segMap.put("deductibleDays", seg.deductibleDays());

                if (remainingAnnual >= seg.deductibleDays()) {
                    segMap.put("leaveTypeName", "Nghỉ phép năm");
                    segMap.put("acceptUnpaidExcess", false);
                    remainingAnnual -= seg.deductibleDays();
                    hasPaidSegment = true;
                } else if (remainingAnnual > 0) {
                    segMap.put("leaveTypeName", "Nghỉ phép năm");
                    segMap.put("acceptUnpaidExcess", true);
                    remainingAnnual = 0;
                    hasPaidSegment = true;
                    hasUnpaidSegment = true;
                } else {
                    segMap.put("leaveTypeName", "Nghỉ không hưởng lương");
                    segMap.put("acceptUnpaidExcess", true);
                    hasUnpaidSegment = true;
                }
                serializedSegments.add(segMap);
            }
            enriched.put("effectiveSegments", serializedSegments);
            enriched.put("segmentCount", serializedSegments.size());
            if (!effectiveSegments.isEmpty()) {
                enriched.put("startDate", effectiveSegments.get(0).startDate().toString());
                enriched.put("endDate", effectiveSegments.get(effectiveSegments.size() - 1).endDate().toString());
            }

            if (report.isOutOfBalance()) {
                enriched.put("acceptUnpaidExcess", true);
                if (hasPaidSegment && hasUnpaidSegment) {
                    enriched.put("leaveTypeName", "Nghỉ phép năm + Nghỉ không hưởng lương");
                    titleOverride = effectiveSegments.size() > 1
                            ? String.format("Gửi %d đơn xin nghỉ (kết hợp phép năm & không lương)", effectiveSegments.size())
                            : "Đơn xin nghỉ phép (phần vượt tính không hưởng lương)";
                    summaryNote = String.format(
                            "Tổng %d ngày làm việc thực tế (quỹ phép khả dụng: %d ngày). Phần vượt sẽ tự động tính nghỉ không hưởng lương.",
                            report.getDeductibleWorkingDays(), report.getAvailableLeaveDays());
                } else {
                    enriched.put("leaveTypeName", report.getRecommendedLeaveType());
                    titleOverride = effectiveSegments.size() > 1
                            ? String.format("Gửi %d đơn xin %s", effectiveSegments.size(), report.getRecommendedLeaveType().toLowerCase())
                            : "Đơn xin " + report.getRecommendedLeaveType().toLowerCase();
                    summaryNote = String.format(
                            "Đã tự động chuyển sang diện %s do số dư phép năm khả dụng (%d ngày) không đủ để trừ %d ngày làm việc.",
                            report.getRecommendedLeaveType(), report.getAvailableLeaveDays(), report.getDeductibleWorkingDays());
                }
            } else {
                titleOverride = effectiveSegments.size() > 1
                        ? String.format("Gửi %d đơn xin nghỉ phép", effectiveSegments.size())
                        : getTitle();
                summaryNote = String.format("Nghỉ %d ngày làm việc thực tế qua %d đơn (Quỹ phép khả dụng: %d ngày).",
                        report.getDeductibleWorkingDays(), effectiveSegments.size(), report.getAvailableLeaveDays());
            }
        } else {
            List<LocalDate[]> normalized = ActionDependencyEvaluator.normalizeDateRanges(rawRanges, excludedDates);
            for (LocalDate[] pair : normalized) {
                effectiveSegments.add(new ActionDependencyEvaluator.DateSegment(pair[0], pair[1], 1, 0, List.of(), false));
            }
            summaryNote = String.format("Dự kiến nghỉ %d đoạn thời gian.", effectiveSegments.size());
        }

        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        if (effectiveSegments.size() <= 1 && !effectiveSegments.isEmpty()) {
            fields.add(new ActionEvaluationResult.DisplayField("Thời gian", effectiveSegments.get(0).formatLabel()));
        } else {
            for (int i = 0; i < effectiveSegments.size(); i++) {
                ActionDependencyEvaluator.DateSegment seg = effectiveSegments.get(i);
                fields.add(new ActionEvaluationResult.DisplayField(
                        "Đoạn nghỉ " + (i + 1),
                        seg.formatLabel() + " (" + seg.deductibleDays() + " ngày)"));
            }
        }
        if (enriched.get("workingDays") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Tổng ngày tính trừ", enriched.get("workingDays") + " ngày"));
        }
        if (holeNote != null && !holeNote.isBlank()) {
            fields.add(new ActionEvaluationResult.DisplayField("Ngày miễn trừ tự động", holeNote));
        }
        if (!excludedDates.isEmpty()) {
            String exclStr = excludedDates.stream().sorted().map(d -> d.format(DATE_FMT)).collect(Collectors.joining(", "));
            fields.add(new ActionEvaluationResult.DisplayField("Ngày vẫn đi làm", exclStr));
        }
        fields.add(new ActionEvaluationResult.DisplayField("Loại nghỉ", String.valueOf(enriched.get("leaveTypeName"))));
        fields.add(new ActionEvaluationResult.DisplayField("Lý do", rawReason));
        if (enriched.get("managerName") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Người tiếp nhận duyệt", String.valueOf(enriched.get("managerName"))));
        }

        return new ActionEvaluationResult(true, false, draftStatus, titleOverride, summaryNote, summaryNote, enriched, fields);
    }

    @SuppressWarnings("unchecked")
    private List<LocalDate[]> parseDateRanges(Map<String, Object> slots) {
        List<LocalDate[]> ranges = new ArrayList<>();
        Object rawDateRanges = slots.get("dateRanges");
        if (rawDateRanges instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    LocalDate s = tryParseDate(map.get("startDate"));
                    LocalDate e = tryParseDate(map.get("endDate"));
                    if (s != null) {
                        ranges.add(new LocalDate[]{s, e != null ? e : s});
                    }
                } else if (item instanceof String str) {
                    LocalDate d = tryParseDate(str);
                    if (d != null) {
                        ranges.add(new LocalDate[]{d, d});
                    }
                }
            }
        }
        if (ranges.isEmpty()) {
            LocalDate start = tryParseDate(slots.get("startDate"));
            LocalDate end = tryParseDate(slots.get("endDate"));
            if (start != null) {
                ranges.add(new LocalDate[]{start, end != null ? end : start});
            }
        }
        return ranges;
    }

    private Set<LocalDate> parseExcludedDates(Object rawExcluded) {
        Set<LocalDate> result = new LinkedHashSet<>();
        if (rawExcluded instanceof List<?> list) {
            for (Object item : list) {
                LocalDate d = tryParseDate(item);
                if (d != null) {
                    result.add(d);
                }
            }
        } else if (rawExcluded instanceof String str && !str.isBlank()) {
            for (String token : str.split("[,;\\s]+")) {
                LocalDate d = tryParseDate(token);
                if (d != null) {
                    result.add(d);
                }
            }
        }
        return result;
    }

    private LocalDate tryParseDate(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return null;
        try {
            return LocalDate.parse(s);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/employee/leaves";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi đơn";
    }
}
