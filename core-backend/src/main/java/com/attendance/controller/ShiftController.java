package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.Shift;
import com.attendance.model.User;
import com.attendance.repository.ShiftRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import lombok.RequiredArgsConstructor;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/shifts")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class ShiftController {

    private final ShiftRepository shiftRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final com.attendance.service.ShiftQuotaService shiftQuotaService;

    // 1. Lấy danh sách toàn bộ các Ca làm việc
    @GetMapping("/all")
    public ResponseEntity<ApiResponse<List<Shift>>> getAllShifts() {
        return ResponseEntity.ok(ApiResponse.success(
                shiftRepository.findByTenantId(authenticatedUserService.getCurrentUser().getTenantId())));
    }

    // 2. Thêm mới một Ca làm việc
    @PostMapping("/add")
    public ResponseEntity<ApiResponse<Shift>> createShift(@RequestBody Shift shift) {
        if (shift.getShiftName() == null || shift.getShiftName().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tên ca làm việc không được để trống!");
        }

        User operator = authenticatedUserService.getCurrentUser();
        shift.setTenantId(operator.getTenantId());
        Shift savedShift = shiftRepository.save(shift);
        auditLogService.record(
                "CREATE_SHIFT",
                "Shift",
                savedShift.getId(),
                operator,
                null,
                describeShift(savedShift));
        return ResponseEntity.ok(ApiResponse.success("Thêm mới ca làm việc thành công!", savedShift));
    }

    // 3. Sửa thông tin Ca làm việc
    @PutMapping("/update/{id}")
    public ResponseEntity<ApiResponse<Shift>> updateShift(@PathVariable("id") Long id, @RequestBody Shift shiftDetails) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<Shift> shiftOpt = shiftRepository.findByTenantIdAndId(operator.getTenantId(), id);
        if (shiftOpt.isEmpty()) {
            throw new AppException(ErrorCode.SHIFT_NOT_FOUND);
        }

        Shift existingShift = shiftOpt.get();
        String oldValues = describeShift(existingShift);
        existingShift.setShiftName(shiftDetails.getShiftName());
        existingShift.setStartTime(shiftDetails.getStartTime());
        existingShift.setEndTime(shiftDetails.getEndTime());
        if (shiftDetails.getMaxSlots() != null) {
            existingShift.setMaxSlots(shiftDetails.getMaxSlots());
            shiftQuotaService.invalidateQuota(operator.getTenantId(), id, null);
        }

        Shift updatedShift = shiftRepository.save(existingShift);
        auditLogService.record(
                "UPDATE_SHIFT",
                "Shift",
                updatedShift.getId(),
                operator,
                oldValues,
                describeShift(updatedShift));
        return ResponseEntity.ok(ApiResponse.success("Cập nhật ca làm việc thành công!", updatedShift));
    }

    // 4. Xóa Ca làm việc
    @DeleteMapping("/delete/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteShift(@PathVariable("id") Long id) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<Shift> shiftOpt = shiftRepository.findByTenantIdAndId(operator.getTenantId(), id);
        if (shiftOpt.isEmpty()) {
            throw new AppException(ErrorCode.SHIFT_NOT_FOUND);
        }

        String oldValues = describeShift(shiftOpt.get());
        try {
            shiftRepository.deleteById(id);
            shiftQuotaService.invalidateQuota(operator.getTenantId(), id, null);
            auditLogService.record(
                    "DELETE_SHIFT",
                    "Shift",
                    id,
                    operator,
                    oldValues,
                    "Deleted");
            return ResponseEntity.ok(ApiResponse.successMessage("Xóa ca làm việc thành công!"));
        } catch (Exception e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không thể xóa ca này! Đang có nhân viên được gán vào ca này.");
        }
    }

    private String describeShift(Shift shift) {
        if (shift == null) {
            return null;
        }

        return String.format(
                "Name: %s, StartTime: %s, EndTime: %s, MaxSlots: %s",
                shift.getShiftName(),
                shift.getStartTime(),
                shift.getEndTime(),
                shift.getMaxSlots());
    }
}
