package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkingDayOverrideService {

    public static final List<CalendarExceptionDayType> OVERRIDE_TYPES = List.of(
            CalendarExceptionDayType.COMPENSATORY_WORKDAY,
            CalendarExceptionDayType.COMPENSATORY_OFF
    );

    private final CalendarExceptionRepository calendarExceptionRepository;

    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.system.service.AnnouncementScheduleSyncService announcementScheduleSyncService;

    public record OverrideItem(LocalDate workDate, Boolean isWorkingDay, String reason) {}

    public record WorkingDayOverrideResponse(
            Long id,
            LocalDate workDate,
            Boolean isWorkingDay,
            String reason,
            Long sourcePolicyId,
            Timestamp createdAt,
            Timestamp updatedAt
    ) {}

    @Transactional(readOnly = true)
    public List<WorkingDayOverrideResponse> listAll() {
        return calendarExceptionRepository.findByDayTypeInOrderByStartDateAsc(OVERRIDE_TYPES)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public WorkingDayOverrideResponse upsertManual(LocalDate workDate, Boolean isWorkingDay, String reason) {
        if (workDate == null) {
            throw new IllegalArgumentException("Ngày điều chỉnh không được để trống");
        }
        boolean working = isWorkingDay == null || isWorkingDay;
        String cleanReason = reason != null && !reason.isBlank()
                ? reason.trim()
                : (working ? "Ngày đi làm bù" : "Ngày nghỉ hoán đổi");
        List<CalendarException> existing = calendarExceptionRepository.findActiveOverridesOnDate(OVERRIDE_TYPES, workDate);
        CalendarException entity = (existing != null && !existing.isEmpty())
                ? existing.get(0)
                : CalendarException.builder().startDate(workDate).endDate(workDate).totalDays(1).build();
        entity.setTitle(cleanReason);
        entity.setDayType(working ? CalendarExceptionDayType.COMPENSATORY_WORKDAY : CalendarExceptionDayType.COMPENSATORY_OFF);
        entity.setStartDate(workDate);
        entity.setEndDate(workDate);
        entity.setTotalDays(1);
        entity.setPayMultiplier(working ? new BigDecimal("1.00") : BigDecimal.ZERO);
        entity.setIsRecurringYearly(false);
        entity.setDescription(cleanReason);
        entity.setStatus(AccountStatus.ACTIVE);
        CalendarException saved = calendarExceptionRepository.save(entity);
        if (announcementScheduleSyncService != null) {
            announcementScheduleSyncService.reconcileSingleException(saved, null);
        }
        return toResponse(saved);
    }

    @Transactional
    public void deleteById(Long id) {
        if (id == null) return;
        calendarExceptionRepository.findById(id)
                .filter(CalendarException::isOverride)
                .ifPresent(calendarExceptionRepository::delete);
    }

    @Transactional(readOnly = true)
    public List<WorkingDayOverrideResponse> findBySourcePolicyId(Long policyId) {
        if (policyId == null) return List.of();
        return calendarExceptionRepository
                .findBySourcePolicyIdAndDayTypeInOrderByStartDateAsc(policyId, OVERRIDE_TYPES)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public List<WorkingDayOverrideResponse> syncReviewedOverrides(Long policyId, boolean policyActive, List<OverrideItem> items) {
        if (policyId == null) return List.of();
        calendarExceptionRepository.deleteBySourcePolicyIdAndDayTypeIn(policyId, OVERRIDE_TYPES);
        if (!policyActive || items == null || items.isEmpty()) {
            return List.of();
        }
        Map<LocalDate, OverrideItem> dedup = new LinkedHashMap<>();
        for (OverrideItem item : items) {
            if (item != null && item.workDate() != null) {
                dedup.put(item.workDate(), item);
            }
        }
        List<CalendarException> toSave = new ArrayList<>(dedup.size());
        for (OverrideItem item : dedup.values()) {
            boolean working = item.isWorkingDay() == null || item.isWorkingDay();
            String cleanReason = item.reason() != null && !item.reason().isBlank()
                    ? item.reason().trim()
                    : "Lịch làm bù theo thông báo #" + policyId;
            toSave.add(CalendarException.builder()
                    .title(cleanReason)
                    .dayType(working ? CalendarExceptionDayType.COMPENSATORY_WORKDAY : CalendarExceptionDayType.COMPENSATORY_OFF)
                    .startDate(item.workDate())
                    .endDate(item.workDate())
                    .totalDays(1)
                    .payMultiplier(working ? new BigDecimal("1.00") : BigDecimal.ZERO)
                    .isRecurringYearly(false)
                    .description("Đồng bộ theo xác nhận của HR từ thông báo #" + policyId)
                    .sourcePolicyId(policyId)
                    .status(AccountStatus.ACTIVE)
                    .build());
        }
        List<CalendarException> saved = calendarExceptionRepository.saveAll(toSave);
        log.info("Đã đồng bộ {} ngày làm bù/điều chỉnh vào calendar_exceptions từ Policy id={}", saved.size(), policyId);
        return saved.stream().map(this::toResponse).toList();
    }

    @Transactional
    public void removeBySourcePolicyId(Long policyId) {
        if (policyId == null) return;
        calendarExceptionRepository.deleteBySourcePolicyIdAndDayTypeIn(policyId, OVERRIDE_TYPES);
        log.info("Đã gỡ các ngày làm bù liên kết với Policy id={}", policyId);
    }

    private WorkingDayOverrideResponse toResponse(CalendarException entity) {
        return new WorkingDayOverrideResponse(
                entity.getId(),
                entity.getStartDate(),
                entity.isCompensatoryWorkday(),
                entity.getTitle(),
                entity.getSourcePolicyId(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
