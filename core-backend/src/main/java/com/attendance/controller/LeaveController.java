package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.LeaveRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.Attendance;
import com.attendance.model.LeaveRequest;
import com.attendance.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.LeaveRequestType;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.LeaveRequestRepository;
import com.attendance.repository.UserRepository;
import com.attendance.model.ApprovalDecision;
import com.attendance.repository.ApprovalDecisionRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.FileStorageService;
import com.attendance.service.WorkingDayService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/leaves")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final com.attendance.repository.UserShiftScheduleRepository scheduleRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuthenticatedUserService authenticatedUserService;
    private final AuditLogService auditLogService;
    private final WorkingDayService workingDayService;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;
    private final com.attendance.service.DataScopeService dataScopeService;
    private final ApprovalDecisionRepository approvalDecisionRepository;

    @PostMapping("/submit")
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> submitLeaveRequest(
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam("type") String type,
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate,
            @RequestParam("reason") String reason,
            @RequestParam(value = "file", required = false) MultipartFile file) {

        User user = authenticatedUserService.getCurrentUser();

        LeaveRequestType requestType;
        try {
            requestType = LeaveRequestType.valueOf(type);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Loại đơn không hợp lệ");
        }

        Date sqlStartDate;
        Date sqlEndDate;
        try {
            sqlStartDate = Date.valueOf(startDate);
            sqlEndDate = Date.valueOf(endDate);
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng ngày không hợp lệ (YYYY-MM-DD)!");
        }

        if (sqlStartDate.after(sqlEndDate)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày bắt đầu không thể lớn hơn ngày kết thúc!");
        }

        long overlappingCount = leaveRequestRepository.countOverlappingRequests(user.getId(), sqlStartDate, sqlEndDate);
        if (overlappingCount > 0) {
            throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING);
        }

        if (requestType == LeaveRequestType.NGHI_PHEP) {
            long daysOff = 0;
            LocalDate temp = sqlStartDate.toLocalDate();
            LocalDate end = sqlEndDate.toLocalDate();
            while (!temp.isAfter(end)) {
                if (workingDayService.isWorkingDay(temp)) {
                    daysOff++;
                }
                temp = temp.plusDays(1);
            }
            if (user.getLeaveBalance() != null && user.getLeaveBalance() < daysOff) {
                throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                        "Bạn chỉ còn " + user.getLeaveBalance() + " ngày phép, không đủ để xin nghỉ " + daysOff + " ngày!");
            }
        }

        String attachmentUrl = null;
        if (file != null && !file.isEmpty()) {
            attachmentUrl = fileStorageService.uploadFile(file, "leave_doc", user.getId());
        }

        LeaveRequest request = LeaveRequest.builder()
                .user(user)
                .type(requestType.value())
                .startDate(sqlStartDate)
                .endDate(sqlEndDate)
                .reason(reason)
                .attachmentPath(attachmentUrl)
                .build();

        LeaveRequest saved = leaveRequestRepository.save(request);

        String thongBao = "🔔 Có đơn " + (requestType == LeaveRequestType.NGHI_PHEP ? "xin nghỉ phép"
                : requestType == LeaveRequestType.NGHI_KHONG_LUONG ? "xin nghỉ không hưởng lương" : "xin làm OT")
                + " mới từ: " + user.getFullName();
        messagingTemplate.convertAndSend("/topic/leaves", thongBao);

        return ResponseEntity.ok(ApiResponse.success("Gửi đơn thành công!", LeaveRequestDTO.fromEntity(saved)));
    }

    @GetMapping("/my-requests")
    public ResponseEntity<ApiResponse<List<LeaveRequestDTO>>> getMyRequests() {
        User user = authenticatedUserService.getCurrentUser();
        List<LeaveRequestDTO> list = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    @GetMapping("/all")
    public ResponseEntity<ApiResponse<List<LeaveRequestDTO>>> getAllRequests() {
        User user = authenticatedUserService.getCurrentUser();
        List<LeaveRequest> requests = leaveRequestRepository
                .findByUserIdInOrderByCreatedAtDesc(dataScopeService.visibleUserIds());

        List<LeaveRequestDTO> list = requests.stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    @PutMapping("/{id}/status")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        User approver = authenticatedUserService.getCurrentUser();
        ApprovalStatus newStatus = ApprovalStatus.fromValue(String.valueOf(payload.get("status")));
        LeaveRequest leave = leaveRequestRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));

        if (!dataScopeService.canAccessUser(leave.getUser() != null ? leave.getUser().getId() : null)) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Bạn không có quyền duyệt đơn ngoài phòng ban của mình!");
        }

        if (leave.getUser() != null && approver.getId().equals(leave.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Người nộp đơn không được tự phê duyệt đơn của chính mình!");
        }

        if (leave.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        String oldValues = describeLeave(leave);

        if (newStatus == ApprovalStatus.APPROVED && (LeaveRequestType.NGHI_PHEP.value().equals(leave.getType())
                || LeaveRequestType.NGHI_KHONG_LUONG.value().equals(leave.getType()))) {
            LocalDate start = leave.getStartDate().toLocalDate();
            LocalDate end = leave.getEndDate().toLocalDate();

            long daysOff = 0;
            LocalDate temp = start;
            while (!temp.isAfter(end)) {
                if (workingDayService.isWorkingDay(temp)) {
                    daysOff++;
                }
                temp = temp.plusDays(1);
            }

            User employee = leave.getUser();
            if (LeaveRequestType.NGHI_PHEP.value().equals(leave.getType()) && employee.getLeaveBalance() != null) {
                if (employee.getLeaveBalance() < daysOff) {
                    throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                            "Quỹ phép của nhân viên không đủ (Chỉ còn " + employee.getLeaveBalance() + " ngày)!");
                }
                employee.setLeaveBalance(employee.getLeaveBalance() - (int) daysOff);
                userRepository.save(employee);
            }

            temp = start;
            while (!temp.isAfter(end)) {
                if (workingDayService.isWorkingDay(temp)) {
                    Date loopDate = Date.valueOf(temp);
                    for (var schedule : scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(employee.getId(), loopDate)) {
                        Optional<Attendance> existing = attendanceRepository.findByUserIdAndDateAndShiftId(
                                employee.getId(), loopDate, schedule.getShift().getId());
                        if (existing.isPresent() && existing.get().getStatus() == com.attendance.enums.AttendanceStatus.ABSENT) {
                            existing.get().setStatus(com.attendance.enums.AttendanceStatus.APPROVED_LEAVE);
                            existing.get().setNote("Nghỉ được duyệt: " + leave.getReason());
                            attendanceRepository.save(existing.get());
                        } else if (existing.isPresent() && existing.get().getStatus() != com.attendance.enums.AttendanceStatus.APPROVED_LEAVE) {
                            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                                    "Không thể duyệt nghỉ khi ca đã có chấm công ngày " + temp);
                        } else if (existing.isEmpty()) {
                            Attendance autoLog = Attendance.builder()
                                    .user(employee).shift(schedule.getShift()).branch(employee.getBranch())
                                    .date(loopDate)
                                    .status(com.attendance.enums.AttendanceStatus.APPROVED_LEAVE)
                                    .note("Nghỉ được duyệt: " + leave.getReason())
                                    .build();
                            attendanceRepository.save(autoLog);
                        }
                    }
                }
                temp = temp.plusDays(1);
            }
        }

        leave.setStatus(newStatus);
        leaveRequestRepository.save(leave);

        if (approvalDecisionRepository != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .requestType("LEAVE")
                    .requestId(leave.getId())
                    .approverId(approver.getId())
                    .decision(newStatus.value())
                    .reason(payload.get("rejectionReason"))
                    .build());
        }

        auditLogService.record(
                "UPDATE_LEAVE_STATUS",
                "LeaveRequest",
                leave.getId(),
                approver,
                oldValues,
                describeLeave(leave));

        return ResponseEntity.ok(ApiResponse.successMessage("Cập nhật trạng thái đơn thành công!"));
    }

    private String describeLeave(LeaveRequest leave) {
        if (leave == null) {
            return null;
        }

        User user = leave.getUser();
        return String.format(
                "Type: %s, Status: %s, User: %s <%s>, StartDate: %s, EndDate: %s, Reason: %s",
                leave.getType(),
                leave.getStatus(),
                user != null ? user.getFullName() : null,
                user != null ? user.getEmail() : null,
                leave.getStartDate(),
                leave.getEndDate(),
                leave.getReason());
    }
}
