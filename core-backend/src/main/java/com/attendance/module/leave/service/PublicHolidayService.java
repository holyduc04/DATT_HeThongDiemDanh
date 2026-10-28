package com.attendance.module.leave.service;

import com.attendance.module.leave.dto.PublicHolidayDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.leave.model.PublicHoliday;
import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.repository.PublicHolidayRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PublicHolidayService {

    private final PublicHolidayRepository holidayRepository;

    public List<PublicHolidayDTO.Response> getAllHolidays() {
        return holidayRepository.findAllByOrderByStartDateAsc().stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<PublicHolidayDTO.Response> getActiveHolidays() {
        return holidayRepository.findByStatusOrderByStartDateAsc(AccountStatus.ACTIVE.value()).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public PublicHolidayDTO.Response getHolidayById(Long id) {
        PublicHoliday holiday = holidayRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngày lễ với ID: " + id));
        return fromEntity(holiday);
    }

    @Transactional
    public PublicHolidayDTO.Response createHoliday(PublicHolidayDTO.Request request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Ngày kết thúc không được trước ngày bắt đầu");
        }

        int calculatedDays = (int) ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) + 1;
        int totalDays = (request.getTotalDays() != null && request.getTotalDays() > 0) ? request.getTotalDays() : calculatedDays;

        PublicHoliday holiday = PublicHoliday.builder()
                .holidayName(request.getHolidayName().trim())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .totalDays(totalDays)
                .payMultiplier(request.getPayMultiplier())
                .isRecurringYearly(request.getIsRecurringYearly() != null ? request.getIsRecurringYearly() : false)
                .description(request.getDescription())
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()) : AccountStatus.ACTIVE)
                .build();

        PublicHoliday saved = holidayRepository.save(holiday);
        log.info("Them ngay nghi le moi: {} ({} -> {})", saved.getHolidayName(), saved.getStartDate(), saved.getEndDate());
        return fromEntity(saved);
    }

    @Transactional
    public PublicHolidayDTO.Response updateHoliday(Long id, PublicHolidayDTO.Request request) {
        PublicHoliday existing = holidayRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngày lễ với ID: " + id));

        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Ngày kết thúc không được trước ngày bắt đầu");
        }

        int calculatedDays = (int) ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) + 1;
        int totalDays = (request.getTotalDays() != null && request.getTotalDays() > 0) ? request.getTotalDays() : calculatedDays;

        existing.setHolidayName(request.getHolidayName().trim());
        existing.setStartDate(request.getStartDate());
        existing.setEndDate(request.getEndDate());
        existing.setTotalDays(totalDays);
        if (request.getPayMultiplier() != null) {
            existing.setPayMultiplier(request.getPayMultiplier());
        }
        if (request.getIsRecurringYearly() != null) {
            existing.setIsRecurringYearly(request.getIsRecurringYearly());
        }
        existing.setDescription(request.getDescription());
        if (request.getStatus() != null) {
            existing.setStatus(AccountStatus.fromValue(request.getStatus()));
        }

        PublicHoliday updated = holidayRepository.save(existing);
        log.info("Cap nhat ngay nghi le: ID {} - {}", updated.getId(), updated.getHolidayName());
        return fromEntity(updated);
    }

    @Transactional
    public void deleteHoliday(Long id) {
        PublicHoliday existing = holidayRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngày lễ với ID: " + id));
        holidayRepository.delete(existing);
        log.info("Xoa ngay nghi le: ID {} - {}", id, existing.getHolidayName());
    }

    public PublicHolidayDTO.Response fromEntity(PublicHoliday entity) {
        return PublicHolidayDTO.Response.builder()
                .id(entity.getId())
                .holidayName(entity.getHolidayName())
                .startDate(entity.getStartDate())
                .endDate(entity.getEndDate())
                .totalDays(entity.getTotalDays())
                .payMultiplier(entity.getPayMultiplier())
                .isRecurringYearly(entity.getIsRecurringYearly())
                .description(entity.getDescription())
                .status(entity.getStatus().value())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
