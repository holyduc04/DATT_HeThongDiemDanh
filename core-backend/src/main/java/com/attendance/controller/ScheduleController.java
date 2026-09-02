package com.attendance.controller;

import com.attendance.dto.ScheduleRequestDTO;
import com.attendance.dto.ScheduleResponseDTO;
import com.attendance.model.Shift;
import com.attendance.model.User;
import com.attendance.model.UserShiftSchedule;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

    @Autowired
    private UserShiftScheduleRepository scheduleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ShiftRepository shiftRepository;

    @GetMapping
    public ResponseEntity<?> getSchedules(@RequestParam Date startDate, @RequestParam Date endDate) {
        List<UserShiftSchedule> schedules = scheduleRepository.findByScheduleDateBetween(startDate, endDate);
        
        List<ScheduleResponseDTO> response = schedules.stream().map(s -> new ScheduleResponseDTO(
                s.getId(),
                s.getUser().getId(),
                s.getUser().getEmployeeCode(),
                s.getUser().getFullName(),
                s.getShift().getId(),
                s.getShift().getShiftName(),
                s.getScheduleDate(),
                s.getNote()
        )).collect(Collectors.toList());
        
        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<?> createOrUpdateSchedule(@RequestBody ScheduleRequestDTO dto) {
        User user = userRepository.findById(dto.getUserId())
                .orElseThrow(() -> new RuntimeException("User not found"));
        Shift shift = shiftRepository.findById(dto.getShiftId())
                .orElseThrow(() -> new RuntimeException("Shift not found"));

        Optional<UserShiftSchedule> existing = scheduleRepository.findByUserIdAndScheduleDate(user.getId(), dto.getScheduleDate());
        
        UserShiftSchedule schedule = existing.orElse(new UserShiftSchedule());
        schedule.setUser(user);
        schedule.setShift(shift);
        schedule.setScheduleDate(dto.getScheduleDate());
        schedule.setNote(dto.getNote());
        
        scheduleRepository.save(schedule);
        
        return ResponseEntity.ok("Lưu lịch xếp ca thành công");
    }

    @DeleteMapping
    public ResponseEntity<?> deleteSchedule(@RequestParam Long userId, @RequestParam Date scheduleDate) {
        Optional<UserShiftSchedule> existing = scheduleRepository.findByUserIdAndScheduleDate(userId, scheduleDate);
        if (existing.isPresent()) {
            scheduleRepository.delete(existing.get());
            return ResponseEntity.ok("Xóa lịch xếp ca thành công (Nhân viên sẽ quay về ca mặc định)");
        }
        return ResponseEntity.badRequest().body("Không tìm thấy lịch xếp ca đặc biệt trong ngày này.");
    }
}
