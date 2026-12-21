package com.attendance.module.auth.service;

import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.payroll.service.CompensationAdministrationService;
import com.attendance.module.schedule.service.DefaultShiftScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Điều phối tập trung dữ liệu dẫn xuất khi tiếp nhận nhân viên mới
 * và khi thay đổi vị trí công tác hoặc trạng thái làm việc.
 */
@Service
@RequiredArgsConstructor
public class EmployeeLifecycleService {

    private static final String SPECIAL_FLEX_ATTENDANCE_NOTE =
            "CHÍNH SÁCH ĐẶC BIỆT: Kích hoạt quyền check-in/out linh hoạt trước khi hết ca";

    private final SystemRoleRepository systemRoleRepository;
    private final RbacService rbacService;
    private final EmploymentProfileRepository employmentProfileRepository;
    private final CompensationAdministrationService compensationAdministrationService;

    @Autowired(required = false)
    private AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private DefaultShiftScheduleService defaultShiftScheduleService;

    @Lazy
    @Autowired(required = false)
    private OrganizationGraphService organizationGraphService;

    /**
     * Khởi tạo toàn bộ dữ liệu dẫn xuất sau khi tạo tài khoản nhân viên mới:
     * vai trò khởi điểm, phân công công tác, lương ban đầu (nếu nhập),
     * hồ sơ việc làm, hồ sơ bảo hiểm mặc định, quỹ phép năm, phân ca mặc định
     * và làm mới đồ thị tổ chức.
     */
    @Transactional
    public void onboardNewEmployee(
            User savedUser,
            User sourceRequest,
            User operator,
            LocalDate effectiveStartDate,
            EmploymentStatus effectiveStatus) {
        LocalDate startDate = effectiveStartDate != null ? effectiveStartDate : LocalDate.now();
        EmploymentStatus status = effectiveStatus != null ? effectiveStatus : EmploymentStatus.ACTIVE;

        Long dynamicRoleId = compensationAdministrationService.resolveDefaultEntryRoleId(status.name());
        SystemRole initialRole = (dynamicRoleId != null
                ? systemRoleRepository.findById(dynamicRoleId)
                : Optional.<SystemRole>empty())
                .or(() -> status == EmploymentStatus.INTERN
                        ? systemRoleRepository.findByRoleCode(UserRole.INTERN.value())
                        : Optional.empty())
                .or(() -> systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .or(() -> systemRoleRepository.findByRoleCode(UserRole.STAFF.value()))
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa cấu hình vai trò nhân viên cơ bản."));
        if (initialRole.getRoleCode() != null && !initialRole.getRoleCode().isBlank()) {
            savedUser.setRole(initialRole.getRoleCode());
        }
        rbacService.assignRolesToUser(1L, savedUser.getId(), Set.of(initialRole.getId()), operator);

        compensationAdministrationService.recordAssignment(savedUser, operator, startDate);

        String salaryDecisionRef = sourceRequest != null ? sourceRequest.getSalaryDecisionReference() : null;
        if (sourceRequest != null && sourceRequest.getInitialBaseSalary() != null) {
            compensationAdministrationService.recordInitialSalary(
                    savedUser,
                    sourceRequest.getInitialBaseSalary(),
                    startDate,
                    salaryDecisionRef,
                    operator);
        }

        String policyNotes = isFlexibleAttendanceStatus(status) ? SPECIAL_FLEX_ATTENDANCE_NOTE : null;
        employmentProfileRepository.save(EmploymentProfile.builder()
                .userId(savedUser.getId())
                .employmentStatus(status)
                .startDate(startDate)
                .notes(policyNotes)
                .build());

        compensationAdministrationService.ensureDefaultInsuranceEnrollment(
                savedUser, status, startDate, salaryDecisionRef, operator);

        if (annualLeaveService != null) {
            annualLeaveService.initializeOnOnboarding(
                    savedUser.getId(),
                    startDate,
                    sourceRequest != null ? sourceRequest.getAnnualLeaveCategory() : null,
                    sourceRequest != null ? sourceRequest.getInitialAnnualLeaveDays() : null,
                    operator != null ? operator.getId() : null);
        }

        final Long createdUserId = savedUser.getId();
        final Long operatorId = operator != null ? operator.getId() : null;
        runAfterCommit(() -> {
            if (defaultShiftScheduleService != null) {
                defaultShiftScheduleService.assignDefaultShiftsForNewUserAsync(createdUserId, operatorId);
            }
            if (organizationGraphService != null) {
                organizationGraphService.invalidate();
            }
        });
    }

    /**
     * Đồng bộ phân công công tác (bao gồm thay đổi phòng ban/domain),
     * trạng thái hồ sơ việc làm, chế độ bảo hiểm mặc định, quỹ phép năm
     * và đồ thị tổ chức khi cập nhật nhân viên.
     */
    @Transactional
    public void reconcileEmployeeTransition(
            User updatedUser,
            Long oldTitleId,
            Long oldDepartmentId,
            Long oldBranchId,
            EmploymentStatus requestedStatus,
            User operator) {
        Long newTitleId = updatedUser.getJobTitleEntity() == null ? null : updatedUser.getJobTitleEntity().getId();
        Long newDepartmentId = updatedUser.getDepartmentId();
        Long newBranchId = updatedUser.getBranch() == null ? null : updatedUser.getBranch().getId();

        boolean orgChanged = !Objects.equals(oldTitleId, newTitleId)
                || !Objects.equals(oldDepartmentId, newDepartmentId)
                || !Objects.equals(oldBranchId, newBranchId);

        LocalDate effectiveDate = LocalDate.now();
        if (orgChanged) {
            if (updatedUser.getSystemRoles() != null && updatedUser.getSystemRoles().size() == 1) {
                rbacService.assignRolesToUser(1L, updatedUser.getId(),
                        Set.of(updatedUser.getSystemRoles().iterator().next().getId()), operator);
            }
            compensationAdministrationService.recordAssignment(updatedUser, operator, effectiveDate);
        }

        boolean statusChanged = false;
        if (requestedStatus != null) {
            EmploymentProfile profile = employmentProfileRepository.findByUserId(updatedUser.getId()).orElse(null);
            if (profile != null && profile.getEmploymentStatus() != requestedStatus) {
                EmploymentStatus previousStatus = profile.getEmploymentStatus();
                profile.setEmploymentStatus(requestedStatus);
                if (isFlexibleAttendanceStatus(requestedStatus)) {
                    if (profile.getNotes() == null || profile.getNotes().isBlank()) {
                        profile.setNotes(SPECIAL_FLEX_ATTENDANCE_NOTE);
                    }
                } else if (SPECIAL_FLEX_ATTENDANCE_NOTE.equals(profile.getNotes())) {
                    profile.setNotes(null);
                }
                employmentProfileRepository.save(profile);
                statusChanged = true;

                if (requestedStatus == EmploymentStatus.ACTIVE
                        || (previousStatus == EmploymentStatus.INTERN && requestedStatus == EmploymentStatus.PROBATION)) {
                    compensationAdministrationService.ensureDefaultInsuranceEnrollment(
                            updatedUser, requestedStatus, effectiveDate, null, operator);
                    if (annualLeaveService != null) {
                        LocalDate leaveStart = previousStatus == EmploymentStatus.INTERN
                                ? effectiveDate
                                : (profile.getStartDate() != null ? profile.getStartDate() : effectiveDate);
                        annualLeaveService.initializeOnOnboarding(
                                updatedUser.getId(),
                                leaveStart,
                                profile.getAnnualLeaveCategory(),
                                null,
                                operator != null ? operator.getId() : null);
                    }
                }
            }
        }

        if (orgChanged || statusChanged) {
            runAfterCommit(() -> {
                if (organizationGraphService != null) {
                    organizationGraphService.invalidate();
                }
            });
        }
    }

    private boolean isFlexibleAttendanceStatus(EmploymentStatus status) {
        return status == EmploymentStatus.PROBATION || status == EmploymentStatus.INTERN;
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
