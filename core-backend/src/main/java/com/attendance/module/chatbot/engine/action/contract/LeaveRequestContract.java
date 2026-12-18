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
        return "Tạo đơn xin nghỉ phép theo một hoặc nhiều khoảng ngày cụ thể (hệ thống chỉ có 1 loại đơn xin nghỉ duy nhất: ưu tiên trừ phép năm hưởng nguyên lương, phần vượt quỹ nếu có sẽ tính nghỉ không hưởng lương sau khi xác nhận).";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("startDate", "endDate", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("dateRanges", "excludedDates", "acceptUnpaidExcess");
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
                SlotDefinition.required("reason", "Lý do xin nghỉ", SlotDefinition.SlotDataType.TEXT,
                        "Lý do xin nghỉ cụ thể do nhân viên cung cấp (bắt buộc hỏi nếu người dùng chưa nêu rõ, tuyệt đối không tự bịa lý do)"),
                SlotDefinition.optional("dateRanges", "Danh sách khoảng ngày nghỉ rời nhau", SlotDefinition.SlotDataType.TEXT,
                        "Mảng [{startDate, endDate}] khi nhân viên xin nghỉ nhiều khoảng rời nhau"),
                SlotDefinition.optional("excludedDates", "Ngày loại trừ (vẫn đi làm)", SlotDefinition.SlotDataType.TEXT,
                        "Mảng YYYY-MM-DD các ngày nhân viên vẫn đi làm trong khoảng xin nghỉ")
        );
    }

    @Override
    public List<SlotDefinition> getMissingRequiredSlots(Map<String, Object> collectedSlots) {
        boolean hasDateRanges = collectedSlots != null && !parseDateRanges(collectedSlots).isEmpty();
        List<SlotDefinition> missing = new ArrayList<>();
        for (SlotDefinition def : getSlotDefinitions()) {
            if (!def.required()) {
                continue;
            }
            if (hasDateRanges && ("startDate".equals(def.key()) || "endDate".equals(def.key()))) {
                continue;
            }
            Object val = collectedSlots != null ? collectedSlots.get(def.key()) : null;
            if (val == null || String.valueOf(val).isBlank()) {
                missing.add(def);
            }
        }
        return missing;
    }

    @Override
    public boolean requiresPlanApproval(ActionEvaluationResult eval) {
        if (eval == null || eval.enrichedSlots() == null) {
            return false;
        }
        Map<String, Object> slots = eval.enrichedSlots();
        Object unpaid = slots.get("unpaidDays");
        if (unpaid instanceof Number n && n.longValue() > 0) {
            return true;
        }
        if (Boolean.TRUE.equals(slots.get("acceptUnpaidExcess"))) {
            return true;
        }
        Object segCount = slots.get("segmentCount");
        if (segCount instanceof Number n && n.intValue() > 1) {
            return true;
        }
        return Boolean.TRUE.equals(slots.get("shortNotice"));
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

        String rawReason = enriched.get("reason") != null ? String.valueOf(enriched.get("reason")).trim() : "";
        boolean hasExplicitReason = !rawReason.isBlank();

        String titleOverride = getTitle();
        String draftStatus = "READY_TO_SUBMIT";
        List<ActionDependencyEvaluator.DateSegment> effectiveSegments = new ArrayList<>();
        String holeNote = null;
        String summaryNote;
        String payBreakdownLabel = "Trừ quỹ phép năm theo số dư thực tế";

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
            long totalPaidAnnual = 0;
            long totalUnpaidExcess = 0;
            List<Map<String, Object>> serializedSegments = new ArrayList<>();

            for (ActionDependencyEvaluator.DateSegment seg : effectiveSegments) {
                Map<String, Object> segMap = new LinkedHashMap<>();
                segMap.put("startDate", seg.startDate().toString());
                segMap.put("endDate", seg.endDate().toString());
                segMap.put("deductibleDays", seg.deductibleDays());

                long segPaid = Math.min(remainingAnnual, seg.deductibleDays());
                long segUnpaid = seg.deductibleDays() - segPaid;
                remainingAnnual -= segPaid;
                totalPaidAnnual += segPaid;
                totalUnpaidExcess += segUnpaid;

                // Luôn thống nhất 1 loại đơn xin nghỉ phép duy nhất (NGHI_PHEP)
                segMap.put("paidAnnualDays", segPaid);
                segMap.put("unpaidDays", segUnpaid);
                segMap.put("acceptUnpaidExcess", segUnpaid > 0);
                serializedSegments.add(segMap);
            }
            enriched.put("effectiveSegments", serializedSegments);
            enriched.put("segmentCount", serializedSegments.size());
            enriched.put("paidAnnualDays", totalPaidAnnual);
            enriched.put("unpaidDays", totalUnpaidExcess);
            enriched.put("acceptUnpaidExcess", totalUnpaidExcess > 0);
            if (!effectiveSegments.isEmpty()) {
                enriched.put("startDate", effectiveSegments.get(0).startDate().toString());
                enriched.put("endDate", effectiveSegments.get(effectiveSegments.size() - 1).endDate().toString());
            }

            if (totalUnpaidExcess > 0 && totalPaidAnnual > 0) {
                payBreakdownLabel = String.format("%d ngày phép năm hưởng lương · %d ngày vượt quỹ không hưởng lương",
                        totalPaidAnnual, totalUnpaidExcess);
            } else if (totalUnpaidExcess > 0) {
                payBreakdownLabel = String.format("%d ngày vượt quỹ phép (tính nghỉ không hưởng lương)", totalUnpaidExcess);
            } else {
                payBreakdownLabel = String.format("%d ngày phép năm hưởng nguyên lương", totalPaidAnnual);
            }

            titleOverride = effectiveSegments.size() > 1
                    ? String.format("Gửi %d đơn xin nghỉ phép", effectiveSegments.size())
                    : getTitle();

            StringBuilder noteBuilder = new StringBuilder();
            noteBuilder.append(String.format(
                    "Tổng cộng **%d ngày làm việc** cần xin nghỉ (quỹ phép năm khả dụng hiện tại: **%d ngày**). ",
                    report.getDeductibleWorkingDays(), report.getAvailableLeaveDays()));
            if (holeNote != null && !holeNote.isBlank()) {
                noteBuilder.append("Các ngày được miễn trừ tự động: ").append(holeNote).append(". ");
            }
            if (totalUnpaidExcess > 0) {
                noteBuilder.append(String.format(
                        "Phân bổ chế độ: **%s**. Lưu ý: vì quỹ phép năm không đủ, bấm nút xác nhận bên dưới đồng nghĩa bạn đồng ý tính **%d ngày vượt quỹ** sang nghỉ không hưởng lương.",
                        payBreakdownLabel, totalUnpaidExcess));
            } else {
                noteBuilder.append(String.format(
                        "Toàn bộ **%d ngày** sẽ trừ vào quỹ phép năm hưởng nguyên lương (còn lại **%d ngày** sau khi nghỉ).",
                        totalPaidAnnual, Math.max(0, report.getAvailableLeaveDays() - totalPaidAnnual)));
            }
            summaryNote = noteBuilder.toString();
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
        if (enriched.get("availableLeaveDays") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Quỹ phép năm khả dụng", enriched.get("availableLeaveDays") + " ngày"));
        }
        fields.add(new ActionEvaluationResult.DisplayField("Phân bổ chế độ", payBreakdownLabel));
        if (holeNote != null && !holeNote.isBlank()) {
            fields.add(new ActionEvaluationResult.DisplayField("Ngày miễn trừ tự động", holeNote));
        }
        if (!excludedDates.isEmpty()) {
            String exclStr = excludedDates.stream().sorted().map(d -> d.format(DATE_FMT)).collect(Collectors.joining(", "));
            fields.add(new ActionEvaluationResult.DisplayField("Ngày vẫn đi làm", exclStr));
        }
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
