package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OvertimePolicyService {
    private final JdbcTemplate jdbc;
    private final CalendarExceptionRepository calendarExceptionRepository;
    private final WorkingDayService workingDayService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    public record Rate(long id, String dayType, String timeBand, BigDecimal multiplier) { }

    public record Policy(long id, String dayType, String timeBand, BigDecimal multiplier, LocalDate effectiveFrom,
                         LocalDate effectiveTo, String sourceNote, Long createdBy, Long sourcePolicyId) { }

    public record RateSyncItem(String dayType, String timeBand, BigDecimal multiplier, LocalDate effectiveFrom,
                               LocalDate effectiveTo, String sourceNote) { }

    public List<Policy> list() {
        return jdbc.query("""
                SELECT id, day_type, time_band, multiplier, effective_from, effective_to, source_note, created_by, source_policy_id
                FROM overtime_rate_policies ORDER BY effective_from DESC, day_type ASC, time_band ASC
                """, (rs, row) -> new Policy(rs.getLong("id"), rs.getString("day_type"), rs.getString("time_band"),
                rs.getBigDecimal("multiplier"), rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getString("source_note"), rs.getLong("created_by"),
                rs.getObject("source_policy_id") == null ? null : rs.getLong("source_policy_id")));
    }

    public List<Policy> findBySourcePolicyId(Long sourcePolicyId) {
        if (sourcePolicyId == null) return List.of();
        LocalDate today = LocalDate.now();
        List<Policy> all = jdbc.query("""
                SELECT id, day_type, time_band, multiplier, effective_from, effective_to, source_note, created_by, source_policy_id
                FROM overtime_rate_policies
                WHERE source_policy_id = ?
                ORDER BY effective_from DESC, day_type ASC, time_band ASC
                """, (rs, row) -> new Policy(rs.getLong("id"), rs.getString("day_type"), rs.getString("time_band"),
                rs.getBigDecimal("multiplier"), rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getString("source_note"), rs.getLong("created_by"),
                rs.getObject("source_policy_id") == null ? null : rs.getLong("source_policy_id")), sourcePolicyId);
        if (all == null) return List.of();
        java.util.Map<String, Policy> latestByBand = new java.util.LinkedHashMap<>();
        for (Policy p : all) {
            if (p.effectiveTo() != null && p.effectiveTo().isBefore(today)) continue;
            latestByBand.putIfAbsent(p.dayType() + "|" + p.timeBand(), p);
        }
        return new java.util.ArrayList<>(latestByBand.values());
    }

    public String dayType(LocalDate date) {
        if (calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .stream().anyMatch(h -> applies(h, date))) return "HOLIDAY";
        return workingDayService.isWorkingDay(date) ? "WORKDAY" : "REST_DAY";
    }

    public String dayType(User user, LocalDate date) {
        if (effectiveDayRuleService != null) {
            return effectiveDayRuleService.resolve(user, date, null).otDayType();
        }
        return dayType(date);
    }

    public String dayType(Long branchId, Long departmentId, LocalDate date) {
        if (effectiveDayRuleService != null) {
            return effectiveDayRuleService.resolve(branchId, departmentId, date, null).otDayType();
        }
        return dayType(date);
    }

    private boolean applies(CalendarException holiday, LocalDate date) {
        return holiday != null && holiday.isPublicHoliday() && holiday.matchesDate(date);
    }

    public Rate resolve(LocalDate date) {
        return resolve(date, "DAY");
    }

    public Rate resolve(LocalDate date, String timeBand) {
        return resolveByDayType(date, dayType(date), timeBand);
    }

    public Rate resolve(User user, LocalDate date, String timeBand) {
        return resolveByDayType(date, dayType(user, date), timeBand);
    }

    public Rate resolve(Long branchId, Long departmentId, LocalDate date, String timeBand) {
        return resolveByDayType(date, dayType(branchId, departmentId, date), timeBand);
    }

    private Rate resolveByDayType(LocalDate date, String type, String timeBand) {
        if (timeBand == null || !List.of("DAY", "NIGHT").contains(timeBand)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khung giờ tăng ca không hợp lệ");
        }
        List<Rate> rates = jdbc.query("""
                SELECT id, day_type, time_band, multiplier FROM overtime_rate_policies
                WHERE day_type = ? AND time_band = ? AND effective_from <= ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                """, (rs, row) -> new Rate(rs.getLong("id"), rs.getString("day_type"),
                rs.getString("time_band"), rs.getBigDecimal("multiplier")), type, timeBand, date, date);
        if (rates.size() != 1) throw new AppException(ErrorCode.VALIDATION_FAILED,
                "Thiếu hoặc trùng chính sách tăng ca có hiệu lực ngày " + date
                        + " (" + type + ", " + timeBand + ")");
        return rates.get(0);
    }

    public void requireRates(LocalDateTime startAt, LocalDateTime endAt) {
        for (LocalDateTime cursor = startAt; cursor.isBefore(endAt); ) {
            String band = timeBandAt(cursor.toLocalTime());
            resolve(cursor.toLocalDate(), band);
            LocalDateTime midnight = cursor.toLocalDate().plusDays(1).atStartOfDay();
            LocalDateTime bandBoundary = "DAY".equals(band)
                    ? cursor.toLocalDate().atTime(22, 0)
                    : cursor.toLocalTime().isBefore(LocalTime.of(6, 0))
                        ? cursor.toLocalDate().atTime(6, 0) : midnight;
            LocalDateTime next = midnight.isBefore(bandBoundary) ? midnight : bandBoundary;
            cursor = next.isBefore(endAt) ? next : endAt;
        }
    }

    public String timeBandAt(LocalTime time) {
        return time.isBefore(LocalTime.of(6, 0)) || !time.isBefore(LocalTime.of(22, 0))
                ? "NIGHT" : "DAY";
    }

    @Transactional
    public void create(String dayType, BigDecimal multiplier, LocalDate from, LocalDate to,
                       String sourceNote, Long actorId) {
        create(dayType, "DAY", multiplier, from, to, sourceNote, actorId);
    }

    @Transactional
    public void create(String dayType, String timeBand, BigDecimal multiplier, LocalDate from, LocalDate to,
                       String sourceNote, Long actorId) {
        BigDecimal floor = floorForDayType(dayType);
        if (timeBand == null || !List.of("DAY", "NIGHT").contains(timeBand)
                || multiplier == null || multiplier.compareTo(floor) < 0 || multiplier.scale() > 2
                || from == null || to != null && to.isBefore(from)
                || sourceNote == null || sourceNote.isBlank() || sourceNote.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chính sách tăng ca thiếu căn cứ, ngày hiệu lực hoặc thấp hơn mức tối thiểu");
        }
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
        Integer overlap = jdbc.queryForObject("""
                SELECT COUNT(*) FROM overtime_rate_policies WHERE day_type = ? AND time_band = ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                  AND (? IS NULL OR effective_from <= ?)
                """, Integer.class, dayType, timeBand, from, to, to);
        if (overlap != null && overlap > 0) throw new AppException(ErrorCode.VALIDATION_FAILED,
                "Khoảng hiệu lực chính sách tăng ca bị trùng");
        jdbc.update("""
                INSERT INTO overtime_rate_policies
                  (day_type, time_band, multiplier, effective_from, effective_to, source_note, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, dayType, timeBand, multiplier, from, to, sourceNote.trim(), actorId);
    }

    private BigDecimal floorForDayType(String dayType) {
        return switch (dayType == null ? "" : dayType) {
            case "WORKDAY" -> new BigDecimal("1.50");
            case "REST_DAY" -> new BigDecimal("2.00");
            case "HOLIDAY" -> new BigDecimal("3.00");
            default -> throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại ngày tăng ca không hợp lệ");
        };
    }

    /** Bản ghi chính sách tăng ca đang lưu, dùng khi đồng bộ từ quy chế hoặc cấu hình. */
    public record ExistingRate(long id, BigDecimal multiplier, LocalDate effectiveFrom, LocalDate effectiveTo,
                               Long sourcePolicyId) { }

    /**
     * Đồng bộ danh sách hệ số tăng ca tường minh từ Quy chế đã ban hành/cập nhật.
     * Không tự bịa hoặc tính ngầm bất kỳ hệ số nào; bảo toàn lịch sử kỳ trước.
     */
    @Transactional
    public int syncPolicyRates(Long sourcePolicyId, List<RateSyncItem> items, Long actorId) {
        Long actor = resolveActorId(actorId);
        if (actor == null) return 0;
        if (items == null) items = List.of();
        for (RateSyncItem item : items) {
            validateSyncItem(item);
        }
        lockPolicies();
        int changed = 0;
        java.util.Set<String> keptBands = new java.util.HashSet<>();
        for (RateSyncItem item : items) {
            String key = item.dayType() + "|" + item.timeBand();
            keptBands.add(key);
            changed += syncSingleBand(
                    item.dayType(),
                    item.timeBand(),
                    item.multiplier().setScale(2, RoundingMode.HALF_UP),
                    item.effectiveFrom(),
                    item.effectiveTo(),
                    item.sourceNote(),
                    actor,
                    sourcePolicyId);
        }
        if (sourcePolicyId != null) {
            changed += closeRemovedBandsForPolicy(sourcePolicyId, keptBands);
        }
        return changed;
    }

    @Transactional
    public int syncSingleFromMetadata(String dayType, String timeBand, BigDecimal multiplier,
                                        String sourceNote, Long actorId) {
        Long actor = resolveActorId(actorId);
        if (actor == null || multiplier == null) return 0;
        RateSyncItem item = new RateSyncItem(
                dayType, timeBand, multiplier.setScale(2, RoundingMode.HALF_UP),
                LocalDate.now(), null, sourceNote);
        validateSyncItem(item);
        lockPolicies();
        return syncSingleBand(
                item.dayType(), item.timeBand(), item.multiplier(),
                item.effectiveFrom(), item.effectiveTo(), item.sourceNote(), actor, null);
    }

    @Transactional
    public int deactivateBySourcePolicy(Long sourcePolicyId) {
        if (sourcePolicyId == null) return 0;
        lockPolicies();
        LocalDate today = LocalDate.now();
        List<ExistingRate> linked = jdbc.query("""
                SELECT id, multiplier, effective_from, effective_to, source_policy_id
                FROM overtime_rate_policies WHERE source_policy_id = ?
                """, (rs, row) -> new ExistingRate(
                rs.getLong("id"),
                rs.getBigDecimal("multiplier"),
                rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getObject("source_policy_id") == null ? null : rs.getLong("source_policy_id")), sourcePolicyId);
        if (linked == null || linked.isEmpty()) return 0;
        int changed = 0;
        for (ExistingRate r : linked) {
            if (r.effectiveTo() != null && r.effectiveTo().isBefore(today)) continue;
            if (!r.effectiveFrom().isBefore(today) && !isReferencedInSnapshots(r.id())) {
                jdbc.update("DELETE FROM overtime_rate_policies WHERE id = ?", r.id());
                changed++;
            } else if (r.effectiveFrom().isBefore(today)) {
                jdbc.update("UPDATE overtime_rate_policies SET effective_to = ? WHERE id = ?",
                        today.minusDays(1), r.id());
                changed++;
            }
        }
        return changed;
    }

    private void validateSyncItem(RateSyncItem item) {
        if (item == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mục chính sách tăng ca không hợp lệ");
        }
        BigDecimal floor = floorForDayType(item.dayType());
        if (item.timeBand() == null || !List.of("DAY", "NIGHT").contains(item.timeBand())
                || item.multiplier() == null
                || item.multiplier().setScale(2, RoundingMode.HALF_UP).compareTo(floor) < 0
                || item.multiplier().scale() > 2
                || (item.effectiveFrom() != null && item.effectiveTo() != null
                    && item.effectiveTo().isBefore(item.effectiveFrom()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Hệ số tăng ca (" + item.dayType() + ", " + item.timeBand()
                            + ") thiếu ngày hiệu lực hoặc thấp hơn mức tối thiểu (" + floor + ")");
        }
    }

    private void lockPolicies() {
        jdbc.query("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE",
                (rs, row) -> rs.getLong("id"));
    }

    private Long resolveActorId(Long actorId) {
        if (actorId != null) return actorId;
        List<Long> ids = jdbc.query("SELECT id FROM users ORDER BY id ASC LIMIT 1",
                (rs, row) -> rs.getLong("id"));
        return ids == null || ids.isEmpty() ? null : ids.get(0);
    }

    private boolean isReferencedInSnapshots(long policyId) {
        Integer segCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM timesheet_overtime_segments WHERE policy_id = ?", Integer.class, policyId);
        if (segCount != null && segCount > 0) return true;
        Integer payCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payroll_overtime_segments WHERE policy_id = ?", Integer.class, policyId);
        return payCount != null && payCount > 0;
    }

    private int closeRemovedBandsForPolicy(Long sourcePolicyId, java.util.Set<String> keptBands) {
        LocalDate today = LocalDate.now();
        List<java.util.Map<String, Object>> existing = jdbc.queryForList("""
                SELECT id, day_type, time_band, effective_from, effective_to
                FROM overtime_rate_policies WHERE source_policy_id = ?
                """, sourcePolicyId);
        if (existing == null || existing.isEmpty()) return 0;
        int changed = 0;
        for (var row : existing) {
            String key = row.get("day_type") + "|" + row.get("time_band");
            if (keptBands.contains(key)) continue;
            long id = ((Number) row.get("id")).longValue();
            LocalDate from = ((java.sql.Date) row.get("effective_from")).toLocalDate();
            java.sql.Date toSql = (java.sql.Date) row.get("effective_to");
            LocalDate to = toSql == null ? null : toSql.toLocalDate();
            if (to != null && to.isBefore(today)) continue;
            if (!from.isBefore(today) && !isReferencedInSnapshots(id)) {
                jdbc.update("DELETE FROM overtime_rate_policies WHERE id = ?", id);
                changed++;
            } else if (from.isBefore(today)) {
                jdbc.update("UPDATE overtime_rate_policies SET effective_to = ? WHERE id = ?",
                        today.minusDays(1), id);
                changed++;
            }
        }
        return changed;
    }

    private int syncSingleBand(String dayType, String timeBand, BigDecimal multiplier, LocalDate desiredFrom,
                               LocalDate desiredTo, String sourceNote, Long actorId, Long sourcePolicyId) {
        String note = sourceNote == null || sourceNote.isBlank() ? "Đồng bộ từ quy chế" : sourceNote.trim();
        if (note.length() > 500) note = note.substring(0, 500);

        List<ExistingRate> rows = jdbc.query("""
                SELECT id, multiplier, effective_from, effective_to, source_policy_id FROM overtime_rate_policies
                WHERE day_type = ? AND time_band = ? ORDER BY effective_from ASC
                """, (rs, row) -> new ExistingRate(rs.getLong("id"), rs.getBigDecimal("multiplier"),
                rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getObject("source_policy_id") == null ? null : rs.getLong("source_policy_id")),
                dayType, timeBand);
        if (rows == null) rows = List.of();
        LocalDate today = LocalDate.now();
        LocalDate start = desiredFrom != null ? desiredFrom : today;
        for (ExistingRate r : rows) {
            if (r.effectiveTo() != null && r.effectiveTo().isBefore(today) && !r.effectiveTo().isBefore(start)) {
                start = r.effectiveTo().plusDays(1);
            }
        }
        LocalDate end = desiredTo;
        if (end != null && end.isBefore(start)) return 0;

        LocalDate candidateStart = start;
        LocalDate candidateEnd = end;
        List<ExistingRate> overlapping = rows.stream()
                .filter(r -> (r.effectiveTo() == null || !r.effectiveTo().isBefore(candidateStart))
                        && (candidateEnd == null || !r.effectiveFrom().isAfter(candidateEnd)))
                .toList();
        if (overlapping.size() == 1) {
            ExistingRate only = overlapping.get(0);
            boolean sameMultiplier = only.multiplier() != null && only.multiplier().compareTo(multiplier) == 0;
            if (sameMultiplier && java.util.Objects.equals(only.effectiveTo(), end)
                    && (only.effectiveFrom().equals(start) || (start.isBefore(today) && !only.effectiveFrom().isAfter(today)))) {
                if (!java.util.Objects.equals(only.sourcePolicyId(), sourcePolicyId) && sourcePolicyId != null) {
                    jdbc.update("UPDATE overtime_rate_policies SET source_policy_id = ?, source_note = ? WHERE id = ?",
                            sourcePolicyId, note, only.id());
                    return 1;
                }
                return 0;
            }
        }
        boolean hasExistingBeforeToday = overlapping.stream().anyMatch(r -> r.effectiveFrom().isBefore(today));
        if (start.isBefore(today) && hasExistingBeforeToday) {
            start = today;
            if (end != null && end.isBefore(start)) return 0;
            final LocalDate adjStart = start;
            overlapping = rows.stream()
                    .filter(r -> (r.effectiveTo() == null || !r.effectiveTo().isBefore(adjStart))
                            && (candidateEnd == null || !r.effectiveFrom().isAfter(candidateEnd)))
                    .toList();
        }

        for (ExistingRate r : overlapping) {
            if (r.effectiveFrom().isAfter(start) && (end == null || r.effectiveFrom().minusDays(1).isBefore(end))) {
                end = r.effectiveFrom().minusDays(1);
            }
        }
        int changed = 0;
        boolean updatedInPlace = false;
        for (ExistingRate r : overlapping) {
            if (r.effectiveFrom().isBefore(start)) {
                jdbc.update("UPDATE overtime_rate_policies SET effective_to = ? WHERE id = ?",
                        start.minusDays(1), r.id());
                changed++;
            } else if (r.effectiveFrom().equals(start)) {
                jdbc.update("""
                        UPDATE overtime_rate_policies
                        SET multiplier = ?, effective_to = ?, source_note = ?, source_policy_id = COALESCE(?, source_policy_id)
                        WHERE id = ?
                        """, multiplier, end, note, sourcePolicyId, r.id());
                updatedInPlace = true;
                changed++;
            }
        }
        if (!updatedInPlace && (end == null || !end.isBefore(start))) {
            jdbc.update("""
                    INSERT INTO overtime_rate_policies
                      (day_type, time_band, multiplier, effective_from, effective_to, source_note, created_by, source_policy_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, dayType, timeBand, multiplier, start, end, note, actorId, sourcePolicyId);
            changed++;
        }
        return changed;
    }
}
