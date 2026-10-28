package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.leave.model.PublicHoliday;
import com.attendance.module.leave.repository.PublicHolidayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OvertimePolicyService {
    private final JdbcTemplate jdbc;
    private final PublicHolidayRepository holidayRepository;
    private final WorkingDayService workingDayService;

    public record Rate(long id, String dayType, String timeBand, BigDecimal multiplier) { }

    public record Policy(long id, String dayType, String timeBand, BigDecimal multiplier, LocalDate effectiveFrom,
                         LocalDate effectiveTo, String sourceNote, Long createdBy) { }

    public List<Policy> list() {
        return jdbc.query("""
                SELECT id, day_type, time_band, multiplier, effective_from, effective_to, source_note, created_by
                FROM overtime_rate_policies ORDER BY effective_from DESC, day_type ASC, time_band ASC
                """, (rs, row) -> new Policy(rs.getLong("id"), rs.getString("day_type"), rs.getString("time_band"),
                rs.getBigDecimal("multiplier"), rs.getDate("effective_from").toLocalDate(),
                rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                rs.getString("source_note"), rs.getLong("created_by")));
    }

    public String dayType(LocalDate date) {
        if (holidayRepository.findAll().stream().anyMatch(h -> applies(h, date))) return "HOLIDAY";
        return workingDayService.isWorkingDay(date) ? "WORKDAY" : "REST_DAY";
    }

    private boolean applies(PublicHoliday holiday, LocalDate date) {
        if (holiday.getStatus() != AccountStatus.ACTIVE || holiday.getStartDate() == null
                || holiday.getEndDate() == null) return false;
        if (!Boolean.TRUE.equals(holiday.getIsRecurringYearly())) {
            return !date.isBefore(holiday.getStartDate()) && !date.isAfter(holiday.getEndDate());
        }
        MonthDay value = MonthDay.from(date);
        MonthDay start = MonthDay.from(holiday.getStartDate());
        MonthDay end = MonthDay.from(holiday.getEndDate());
        return start.compareTo(end) <= 0
                ? value.compareTo(start) >= 0 && value.compareTo(end) <= 0
                : value.compareTo(start) >= 0 || value.compareTo(end) <= 0;
    }

    public Rate resolve(LocalDate date) {
        return resolve(date, "DAY");
    }

    public Rate resolve(LocalDate date, String timeBand) {
        if (timeBand == null || !List.of("DAY", "NIGHT").contains(timeBand)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khung giờ tăng ca không hợp lệ");
        }
        String type = dayType(date);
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
        BigDecimal floor = switch (dayType == null ? "" : dayType) {
            case "WORKDAY" -> new BigDecimal("1.50");
            case "REST_DAY" -> new BigDecimal("2.00");
            // Monthly payroll currently does not separately credit holiday salary.
            case "HOLIDAY" -> new BigDecimal("4.00");
            default -> throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại ngày tăng ca không hợp lệ");
        };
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
}
