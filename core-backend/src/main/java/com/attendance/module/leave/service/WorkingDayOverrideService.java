package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.security.ResourceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkingDayOverrideService {

    public static final List<CalendarExceptionDayType> OVERRIDE_TYPES = List.of(
            CalendarExceptionDayType.COMPENSATORY_WORKDAY,
            CalendarExceptionDayType.COMPENSATORY_OFF
    );

    private static final Set<String> VALID_OT_DAY_TYPES = Set.of("WORKDAY", "REST_DAY", "HOLIDAY");
    private static final BigDecimal ZERO_RATE = new BigDecimal("0.00");
    private static final BigDecimal FULL_RATE = new BigDecimal("1.00");

    private final CalendarExceptionRepository calendarExceptionRepository;

    @Lazy
    @Autowired(required = false)
    private com.attendance.module.system.service.AnnouncementScheduleSyncService announcementScheduleSyncService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    @Autowired(required = false)
    private DepartmentRepository departmentRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    public record OverrideItem(
            LocalDate workDate,
            LocalDate endDate,
            Boolean isWorkingDay,
            String reason,
            Long branchId,
            Long departmentId,
            Long shiftId,
            LocalTime overrideStartTime,
            LocalTime overrideEndTime,
            Boolean countsInNominalWorkdays,
            BigDecimal excusePayRate,
            Boolean exemptAnnualLeave,
            String otDayType,
            Boolean waiveLate,
            Boolean waiveEarlyLeave,
            Boolean allowRemoteWithoutGps
    ) {
        public OverrideItem(LocalDate workDate, Boolean isWorkingDay, String reason) {
            this(workDate, workDate, isWorkingDay, reason,
                    null, null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    public record ComposableRuleCommand(
            Long id,
            LocalDate workDate,
            LocalDate endDate,
            Boolean isWorkingDay,
            String reason,
            Long branchId,
            Long departmentId,
            Long shiftId,
            LocalTime overrideStartTime,
            LocalTime overrideEndTime,
            Boolean countsInNominalWorkdays,
            BigDecimal excusePayRate,
            Boolean exemptAnnualLeave,
            String otDayType,
            Boolean waiveLate,
            Boolean waiveEarlyLeave,
            Boolean allowRemoteWithoutGps
    ) {}

    public record WorkingDayOverrideResponse(
            Long id,
            LocalDate workDate,
            Boolean isWorkingDay,
            String reason,
            Long sourcePolicyId,
            Timestamp createdAt,
            Timestamp updatedAt,
            LocalDate endDate,
            Long branchId,
            Long departmentId,
            Long shiftId,
            LocalTime overrideStartTime,
            LocalTime overrideEndTime,
            Boolean countsInNominalWorkdays,
            BigDecimal excusePayRate,
            Boolean exemptAnnualLeave,
            String otDayType,
            Boolean waiveLate,
            Boolean waiveEarlyLeave,
            Boolean allowRemoteWithoutGps
    ) {}

    @Transactional(readOnly = true)
    public List<WorkingDayOverrideResponse> listAll() {
        return calendarExceptionRepository.findByDayTypeInOrderByStartDateAsc(OVERRIDE_TYPES)
                .stream()
                .filter(this::isVisibleToCurrentUser)
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public WorkingDayOverrideResponse upsertManual(LocalDate workDate, Boolean isWorkingDay, String reason) {
        return upsertRule(new ComposableRuleCommand(
                null, workDate, workDate, isWorkingDay, reason,
                null, null, null,
                null, null,
                null, null, null, null,
                null, null, null
        ));
    }

    @Transactional
    public WorkingDayOverrideResponse upsertRule(ComposableRuleCommand cmd) {
        if (cmd == null || cmd.workDate() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày điều chỉnh không được để trống");
        }
        LocalDate startDate = cmd.workDate();
        LocalDate endDate = cmd.endDate() != null ? cmd.endDate() : startDate;
        if (endDate.isBefore(startDate)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày kết thúc không được trước ngày bắt đầu");
        }

        if (cmd.overrideStartTime() != null && cmd.overrideEndTime() != null
                && !cmd.overrideStartTime().isBefore(cmd.overrideEndTime())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Giờ bắt đầu hiệu lực phải nhỏ hơn giờ kết thúc hiệu lực");
        }

        boolean working = cmd.isWorkingDay() == null || cmd.isWorkingDay();
        boolean countsInNominal = cmd.countsInNominalWorkdays() != null
                ? cmd.countsInNominalWorkdays()
                : working;

        BigDecimal excusePayRate = cmd.excusePayRate() != null
                ? cmd.excusePayRate().setScale(2, RoundingMode.HALF_UP)
                : FULL_RATE;
        if (excusePayRate.compareTo(ZERO_RATE) < 0 || excusePayRate.compareTo(FULL_RATE) > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tỷ lệ hưởng lương miễn trừ phải nằm trong khoảng 0.00 đến 1.00");
        }

        String otDayType = cmd.otDayType() != null && !cmd.otDayType().isBlank()
                ? cmd.otDayType().trim().toUpperCase()
                : (working ? "WORKDAY" : "REST_DAY");
        if (!VALID_OT_DAY_TYPES.contains(otDayType)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại ngày tăng ca không hợp lệ (chỉ chấp nhận WORKDAY, REST_DAY, HOLIDAY)");
        }

        boolean exemptAnnualLeave = cmd.exemptAnnualLeave() != null
                ? cmd.exemptAnnualLeave()
                : !working;
        boolean waiveLate = Boolean.TRUE.equals(cmd.waiveLate());
        boolean waiveEarlyLeave = Boolean.TRUE.equals(cmd.waiveEarlyLeave());
        boolean allowRemoteWithoutGps = Boolean.TRUE.equals(cmd.allowRemoteWithoutGps());

        Long resolvedBranchId = validateAndResolveScope(cmd.branchId(), cmd.departmentId(), cmd.shiftId());
        Long departmentId = cmd.departmentId();
        Long shiftId = cmd.shiftId();

        assertScopeAuthorized(resolvedBranchId, departmentId);
        assertRangeNotLocked(startDate, endDate);

        CalendarException entity;
        if (cmd.id() != null) {
            entity = calendarExceptionRepository.findById(cmd.id())
                    .filter(CalendarException::isOverride)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngoại lệ lịch với ID: " + cmd.id()));
            assertScopeAuthorized(entity.getBranchId(), entity.getDepartmentId());
            assertRangeNotLocked(entity.getStartDate(), entity.getEndDate());
        } else {
            // Chỉ cập nhật lại nếu trùng chính xác cùng ngày & cùng phạm vi (KHÔNG ghi đè quy tắc toàn công ty khi tạo quy tắc chi nhánh)
            List<CalendarException> existing = calendarExceptionRepository.findActiveOverridesOnDate(OVERRIDE_TYPES, startDate);
            entity = existing == null ? null : existing.stream()
                    .filter(e -> Objects.equals(e.getStartDate(), startDate)
                            && Objects.equals(e.getEndDate(), endDate)
                            && Objects.equals(e.getBranchId(), resolvedBranchId)
                            && Objects.equals(e.getDepartmentId(), departmentId)
                            && Objects.equals(e.getShiftId(), shiftId))
                    .findFirst()
                    .orElse(null);
            if (entity == null) {
                entity = CalendarException.builder().startDate(startDate).endDate(endDate).build();
            }
        }

        String cleanReason = cmd.reason() != null && !cmd.reason().isBlank()
                ? cmd.reason().trim()
                : (working ? "Ngày đi làm bù / điều chỉnh giờ" : (countsInNominal ? "Ngày ngừng việc hưởng lương" : "Ngày nghỉ hoán đổi"));

        int totalDays = (int) (ChronoUnit.DAYS.between(startDate, endDate) + 1);
        entity.setTitle(cleanReason);
        entity.setDayType(working ? CalendarExceptionDayType.COMPENSATORY_WORKDAY : CalendarExceptionDayType.COMPENSATORY_OFF);
        entity.setStartDate(startDate);
        entity.setEndDate(endDate);
        entity.setTotalDays(totalDays);
        entity.setPayMultiplier(working ? FULL_RATE : BigDecimal.ZERO);
        entity.setIsRecurringYearly(false);
        entity.setDescription(cleanReason);
        entity.setStatus(AccountStatus.ACTIVE);

        entity.setBranchId(resolvedBranchId);
        entity.setDepartmentId(departmentId);
        entity.setShiftId(shiftId);
        entity.setIsWorkingDay(working);
        entity.setOverrideStartTime(working ? cmd.overrideStartTime() : null);
        entity.setOverrideEndTime(working ? cmd.overrideEndTime() : null);
        entity.setCountsInNominalWorkdays(countsInNominal);
        entity.setExcusePayRate(excusePayRate);
        entity.setExemptAnnualLeave(exemptAnnualLeave);
        entity.setOtDayType(otDayType);
        entity.setWaiveLate(waiveLate);
        entity.setWaiveEarlyLeave(waiveEarlyLeave);
        entity.setAllowRemoteWithoutGps(allowRemoteWithoutGps);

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
                .ifPresent(existing -> {
                    assertScopeAuthorized(existing.getBranchId(), existing.getDepartmentId());
                    assertRangeNotLocked(existing.getStartDate(), existing.getEndDate());
                    calendarExceptionRepository.delete(existing);
                });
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
        Map<String, OverrideItem> dedup = new LinkedHashMap<>();
        for (OverrideItem item : items) {
            if (item != null && item.workDate() != null) {
                LocalDate end = item.endDate() != null && !item.endDate().isBefore(item.workDate())
                        ? item.endDate() : item.workDate();
                String key = item.workDate() + "|" + end + "|" + item.branchId() + "|" + item.departmentId() + "|" + item.shiftId();
                dedup.put(key, item);
            }
        }
        List<CalendarException> toSave = new ArrayList<>(dedup.size());
        for (OverrideItem item : dedup.values()) {
            boolean working = item.isWorkingDay() == null || item.isWorkingDay();
            LocalDate start = item.workDate();
            LocalDate end = item.endDate() != null && !item.endDate().isBefore(start) ? item.endDate() : start;
            int totalDays = (int) (ChronoUnit.DAYS.between(start, end) + 1);
            boolean countsInNominal = item.countsInNominalWorkdays() != null ? item.countsInNominalWorkdays() : working;
            BigDecimal excuseRate = item.excusePayRate() != null
                    ? item.excusePayRate().setScale(2, RoundingMode.HALF_UP)
                    : FULL_RATE;
            boolean exemptLeave = item.exemptAnnualLeave() != null ? item.exemptAnnualLeave() : !working;
            String otType = item.otDayType() != null && VALID_OT_DAY_TYPES.contains(item.otDayType().trim().toUpperCase())
                    ? item.otDayType().trim().toUpperCase()
                    : (working ? "WORKDAY" : "REST_DAY");
            String cleanReason = item.reason() != null && !item.reason().isBlank()
                    ? item.reason().trim()
                    : "Lịch điều chỉnh theo thông báo #" + policyId;
            toSave.add(CalendarException.builder()
                    .title(cleanReason)
                    .dayType(working ? CalendarExceptionDayType.COMPENSATORY_WORKDAY : CalendarExceptionDayType.COMPENSATORY_OFF)
                    .startDate(start)
                    .endDate(end)
                    .totalDays(totalDays)
                    .payMultiplier(working ? FULL_RATE : BigDecimal.ZERO)
                    .branchId(item.branchId())
                    .departmentId(item.departmentId())
                    .shiftId(item.shiftId())
                    .isWorkingDay(working)
                    .overrideStartTime(working ? item.overrideStartTime() : null)
                    .overrideEndTime(working ? item.overrideEndTime() : null)
                    .countsInNominalWorkdays(countsInNominal)
                    .excusePayRate(excuseRate)
                    .exemptAnnualLeave(exemptLeave)
                    .otDayType(otType)
                    .waiveLate(Boolean.TRUE.equals(item.waiveLate()))
                    .waiveEarlyLeave(Boolean.TRUE.equals(item.waiveEarlyLeave()))
                    .allowRemoteWithoutGps(Boolean.TRUE.equals(item.allowRemoteWithoutGps()))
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

    private Long validateAndResolveScope(Long branchId, Long departmentId, Long shiftId) {
        Long resolvedBranchId = branchId;
        if (branchId != null && branchRepository != null && !branchRepository.existsById(branchId)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy chi nhánh với ID: " + branchId);
        }
        if (departmentId != null && departmentRepository != null) {
            Department dept = departmentRepository.findById(departmentId)
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy phòng ban với ID: " + departmentId));
            Long deptBranchId = dept.getBranch() != null ? dept.getBranch().getId() : null;
            if (resolvedBranchId != null && deptBranchId != null && !resolvedBranchId.equals(deptBranchId)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban không thuộc chi nhánh đã chọn");
            }
            if (resolvedBranchId == null) {
                resolvedBranchId = deptBranchId;
            }
        }
        if (shiftId != null && shiftRepository != null && !shiftRepository.existsById(shiftId)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy ca làm việc với ID: " + shiftId);
        }
        return resolvedBranchId;
    }

    private void assertScopeAuthorized(Long branchId, Long departmentId) {
        if (dataScopeService == null) return;
        ResourceContext resource = ResourceContext.builder()
                .resourceKind("CALENDAR_EXCEPTION")
                .branchId(branchId)
                .departmentId(departmentId)
                .build();
        if (!dataScopeService.authorize("schedule:assign", resource)) {
            throw new AccessDeniedException("Bạn không có quyền thao tác ngoại lệ lịch ngoài phạm vi chi nhánh/phòng ban được cấp");
        }
    }

    private boolean isVisibleToCurrentUser(CalendarException entity) {
        if (dataScopeService == null) return true;
        // Quy tắc toàn công ty luôn hiển thị cho mọi HR/nhân sự có quyền đọc lịch
        if (entity.getBranchId() == null && entity.getDepartmentId() == null) {
            return true;
        }
        ResourceContext resource = ResourceContext.builder()
                .resourceKind("CALENDAR_EXCEPTION")
                .branchId(entity.getBranchId())
                .departmentId(entity.getDepartmentId())
                .build();
        return dataScopeService.authorize("schedule:read", resource)
                || dataScopeService.authorize("schedule:assign", resource);
    }

    private void assertRangeNotLocked(LocalDate startDate, LocalDate endDate) {
        if (jdbcTemplate == null || startDate == null) return;
        LocalDate end = endDate != null ? endDate : startDate;
        LocalDate cursor = startDate.withDayOfMonth(1);
        LocalDate endMonth = end.withDayOfMonth(1);
        while (!cursor.isAfter(endMonth)) {
            Integer locked = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM timesheet_periods WHERE `year` = ? AND `month` = ? AND status = 'LOCKED'",
                    Integer.class, cursor.getYear(), cursor.getMonthValue());
            if (locked != null && locked > 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Không thể tạo/sửa/xóa ngoại lệ lịch thuộc kỳ công đã khóa ("
                                + cursor.getMonthValue() + "/" + cursor.getYear() + ")");
            }
            cursor = cursor.plusMonths(1);
        }
    }

    private WorkingDayOverrideResponse toResponse(CalendarException entity) {
        boolean working = entity.getIsWorkingDay() != null ? entity.getIsWorkingDay() : entity.isCompensatoryWorkday();
        return new WorkingDayOverrideResponse(
                entity.getId(),
                entity.getStartDate(),
                working,
                entity.getTitle(),
                entity.getSourcePolicyId(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getEndDate(),
                entity.getBranchId(),
                entity.getDepartmentId(),
                entity.getShiftId(),
                entity.getOverrideStartTime(),
                entity.getOverrideEndTime(),
                entity.getCountsInNominalWorkdays(),
                entity.getExcusePayRate(),
                entity.getExemptAnnualLeave(),
                entity.getOtDayType(),
                entity.getWaiveLate(),
                entity.getWaiveEarlyLeave(),
                entity.getAllowRemoteWithoutGps()
        );
    }
}
