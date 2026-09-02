package com.attendance.controller;

import com.attendance.dto.ShiftChangeRequestDTO;
import com.attendance.model.Shift;
import com.attendance.model.ShiftChangeRequest;
import com.attendance.model.User;
import com.attendance.model.UserShiftSchedule;
import com.attendance.repository.ShiftChangeRequestRepository;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/shift-requests")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class ShiftChangeRequestController {

    @Autowired
    private ShiftChangeRequestRepository shiftChangeRequestRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ShiftRepository shiftRepository;

    @Autowired
    private UserShiftScheduleRepository scheduleRepository;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private AuthenticatedUserService authenticatedUserService;

    // 1. Nộp đơn xin đổi ca
    @PostMapping("/submit")
    public ResponseEntity<?> submitShiftRequest(@RequestBody Map<String, Object> payload) {
        try {
            if (!payload.containsKey("userId") || !payload.containsKey("targetDate") || !payload.containsKey("requestedShiftId")) {
                return ResponseEntity.badRequest().body("Thiếu thông tin bắt buộc: userId, targetDate, requestedShiftId");
            }

            Long userId = Long.valueOf(payload.get("userId").toString());
            Date targetDate = Date.valueOf(payload.get("targetDate").toString());
            Long requestedShiftId = Long.valueOf(payload.get("requestedShiftId").toString());
            String reason = payload.getOrDefault("reason", "").toString();

            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy nhân viên"));

            Shift requestedShift = shiftRepository.findById(requestedShiftId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy ca làm việc yêu cầu"));

            // Xác định ca hiện tại (xếp ca riêng hoặc ca mặc định của nhân viên)
            Shift currentShift = user.getShift();
            Optional<UserShiftSchedule> existingSchedule = scheduleRepository.findByUserIdAndScheduleDate(userId, targetDate);
            if (existingSchedule.isPresent()) {
                currentShift = existingSchedule.get().getShift();
            }

            ShiftChangeRequest request = new ShiftChangeRequest();
            request.setUser(user);
            request.setTargetDate(targetDate);
            request.setCurrentShift(currentShift);
            request.setRequestedShift(requestedShift);
            request.setReason(reason);
            request.setStatus("PENDING");

            ShiftChangeRequest saved = shiftChangeRequestRepository.save(request);
            return ResponseEntity.ok(ShiftChangeRequestDTO.fromEntity(saved));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi nộp đơn xin đổi ca: " + e.getMessage());
        }
    }

    // 2. Nhân viên lấy lịch sử đơn xin đổi ca của mình
    @GetMapping("/my-requests")
    public ResponseEntity<?> getMyShiftRequests(@RequestParam Long userId) {
        try {
            List<ShiftChangeRequest> list = shiftChangeRequestRepository.findByUserIdOrderByCreatedAtDesc(userId);
            List<ShiftChangeRequestDTO> dtos = list.stream()
                    .map(ShiftChangeRequestDTO::fromEntity)
                    .collect(Collectors.toList());
            return ResponseEntity.ok(dtos);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi tải danh sách đơn đổi ca: " + e.getMessage());
        }
    }

    // 3. Admin / Manager lấy danh sách các đơn chờ duyệt
    @GetMapping("/pending")
    public ResponseEntity<?> getPendingShiftRequests() {
        try {
            List<ShiftChangeRequest> list = shiftChangeRequestRepository.findByStatusOrderByCreatedAtDesc("PENDING");
            List<ShiftChangeRequestDTO> dtos = list.stream()
                    .map(ShiftChangeRequestDTO::fromEntity)
                    .collect(Collectors.toList());
            return ResponseEntity.ok(dtos);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi tải danh sách đơn chờ duyệt: " + e.getMessage());
        }
    }

    // 4. Admin / Manager phê duyệt đơn đổi ca
    @PostMapping("/{id}/approve")
    @Transactional
    public ResponseEntity<?> approveShiftRequest(@PathVariable Long id, @RequestParam(required = false) Long approverId) {
        try {
            ShiftChangeRequest request = shiftChangeRequestRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy đơn xin đổi ca"));

            if (!"PENDING".equalsIgnoreCase(request.getStatus())) {
                return ResponseEntity.badRequest().body("Đơn này đã được xử lý trước đó!");
            }

            User approver = authenticatedUserService.getCurrentUser();
            if (approver == null && approverId != null) {
                approver = userRepository.findById(approverId).orElse(null);
            }

            request.setStatus("APPROVED");
            request.setApprover(approver);
            shiftChangeRequestRepository.save(request);

            // TỰ ĐỘNG CẬP NHẬT LỊCH XẾP CA (UserShiftSchedule)
            Optional<UserShiftSchedule> existingSchedule = scheduleRepository.findByUserIdAndScheduleDate(
                    request.getUser().getId(), request.getTargetDate());

            UserShiftSchedule schedule = existingSchedule.orElse(new UserShiftSchedule());
            schedule.setUser(request.getUser());
            schedule.setShift(request.getRequestedShift());
            schedule.setScheduleDate(request.getTargetDate());
            schedule.setNote("Đổi ca theo đơn được duyệt #" + request.getId());
            scheduleRepository.save(schedule);

            auditLogService.record(
                    "APPROVE_SHIFT_CHANGE_REQUEST",
                    "ShiftChangeRequest",
                    request.getId(),
                    approver,
                    "PENDING",
                    "APPROVED -> Assigned shift: " + request.getRequestedShift().getShiftName() + " on " + request.getTargetDate());

            return ResponseEntity.ok("Đã phê duyệt đơn xin đổi ca và tự động cập nhật lịch xếp ca thành công!");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi duyệt đơn: " + e.getMessage());
        }
    }

    // 5. Admin / Manager từ chối đơn đổi ca
    @PostMapping("/{id}/reject")
    public ResponseEntity<?> rejectShiftRequest(
            @PathVariable Long id,
            @RequestParam(required = false) Long approverId,
            @RequestBody(required = false) Map<String, Object> body) {
        try {
            ShiftChangeRequest request = shiftChangeRequestRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy đơn xin đổi ca"));

            if (!"PENDING".equalsIgnoreCase(request.getStatus())) {
                return ResponseEntity.badRequest().body("Đơn này đã được xử lý trước đó!");
            }

            User approver = authenticatedUserService.getCurrentUser();
            if (approver == null && approverId != null) {
                approver = userRepository.findById(approverId).orElse(null);
            }

            String rejectionReason = (body != null && body.containsKey("reason")) ? body.get("reason").toString() : null;

            request.setStatus("REJECTED");
            request.setApprover(approver);
            request.setRejectionReason(rejectionReason);
            shiftChangeRequestRepository.save(request);

            auditLogService.record(
                    "REJECT_SHIFT_CHANGE_REQUEST",
                    "ShiftChangeRequest",
                    request.getId(),
                    approver,
                    "PENDING",
                    "REJECTED: " + rejectionReason);

            return ResponseEntity.ok("Đã từ chối đơn xin đổi ca!");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi từ chối đơn: " + e.getMessage());
        }
    }
}
