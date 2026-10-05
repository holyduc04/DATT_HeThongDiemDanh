package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.ScheduleRequestDTO;
import com.attendance.dto.ScheduleResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Shift;
import com.attendance.model.User;
import com.attendance.model.UserShiftSchedule;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
public class ScheduleController {

    private final UserShiftScheduleRepository scheduleRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @GetMapping
    public ApiResponse<List<ScheduleResponseDTO>> getSchedules(@RequestParam Date startDate, @RequestParam Date endDate) {
        List<UserShiftSchedule> schedules = scheduleRepository.findByTenantIdAndUserIdInAndScheduleDateBetween(
                dataScopeService.currentTenantId(), dataScopeService.visibleUserIds(), startDate, endDate);
        
        List<ScheduleResponseDTO> response = schedules.stream().map(s -> ScheduleResponseDTO.builder()
                .id(s.getId())
                .userId(s.getUser().getId())
                .employeeCode(s.getUser().getEmployeeCode())
                .fullName(s.getUser().getFullName())
                .shiftId(s.getShift().getId())
                .shiftName(s.getShift().getShiftName())
                .scheduleDate(s.getScheduleDate())
                .note(s.getNote())
                .build()
        ).collect(Collectors.toList());
        
        return ApiResponse.success(response);
    }

    @PostMapping
    public ApiResponse<ScheduleResponseDTO> createOrUpdateSchedule(@RequestBody ScheduleRequestDTO dto) {
        if (!dataScopeService.canAccessUser(dto.getUserId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền thao tác lịch của nhân viên này");
        }
        Long tenantId = dataScopeService.currentTenantId();
        User user = userRepository.findByTenantIdAndIdIn(tenantId, List.of(dto.getUserId())).stream().findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        Shift shift = shiftRepository.findByTenantIdAndId(tenantId, dto.getShiftId())
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));

        Optional<UserShiftSchedule> existing = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                tenantId, user.getId(), dto.getScheduleDate());
        
        UserShiftSchedule schedule = existing.orElseGet(() -> UserShiftSchedule.builder().build());
        schedule.setTenantId(tenantId);
        schedule.setUser(user);
        schedule.setShift(shift);
        schedule.setScheduleDate(dto.getScheduleDate());
        schedule.setNote(dto.getNote());
        
        UserShiftSchedule saved = scheduleRepository.save(schedule);

        ScheduleResponseDTO res = ScheduleResponseDTO.builder()
                .id(saved.getId())
                .userId(user.getId())
                .employeeCode(user.getEmployeeCode())
                .fullName(user.getFullName())
                .shiftId(shift.getId())
                .shiftName(shift.getShiftName())
                .scheduleDate(saved.getScheduleDate())
                .note(saved.getNote())
                .build();
        
        return ApiResponse.success("Lưu lịch xếp ca thành công", res);
    }

    @DeleteMapping
    public ApiResponse<Void> deleteSchedule(@RequestParam Long userId, @RequestParam Date scheduleDate) {
        if (!dataScopeService.canAccessUser(userId)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xóa lịch của nhân viên này");
        }
        Optional<UserShiftSchedule> existing = scheduleRepository.findByTenantIdAndUserIdAndScheduleDate(
                dataScopeService.currentTenantId(), userId, scheduleDate);
        if (existing.isPresent()) {
            scheduleRepository.delete(existing.get());
            return ApiResponse.success("Xóa lịch xếp ca thành công (Nhân viên sẽ quay về ca mặc định)", null);
        }
        throw new AppException(ErrorCode.SHIFT_NOT_FOUND, "Không tìm thấy lịch xếp ca đặc biệt trong ngày này.");
    }
}
