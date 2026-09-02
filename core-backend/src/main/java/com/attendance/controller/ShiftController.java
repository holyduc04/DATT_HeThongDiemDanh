package com.attendance.controller;

import com.attendance.model.Shift;
import com.attendance.model.User;
import com.attendance.repository.ShiftRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/shifts")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class ShiftController {

    @Autowired
    private ShiftRepository shiftRepository;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private AuthenticatedUserService authenticatedUserService;

    // 1. Lấy danh sách toàn bộ các Ca làm việc
    @GetMapping("/all")
    public ResponseEntity<List<Shift>> getAllShifts() {
        try {
            return ResponseEntity.ok(shiftRepository.findAll());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    // 2. Thêm mới một Ca làm việc
    @PostMapping("/add")
    public ResponseEntity<?> createShift(@RequestBody Shift shift) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            Shift savedShift = shiftRepository.save(shift);
            auditLogService.record(
                    "CREATE_SHIFT",
                    "Shift",
                    savedShift.getId(),
                    operator,
                    null,
                    describeShift(savedShift));
            return ResponseEntity.ok(savedShift);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi tạo Ca làm việc: " + e.getMessage());
        }
    }

    // 3. Sửa thông tin Ca làm việc
    @PutMapping("/update/{id}")
    public ResponseEntity<?> updateShift(@PathVariable("id") Long id, @RequestBody Shift shiftDetails) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            Optional<Shift> shiftOpt = shiftRepository.findById(id);
            if (shiftOpt.isPresent()) {
                Shift existingShift = shiftOpt.get();
                String oldValues = describeShift(existingShift);
                existingShift.setShiftName(shiftDetails.getShiftName());
                existingShift.setStartTime(shiftDetails.getStartTime());
                existingShift.setEndTime(shiftDetails.getEndTime());

                Shift updatedShift = shiftRepository.save(existingShift);
                auditLogService.record(
                        "UPDATE_SHIFT",
                        "Shift",
                        updatedShift.getId(),
                        operator,
                        oldValues,
                        describeShift(updatedShift));
                return ResponseEntity.ok(updatedShift);
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi sửa ca: " + e.getMessage());
        }
    }

    // 4. Xóa Ca làm việc
    @DeleteMapping("/delete/{id}")
    public ResponseEntity<?> deleteShift(@PathVariable("id") Long id) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            Optional<Shift> shiftOpt = shiftRepository.findById(id);
            if (shiftOpt.isEmpty()) {
                return ResponseEntity.notFound().build();
            }
            String oldValues = describeShift(shiftOpt.get());
            shiftRepository.deleteById(id);
            auditLogService.record(
                    "DELETE_SHIFT",
                    "Shift",
                    id,
                    operator,
                    oldValues,
                    "Deleted");
            return ResponseEntity.ok().body("Xóa ca làm việc thành công!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Không thể xóa ca này! Đang có nhân viên được gán vào ca này.");
        }
    }

    private String describeShift(Shift shift) {
        if (shift == null) {
            return null;
        }

        return String.format(
                "Name: %s, StartTime: %s, EndTime: %s",
                shift.getShiftName(),
                shift.getStartTime(),
                shift.getEndTime());
    }
}
