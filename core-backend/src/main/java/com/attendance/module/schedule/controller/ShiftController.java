package com.attendance.module.schedule.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.schedule.dto.ShiftDefinitionRequest;
import com.attendance.module.schedule.dto.ShiftCatalogItem;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import lombok.RequiredArgsConstructor;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/shifts")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class ShiftController {

    private final ShiftRepository shiftRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;

    // 1. Lấy danh sách toàn bộ các Ca làm việc
    @GetMapping("/all")
    @PreAuthorize("hasAnyAuthority('shift:read', 'shift:write')")
    public ResponseEntity<ApiResponse<List<ShiftCatalogItem>>> getAllShifts() {
        return ResponseEntity.ok(ApiResponse.success(
                shiftRepository.findAll().stream().map(ShiftCatalogItem::from).toList()));
    }

    // 2. Thêm mới một Ca làm việc
    @PostMapping("/add")
    public ResponseEntity<ApiResponse<Shift>> createShift(@Valid @RequestBody ShiftDefinitionRequest shift) {

        User operator = authenticatedUserService.getCurrentUser();
        // shift_code là mã kỹ thuật bắt buộc ở DB; form chỉ nhập tên và khung giờ.
        // Sinh tại server để mọi client đều tạo được ca mà không phải tự quản lý mã.
        Shift definition = Shift.builder()
                .shiftCode("SHIFT_" + UUID.randomUUID().toString().replace("-", ""))
                .shiftName(shift.shiftName().trim())
                .startTime(shift.startTime())
                .endTime(shift.endTime())
                .build();
        Shift savedShift = shiftRepository.save(definition);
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
    public ResponseEntity<ApiResponse<Shift>> updateShift(@PathVariable("id") Long id, @Valid @RequestBody ShiftDefinitionRequest shiftDetails) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<Shift> shiftOpt = shiftRepository.findById(id);
        if (shiftOpt.isEmpty()) {
            throw new AppException(ErrorCode.SHIFT_NOT_FOUND);
        }

        Shift existingShift = shiftOpt.get();
        String oldValues = describeShift(existingShift);
        existingShift.setShiftName(shiftDetails.shiftName().trim());
        existingShift.setStartTime(shiftDetails.startTime());
        existingShift.setEndTime(shiftDetails.endTime());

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
        Optional<Shift> shiftOpt = shiftRepository.findById(id);
        if (shiftOpt.isEmpty()) {
            throw new AppException(ErrorCode.SHIFT_NOT_FOUND);
        }

        String oldValues = describeShift(shiftOpt.get());
        try {
            shiftRepository.deleteById(id);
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
                "Name: %s, StartTime: %s, EndTime: %s",
                shift.getShiftName(),
                shift.getStartTime(),
                shift.getEndTime());
    }
}
