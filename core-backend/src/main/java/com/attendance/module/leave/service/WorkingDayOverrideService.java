package com.attendance.module.leave.service;

import com.attendance.module.leave.model.WorkingDayOverride;
import com.attendance.module.leave.repository.WorkingDayOverrideRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkingDayOverrideService {

    private final WorkingDayOverrideRepository overrideRepository;

    public record OverrideItem(LocalDate workDate, Boolean isWorkingDay, String reason) {}

    @Transactional(readOnly = true)
    public List<WorkingDayOverride> listAll() {
        return overrideRepository.findAllByOrderByWorkDateAsc();
    }

    @Transactional
    public WorkingDayOverride upsertManual(LocalDate workDate, Boolean isWorkingDay, String reason) {
        if (workDate == null) {
            throw new IllegalArgumentException("Ngày điều chỉnh không được để trống");
        }
        boolean working = isWorkingDay == null || isWorkingDay;
        String cleanReason = reason != null && !reason.isBlank()
                ? reason.trim()
                : (working ? "Lịch làm bù / làm việc Thứ 7" : "Ngày nghỉ hoán đổi");
        List<WorkingDayOverride> existing = overrideRepository.findByWorkDate(workDate);
        WorkingDayOverride entity = (existing != null && !existing.isEmpty())
                ? existing.get(0)
                : WorkingDayOverride.builder().workDate(workDate).build();
        entity.setIsWorkingDay(working);
        entity.setReason(cleanReason);
        return overrideRepository.save(entity);
    }

    @Transactional
    public void deleteById(Long id) {
        if (id == null) return;
        overrideRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<WorkingDayOverride> findBySourcePolicyId(Long policyId) {
        if (policyId == null) return List.of();
        return overrideRepository.findBySourcePolicyIdOrderByWorkDateAsc(policyId);
    }

    @Transactional
    public List<WorkingDayOverride> syncReviewedOverrides(Long policyId, boolean policyActive, List<OverrideItem> items) {
        if (policyId == null) return List.of();
        overrideRepository.deleteBySourcePolicyId(policyId);
        if (!policyActive || items == null || items.isEmpty()) {
            return List.of();
        }
        // Deduplicate by workDate
        Map<LocalDate, OverrideItem> dedup = new LinkedHashMap<>();
        for (OverrideItem item : items) {
            if (item != null && item.workDate() != null) {
                dedup.put(item.workDate(), item);
            }
        }
        List<WorkingDayOverride> toSave = new ArrayList<>(dedup.size());
        for (OverrideItem item : dedup.values()) {
            toSave.add(WorkingDayOverride.builder()
                    .workDate(item.workDate())
                    .isWorkingDay(item.isWorkingDay() != null ? item.isWorkingDay() : Boolean.TRUE)
                    .reason(item.reason() != null && !item.reason().isBlank() ? item.reason().trim() : "Lịch làm bù theo thông báo #" + policyId)
                    .sourcePolicyId(policyId)
                    .build());
        }
        List<WorkingDayOverride> saved = overrideRepository.saveAll(toSave);
        log.info("Đã đồng bộ {} ngày làm bù/điều chỉnh vào working_day_overrides từ Policy id={}", saved.size(), policyId);
        return saved;
    }

    @Transactional
    public void removeBySourcePolicyId(Long policyId) {
        if (policyId == null) return;
        overrideRepository.deleteBySourcePolicyId(policyId);
        log.info("Đã gỡ các ngày làm bù liên kết với Policy id={}", policyId);
    }
}
