## 2.2. Thiết kế hệ thống

Từ 14 Use Case đã phân tích ở Mục 2.1 và 85 bảng dữ liệu cài đặt ban đầu của hệ thống, quá trình thiết kế tiến hành chuẩn hóa, hợp nhất các thành phần trùng lặp (bộ đơn từ đồng nhất cấu trúc, các bảng chính sách đãi ngộ, các luồng giải ngân cùng bản chất) về mô hình tối giản gồm **39 lớp thực thể cốt lõi** và **39 bảng dữ liệu quan hệ MySQL 8** tương ứng 1–1.

### 2.2.1. Xây dựng biểu đồ lớp

#### a) Trích rút danh từ và lựa chọn lớp thực thể

Hệ thống quản lý nhân sự, chấm công khuôn mặt và tiền lương doanh nghiệp vận hành theo luồng khép kín: doanh nghiệp tổ chức mạng lưới gồm **Chi nhánh** và **Phòng ban** gắn miền chuyên môn; **Nhân viên** sở hữu **Tài khoản**, **Chức danh**, **Phiên bản lương hợp đồng**, đăng ký đặc trưng khuôn mặt và được gán **Vai trò hệ thống**, **Quyền hạn** cùng **Quyền hiệu lực** theo phạm vi đơn vị. Phòng nhân sự cấu hình **Khung ca làm việc**, **Định biên ca theo phòng ban**, **Lịch nghỉ lễ – làm bù** và phân bổ **Lịch phân công ca** cho nhân sự. Hằng ngày, nhân viên chấm công sinh trắc học tạo ra **Bản ghi chấm công** và các **Nhật ký lượt quẹt** chi tiết. Khi phát sinh nhu cầu nghỉ hoặc điều chỉnh công, nhân viên lập **Đơn từ hành chính** (nghỉ phép sử dụng **Loại nghỉ phép** và khấu trừ vào **Quỹ phép năm** thông qua **Chi tiết ngày nghỉ**, giải trình, tăng ca, đổi ca, công tác) và trải qua các lượt **Quyết định phê duyệt**.

Cuối tháng, bộ phận nhân sự mở **Kỳ bảng công**, xác nhận **Biên bản xác nhận công phòng ban** và chốt **Dòng tổng hợp bảng công**. Căn cứ dữ liệu công, **Quy tắc đãi ngộ** và **Hồ sơ bảo hiểm**, bộ phận tài chính – kế toán khởi tạo **Đợt tính lương** để sinh **Phiếu lương**, đồng thời xử lý **Đơn tạm ứng lương**, lập **Lệnh chi ngân hàng** cùng các **Khoản chi chi tiết** gửi ngân hàng đối soát thanh toán. Song song đó, doanh nghiệp ban hành **Văn bản quy chế** tách thành **Đoạn tri thức quy chế** phục vụ **Phiên hội thoại** và **Lượt hỏi đáp** của Trợ lý ảo, cho phép tạo **Tác vụ sinh đơn tự động**; toàn bộ hệ thống vận hành trên **Tham số cấu hình** và được giám sát qua **Nhật ký kiểm toán**.

Từ đoạn mô tả nghiệp vụ trên, thực hiện sàng lọc danh từ qua 5 nhóm chuẩn kỹ nghệ phân tích thiết kế hướng đối tượng:

| Nhóm sàng lọc | Kết quả phân loại danh từ trong bài toán | Quyết định thiết kế |
| :--- | :--- | :--- |
| **1. Danh từ ngoài phạm vi / thiết bị phần cứng** | `hệ thống`, `máy chấm công`, `trình duyệt`, `cổng ngân hàng`, `dữ liệu`, `người dùng cuối`, `tệp ảnh thô` | Loại bỏ khỏi tập thực thể miền nghiệp vụ (nằm ở tầng hạ tầng hoặc tác nhân giao tiếp ngoài biên). |
| **2. Danh từ chỉ giá trị / thuộc tính đơn giản** | `mã nhân viên`, `tọa độ`, `bán kính`, `địa chỉ IP`, `véc-tơ khuôn mặt`, `số tài khoản`, `lương cơ bản`, `lương đóng bảo hiểm`, `số ngày phép`, `trạng thái`, `mật khẩu`, `họ tên` | Chuyển thành **thuộc tính** gắn trên các thực thể chủ quản tương ứng (`Branch`, `User`, `ContractSalaryVersion`, `AttendanceLog`, `AnnualLeavePeriod`). |
| **3. Danh từ trùng lặp hoặc vai trò người dùng** | `nhân viên`, `quản lý`, `trưởng phòng`, `giám đốc chi nhánh`, `tổng giám đốc`, `quản trị viên`, `người tạo đơn`, `người duyệt` | Quy nhất về lớp thực thể tài khoản `User` phân biệt thẩm quyền thông qua `JobTitle`, `SystemRole` và `PermissionGrant`. |
| **4. Quan hệ nhiều – nhiều (`n-n`) cần tách lớp liên kết** | `Nhân viên – Vai trò`, `Vai trò – Quyền hạn`, `Phòng ban – Ca làm việc`, `Đơn từ – Ngày nghỉ phép`, `Lệnh chi – Người thụ hưởng` | Tách thành các lớp liên kết mang thuộc tính kiểm soát: `UserRole`, `RolePermission`, `DepartmentShiftCapacity`, `LeaveRequestDay`, `DisbursementItem`. |
| **5. Thực thể cốt lõi được giữ lại** | 39 danh từ độc lập mang định danh, vòng đời trạng thái và hành vi nghiệp vụ rõ ràng | Chốt thành **39 lớp thực thể** phân bố theo 7 phân hệ nghiệp vụ trong `Hình 2.9`. |


#### b) Xác định thuộc tính và phương thức cho các lớp

Mỗi lớp thực thể được xác định đầy đủ thuộc tính riêng tư (`-`) cùng kiểu dữ liệu tường minh và các phương thức nghiệp vụ công khai (`+`) phục vụ các Use Case từ `UC-01` đến `UC-14`:

**Cụm 1: Tổ chức, Nhân sự và Phân quyền**

1. **Lớp `Branch`** *(Chi nhánh / Trụ sở chính & cấu hình vùng định vị chấm công)*

   - *Thuộc tính:* `- id: Long`; `- branchCode: String`; `- branchName: String`; `- address: String`; `- latitude: Double`; `- longitude: Double`; `- radiusMeters: Double`; `- accuracyToleranceMeters: Double`; `- allowedIpRanges: String`; `- wifiSsid: String`; `- verificationMode: String`; `- isHeadquarters: Boolean`; `- managerId: Long`; `- status: String`.
   - *Phương thức:* `+ isWithinGeofence(lat: Double, lng: Double): Boolean`; `+ isAllowedIp(ipAddress: String): Boolean`.

2. **Lớp `Department`** *(Phòng ban phân cấp gắn miền nhiệm vụ chuyên môn)*

   - *Thuộc tính:* `- id: Long`; `- departmentCode: String`; `- departmentName: String`; `- domain: Enum`; `- description: String`; `- managerId: Long`; `- status: String`.
   - *Phương thức:* `+ hasDomain(domainName: String): Boolean`; `+ isActive(): Boolean`.

3. **Lớp `JobTitle`** *(Danh mục chức danh nhân sự hiển thị, không tham gia tính lương hay phân quyền)*

   - *Thuộc tính:* `- id: Long`; `- titleCode: String`; `- titleName: String`; `- level: Integer`; `- defaultRole: String`; `- description: String`; `- status: String`.
   - *Phương thức:* `+ isActive(): Boolean`.

4. **Lớp `User`** *(Tài khoản định danh, hồ sơ cá nhân, sinh trắc học & ngân hàng)*

   - *Thuộc tính:* `- id: Long`; `- employeeCode: String`; `- fullName: String`; `- email: String`; `- password: String`; `- status: String`; `- mustChangePassword: Boolean`; `- faceEncoding: String`; `- avatarPath: String`; `- phoneNumber: String`; `- personalEmail: String`; `- citizenId: String`; `- gender: String`; `- bankAccountNumber: String`; `- bankAccountName: String`; `- bankName: String`; `- bankBin: String`.
   - *Phương thức:* `+ isActive(): Boolean`; `+ updateContact(phone: String, personalEmail: String): void`; `+ updateBankAccount(accNo: String, accName: String, bankName: String, bankBin: String): void`; `+ registerFaceSample(encoding: String, avatarPath: String): void`.

5. **Lớp `ContractSalaryVersion`** *(Phiên bản mức lương hợp đồng theo ngày hiệu lực)*

   - *Thuộc tính:* `- id: Long`; `- versionNumber: Integer`; `- baseSalary: BigDecimal`; `- insuranceSalary: BigDecimal`; `- allowance: BigDecimal`; `- status: String`; `- effectiveDate: LocalDate`; `- decisionReference: String`; `- proposedBy: Long`; `- approvedBy: Long`; `- approvedAt: LocalDateTime`.
   - *Phương thức:* `+ isEffectiveOn(date: LocalDate): Boolean`; `+ approve(approverId: Long): void`.

6. **Lớp `SystemRole`** *(Vai trò cơ bản trên hệ thống)*

   - *Thuộc tính:* `- id: Long`; `- roleCode: String`; `- roleName: String`; `- description: String`; `- isSystemDefault: Boolean`.
   - *Phương thức:* `+ isSystemDefault(): Boolean`.

7. **Lớp `Permission`** *(Danh mục mã quyền chức năng)*

   - *Thuộc tính:* `- id: Long`; `- code: String`; `- name: String`; `- module: String`; `- description: String`.
   - *Phương thức:* `+ matchesCode(permissionCode: String): Boolean`.

8. **Lớp `UserRole`** *(Lớp liên kết gán vai trò và cấp bậc phê duyệt cho tài khoản)*

   - *Thuộc tính:* `- userId: Long`; `- roleId: Long`; `- level: Integer`.
   - *Phương thức:* `+ isAssignedTo(targetRoleId: Long): Boolean`; `+ outranks(other: UserRole): Boolean`.

9. **Lớp `RolePermission`** *(Lớp liên kết gán quyền và phạm vi mặc định theo vai trò)*

   - *Thuộc tính:* `- roleId: Long`; `- permissionId: Long`; `- scopeType: Enum`.
   - *Phương thức:* `+ getDefaultScopeType(): String`.

10. **Lớp `DomainPermission`** *(Ánh xạ quyền chuyên môn theo miền phòng ban)*

   - *Thuộc tính:* `- id: Long`; `- domain: Enum`; `- scopeType: Enum`; `- description: String`.
   - *Phương thức:* `+ appliesToDomain(targetDomain: String): Boolean`.

11. **Lớp `PermissionGrant`** *(Quyền hiệu lực thực tế của tài khoản kèm phạm vi đơn vị)*

   - *Thuộc tính:* `- id: Long`; `- sourceType: Enum`; `- scopeType: Enum`; `- scopeKey: String`; `- status: Enum`; `- validFrom: LocalDateTime`; `- validTo: LocalDateTime`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ isEffectiveAt(time: LocalDateTime): Boolean`; `+ coversDepartment(deptId: Long): Boolean`; `+ coversBranch(targetBranchId: Long): Boolean`; `+ revoke(): void`.

**Cụm 2: Lịch làm việc, Ca kíp và Ngày lễ**

12. **Lớp `Shift`** *(Khung giờ ca làm việc chuẩn (ca ngày, ca đêm, ca gãy))*

   - *Thuộc tính:* `- id: Long`; `- shiftCode: String`; `- shiftName: String`; `- startTime: LocalTime`; `- endTime: LocalTime`; `- breakStartTime: LocalTime`; `- breakEndTime: LocalTime`; `- breakDurationMinutes: Integer`; `- isOvernight: Boolean`; `- nightAllowancePercent: Double`; `- isSplitShift: Boolean`; `- status: String`.
   - *Phương thức:* `+ getStandardWorkMinutes(): Integer`; `+ isOvernightShift(): Boolean`; `+ isActive(): Boolean`.

13. **Lớp `DepartmentShiftCapacity`** *(Định biên số lượng nhân sự theo từng ca và phòng ban)*

   - *Thuộc tính:* `- id: Long`; `- maxSlots: Integer`.
   - *Phương thức:* `+ isUnlimited(): Boolean`; `+ canAcceptMore(currentAssigned: Integer): Boolean`.

14. **Lớp `UserShiftSchedule`** *(Lịch phân công ca làm việc cụ thể theo nhân viên và ngày)*

   - *Thuộc tính:* `- id: Long`; `- scheduleDate: LocalDate`; `- note: String`; `- assignedBy: Long`.
   - *Phương thức:* `+ isOnDate(targetDate: LocalDate): Boolean`; `+ belongsToDepartment(deptId: Long): Boolean`.

15. **Lớp `CalendarException`** *(Lịch ngày nghỉ lễ, ngày nghỉ đặc biệt và ngày làm bù)*

   - *Thuộc tính:* `- id: Long`; `- title: String`; `- dayType: Enum`; `- startDate: LocalDate`; `- endDate: LocalDate`; `- totalDays: Integer`; `- payMultiplier: BigDecimal`; `- isRecurringYearly: Boolean`; `- description: String`; `- status: String`.
   - *Phương thức:* `+ coversDate(date: LocalDate): Boolean`; `+ isCompensatoryWorkday(): Boolean`; `+ isPublicHoliday(): Boolean`.

**Cụm 3: Chấm công và Bảng công kỳ**

16. **Lớp `Attendance`** *(Bản ghi tổng hợp kết quả chấm công theo nhân viên, ngày và ca)*

   - *Thuộc tính:* `- id: Long`; `- workDate: LocalDate`; `- checkInTime: LocalDateTime`; `- checkOutTime: LocalDateTime`; `- status: Enum`; `- workedMinutes: Integer`; `- overtimeMinutes: Integer`; `- nightMinutes: Integer`; `- note: String`.
   - *Phương thức:* `+ calculateWorkedMinutes(): Integer`; `+ isLate(): Boolean`; `+ isRemotePending(): Boolean`.

17. **Lớp `AttendanceLog`** *(Nhật ký chi tiết từng lượt quẹt khuôn mặt vào/ra ca)*

   - *Thuộc tính:* `- id: Long`; `- eventType: Enum`; `- eventTime: LocalDateTime`; `- verifyMethod: Enum`; `- latitude: Double`; `- longitude: Double`; `- ipAddress: String`; `- snapshotPath: String`.
   - *Phương thức:* `+ isCheckIn(): Boolean`; `+ isVerifiedAtBranch(): Boolean`.

18. **Lớp `TimesheetPeriod`** *(Kỳ bảng công tháng và trạng thái khóa số liệu)*

   - *Thuộc tính:* `- id: Long`; `- year: Integer`; `- month: Integer`; `- currentRevision: Integer`; `- status: Enum`; `- contentHash: String`; `- lockedAt: LocalDateTime`; `- lockedBy: Long`; `- reopenReason: String`.
   - *Phương thức:* `+ isLocked(): Boolean`; `+ lock(lockerId: Long, hash: String): void`; `+ reopenForAdjustment(reason: String): void`.

19. **Lớp `TimesheetDeptConfirmation`** *(Biên bản xác nhận bảng công cấp phòng ban theo kỳ)*

   - *Thuộc tính:* `- id: Long`; `- revisionNumber: Integer`; `- status: Enum`; `- confirmedBy: Long`; `- confirmedAt: LocalDateTime`; `- note: String`.
   - *Phương thức:* `+ confirm(managerId: Long): void`; `+ rejectByHr(reason: String): void`; `+ isConfirmed(): Boolean`.

20. **Lớp `TimesheetLine`** *(Dòng tổng hợp ngày công, đi muộn, tăng ca theo nhân viên trong kỳ)*

   - *Thuộc tính:* `- id: Long`; `- revisionNumber: Integer`; `- nominalWorkdays: Integer`; `- standardHours: BigDecimal`; `- actualHours: BigDecimal`; `- paidHours: BigDecimal`; `- unpaidHours: BigDecimal`; `- unpaidLeaveWorkdays: Integer`; `- leaveDays: BigDecimal`; `- overtimeHours: BigDecimal`; `- lateMinutes: Integer`; `- earlyMinutes: Integer`.
   - *Phương thức:* `+ getPaidWorkRatio(): BigDecimal`; `+ hasUnpaidAbsence(): Boolean`.

**Cụm 4: Đơn từ, Phê duyệt và Quỹ phép năm**

21. **Lớp `LeaveType`** *(Danh mục loại hình nghỉ phép và chế độ hưởng lương)*

   - *Thuộc tính:* `- id: Long`; `- typeCode: String`; `- typeName: String`; `- isPaid: Boolean`; `- salaryRate: BigDecimal`; `- deductAnnualLeave: Boolean`; `- requiresAttachment: Boolean`; `- maxDaysAllowed: Integer`; `- approvalTiers: Integer`; `- status: String`.
   - *Phương thức:* `+ deductsFromAnnualQuota(): Boolean`; `+ isActive(): Boolean`.

22. **Lớp `AnnualLeavePeriod`** *(Quỹ ngày phép năm của từng nhân viên theo từng năm)*

   - *Thuộc tính:* `- id: Long`; `- leaveYear: Integer`; `- grantedDays: Integer`; `- carryoverDays: Integer`; `- adjustmentDays: Integer`; `- entitlementBasis: String`; `- certifiedBy: Long`; `- certifiedAt: LocalDateTime`; `- sourceNote: String`.
   - *Phương thức:* `+ getTotalEntitlement(): Integer`; `+ isCertified(): Boolean`.

23. **Lớp `EmployeeRequest`** *(Đơn từ hành chính hợp nhất (nghỉ phép, tăng ca, giải trình, đổi ca, công tác))*

   - *Thuộc tính:* `- id: Long`; `- requestType: Enum`; `- startDate: LocalDate`; `- endDate: LocalDate`; `- reason: String`; `- attachmentPath: String`; `- isPostPayroll: Boolean`; `- payloadJson: String`; `- status: Enum`; `- createdAt: LocalDateTime`; `- updatedAt: LocalDateTime`.
   - *Phương thức:* `+ isPending(): Boolean`; `+ canBeCancelled(): Boolean`; `+ cancel(): void`.

24. **Lớp `LeaveRequestDay`** *(Chi tiết phân bổ từng ngày nghỉ của đơn nghỉ phép để khấu trừ quỹ)*

   - *Thuộc tính:* `- id: Long`; `- leaveDate: LocalDate`; `- payType: Enum`; `- countsAgainstPeriod: Boolean`.
   - *Phương thức:* `+ isDeductingQuota(): Boolean`; `+ isUnpaid(): Boolean`.

25. **Lớp `ApprovalDecision`** *(Lịch sử quyết định phê duyệt, trả lại hoặc từ chối đơn từ)*

   - *Thuộc tính:* `- id: Long`; `- decision: Enum`; `- reason: String`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ isApproved(): Boolean`.

**Cụm 5: Tiền lương, Bảo hiểm, Tạm ứng và Lệnh chi**

26. **Lớp `CompensationRule`** *(Quy tắc khung lương tham khảo, phụ cấp cố định theo vai trò/miền, lương vùng, hệ số tăng ca và hạn mức tạm ứng)*

   - *Thuộc tính:* `- id: Long`; `- ruleType: Enum`; `- ruleName: String`; `- roleLevel: Integer`; `- domain: Enum`; `- effectiveFrom: LocalDate`; `- effectiveTo: LocalDate`; `- decisionReference: String`; `- rulePayload: String`; `- status: Enum`; `- approvedBy: Long`; `- approvedAt: LocalDateTime`.
   - *Phương thức:* `+ isEffectiveOn(date: LocalDate): Boolean`; `+ isApproved(): Boolean`.

27. **Lớp `InsuranceEnrollment`** *(Hồ sơ đăng ký đóng bảo hiểm bắt buộc và tỷ lệ khấu trừ)*

   - *Thuộc tính:* `- id: Long`; `- contractType: Enum`; `- nationality: String`; `- isRetired: Boolean`; `- participatesBhxh: Boolean`; `- participatesBhyt: Boolean`; `- participatesBhtn: Boolean`; `- insuranceBasisOverride: BigDecimal`; `- declarationYear: Integer`; `- declarationMonth: Integer`; `- effectiveFrom: LocalDate`; `- effectiveTo: LocalDate`; `- decisionReference: String`; `- status: Enum`; `- approvedBy: Long`.
   - *Phương thức:* `+ isEligibleForMandatoryInsurance(): Boolean`; `+ isActiveOn(date: LocalDate): Boolean`.

28. **Lớp `PayrollRun`** *(Đợt tính lương chính thức hoặc điều chỉnh theo kỳ bảng công)*

   - *Thuộc tính:* `- id: Long`; `- timesheetRevisionNumber: Integer`; `- runType: Enum`; `- runNo: Integer`; `- state: Enum`; `- contentHash: String`; `- makerId: Long`; `- checkerId: Long`; `- hrConfirmerId: Long`; `- approverId: Long`; `- verifiedAt: LocalDateTime`; `- hrConfirmedAt: LocalDateTime`; `- approvedAt: LocalDateTime`; `- rejectionReason: String`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ isAdjustmentRun(): Boolean`; `+ canApprove(): Boolean`; `+ invalidate(reason: String): void`.

29. **Lớp `PayrollLine`** *(Phiếu lương chi tiết từng nhân viên trong một đợt tính lương)*

   - *Thuộc tính:* `- id: Long`; `- baseSalary: BigDecimal`; `- allowance: BigDecimal`; `- otSalary: BigDecimal`; `- insuranceBasis: BigDecimal`; `- employeeInsurance: BigDecimal`; `- employerInsurance: BigDecimal`; `- personalIncomeTax: BigDecimal`; `- deductions: BigDecimal`; `- advanceAmount: BigDecimal`; `- netSalary: BigDecimal`; `- deltaAmount: BigDecimal`; `- currency: String`; `- policyInputSha256: String`.
   - *Phương thức:* `+ calculateNetSalary(): BigDecimal`; `+ requiresRecovery(): Boolean`.

30. **Lớp `SalaryAdvance`** *(Đơn đề nghị tạm ứng lương và theo dõi kỳ khấu trừ)*

   - *Thuộc tính:* `- id: Long`; `- year: Integer`; `- month: Integer`; `- amount: BigDecimal`; `- reason: String`; `- status: Enum`; `- approvedBy: Long`; `- approvedAt: LocalDateTime`; `- rejectionReason: String`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ isDeductibleInPayroll(): Boolean`; `+ isApproved(): Boolean`.

31. **Lớp `BankDisbursementOrder`** *(Lệnh chi ngân hàng tổng hợp giải ngân lương hoặc tạm ứng)*

   - *Thuộc tính:* `- id: Long`; `- orderCode: String`; `- orderType: Enum`; `- bankProvider: String`; `- totalAmount: BigDecimal`; `- totalRecipients: Integer`; `- payloadHash: String`; `- digitalSignature: String`; `- createdBy: Long`; `- signedBy: Long`; `- signedAt: LocalDateTime`; `- status: Enum`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ isSigned(): Boolean`; `+ verifySignature(): Boolean`.

32. **Lớp `DisbursementItem`** *(Khoản chi chi tiết tới từng người thụ hưởng kèm thông tin tài khoản)*

   - *Thuộc tính:* `- id: Long`; `- direction: Enum`; `- amount: BigDecimal`; `- currency: String`; `- recipientName: String`; `- recipientAccountName: String`; `- recipientBankName: String`; `- recipientAccountLast4: String`; `- recipientAccountHash: String`; `- attemptNo: Integer`; `- status: Enum`; `- bankTransactionId: String`; `- bankEventId: String`; `- evidenceReference: String`; `- evidencePayloadHash: String`; `- failureReason: String`; `- reconciledBy: Long`; `- reconciledAt: LocalDateTime`.
   - *Phương thức:* `+ isSettled(): Boolean`; `+ isRecoveryItem(): Boolean`.

**Cụm 6: Quy chế nội bộ và Trợ lý ảo Chatbot**

33. **Lớp `Policy`** *(Văn bản quy chế, nội quy lao động nội bộ theo phạm vi áp dụng)*

   - *Thuộc tính:* `- id: Long`; `- title: String`; `- category: String`; `- summary: String`; `- content: String`; `- attachmentUrl: String`; `- attachmentName: String`; `- fileType: String`; `- visibility: Enum`; `- effectiveFrom: LocalDate`; `- effectiveTo: LocalDate`; `- isActive: Boolean`; `- updatedBy: Long`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ isEffectiveOn(date: LocalDate): Boolean`; `+ isPublic(): Boolean`.

34. **Lớp `PolicyKnowledgeChunk`** *(Đoạn văn bản tri thức đã tách từ quy chế để phục vụ tìm kiếm ngữ nghĩa)*

   - *Thuộc tính:* `- id: Long`; `- sectionCode: String`; `- title: String`; `- chunkContent: String`; `- contentHash: String`; `- embeddingProvider: String`; `- embeddingDimension: Integer`; `- tokenEstimate: Integer`; `- lifecycleStage: Enum`; `- clusterNamespace: String`; `- isActive: Boolean`.
   - *Phương thức:* `+ isSearchable(): Boolean`; `+ supersedeBy(newerChunkId: Long): void`.

35. **Lớp `ChatConversation`** *(Phiên hội thoại của người dùng với Trợ lý ảo nội bộ)*

   - *Thuộc tính:* `- id: String`; `- focusJson: String`; `- createdAt: LocalDateTime`; `- updatedAt: LocalDateTime`.
   - *Phương thức:* `+ updateFocus(focusPayload: String): void`.

36. **Lớp `ChatTurn`** *(Từng lượt hỏi – đáp và trích dẫn căn cứ quy chế trong phiên hội thoại)*

   - *Thuộc tính:* `- id: Long`; `- userMessage: String`; `- botReply: String`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ matchesKeyword(keyword: String): Boolean`.

37. **Lớp `ChatbotActionJob`** *(Tác vụ nền tiếp nhận yêu cầu tạo đơn tự động từ Trợ lý ảo)*

   - *Thuộc tính:* `- id: Long`; `- trackingId: String`; `- actionType: String`; `- payload: String`; `- status: Enum`; `- errorMessage: String`; `- retryCount: Integer`; `- maxRetries: Integer`; `- nextRetryAt: LocalDateTime`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ canRetry(): Boolean`; `+ markCompleted(requestId: Long): void`.

**Cụm 7: Cấu hình hệ thống và Nhật ký kiểm toán**

38. **Lớp `SystemMetadata`** *(Tham số cấu hình vận hành toàn hệ thống)*

   - *Thuộc tính:* `- id: Long`; `- configGroup: String`; `- configKey: String`; `- configName: String`; `- configValue: String`; `- dataType: String`; `- description: String`; `- isSystem: Boolean`; `- updatedAt: LocalDateTime`.
   - *Phương thức:* `+ getNumericValue(): Double`; `+ restoreDefault(defaultValue: String): void`.

39. **Lớp `AuditLog`** *(Nhật ký kiểm toán ghi nhận dấu vết các thao tác nhạy cảm)*

   - *Thuộc tính:* `- id: Long`; `- action: String`; `- entityName: String`; `- entityId: Long`; `- performedByLabel: String`; `- oldValues: String`; `- newValues: String`; `- createdAt: LocalDateTime`.
   - *Phương thức:* `+ matchesEntity(name: String, id: Long): Boolean`.

#### c) Xác định mối quan hệ giữa các lớp

Toàn hệ thống gồm **65 mối quan hệ** được chuẩn hóa theo ba loại cơ bản: **Kết hợp** (Association – ký hiệu `--` kèm bội số hai đầu), **Thu nạp** (Aggregation – ký hiệu `o--`) và **Hợp thành** (Composition – ký hiệu `*--`). Toàn bộ quan hệ nhiều – nhiều (`n-n`) đã được phân rã triệt để thông qua các lớp trung gian.

**Cụm 1: Tổ chức, Nhân sự và Phân quyền**

- 1 chi nhánh (`Branch`) có nhiều phòng ban (`Department`) trực thuộc => Mối quan hệ giữa `Branch` và `Department` là `1-n`: Mối quan hệ thu nạp.
- 1 chi nhánh cha (`Branch`) có thể quản lý nhiều chi nhánh con (`Branch`) => Mối quan hệ giữa `Branch` và `Branch` là `0..1-n`: Mối quan hệ kết hợp.
- 1 phòng ban cha (`Department`) có thể quản lý nhiều phòng ban trực thuộc (`Department`) => Mối quan hệ giữa `Department` và `Department` là `0..1-n`: Mối quan hệ kết hợp.
- 1 chi nhánh (`Branch`) có nhiều nhân sự (`User`) công tác tại chi nhánh => Mối quan hệ giữa `Branch` và `User` là `1-n`: Mối quan hệ thu nạp.
- 1 phòng ban (`Department`) có thể gồm nhiều nhân viên (`User`) trực thuộc => Mối quan hệ giữa `Department` và `User` là `0..1-n`: Mối quan hệ thu nạp.
- 1 chức danh (`JobTitle`) có thể được gán cho nhiều nhân sự (`User`) => Mối quan hệ giữa `JobTitle` và `User` là `0..1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) có lịch sử nhiều phiên bản lương hợp đồng (`ContractSalaryVersion`) => Mối quan hệ giữa `User` và `ContractSalaryVersion` là `1-n`: Mối quan hệ hợp thành.
- 1 tài khoản (`User`) nắm giữ một hoặc nhiều phân công vai trò (`UserRole`) => Mối quan hệ giữa `User` và `UserRole` là `1-n`: Mối quan hệ hợp thành.
- 1 vai trò hệ thống (`SystemRole`) được gán trong nhiều bản ghi phân vai (`UserRole`) => Mối quan hệ giữa `SystemRole` và `UserRole` là `1-n`: Mối quan hệ kết hợp.
- 1 vai trò hệ thống (`SystemRole`) cấu hình nhiều quyền mặc định (`RolePermission`) => Mối quan hệ giữa `SystemRole` và `RolePermission` là `1-n`: Mối quan hệ hợp thành.
- 1 mã quyền (`Permission`) xuất hiện trong nhiều cấu hình quyền vai trò (`RolePermission`) => Mối quan hệ giữa `Permission` và `RolePermission` là `1-n`: Mối quan hệ kết hợp.
- 1 mã quyền (`Permission`) được ánh xạ vào nhiều quy tắc quyền theo miền phòng ban (`DomainPermission`) => Mối quan hệ giữa `Permission` và `DomainPermission` là `1-n`: Mối quan hệ kết hợp.
- 1 tài khoản (`User`) sở hữu nhiều bản ghi quyền hiệu lực (`PermissionGrant`) => Mối quan hệ giữa `User` và `PermissionGrant` là `1-n`: Mối quan hệ hợp thành.
- 1 mã quyền (`Permission`) được cấp phát trong nhiều bản ghi quyền hiệu lực (`PermissionGrant`) => Mối quan hệ giữa `Permission` và `PermissionGrant` là `1-n`: Mối quan hệ kết hợp.
- 1 chi nhánh (`Branch`) có thể giới hạn phạm vi cho nhiều quyền hiệu lực (`PermissionGrant`) => Mối quan hệ giữa `Branch` và `PermissionGrant` là `0..1-n`: Mối quan hệ kết hợp.
- 1 phòng ban (`Department`) có thể giới hạn phạm vi cho nhiều quyền hiệu lực (`PermissionGrant`) => Mối quan hệ giữa `Department` và `PermissionGrant` là `0..1-n`: Mối quan hệ kết hợp.

**Cụm 2: Lịch làm việc, Ca kíp và Ngày lễ**

- 1 phòng ban (`Department`) đặt định biên nhân sự cho nhiều ca (`DepartmentShiftCapacity`) => Mối quan hệ giữa `Department` và `DepartmentShiftCapacity` là `1-n`: Mối quan hệ hợp thành.
- 1 khung ca (`Shift`) được cấu hình định biên trong nhiều phòng ban (`DepartmentShiftCapacity`) => Mối quan hệ giữa `Shift` và `DepartmentShiftCapacity` là `1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) có nhiều lịch phân công ca làm việc (`UserShiftSchedule`) theo ngày => Mối quan hệ giữa `User` và `UserShiftSchedule` là `1-n`: Mối quan hệ kết hợp.
- 1 khung ca (`Shift`) được áp dụng cho nhiều lịch phân công ca (`UserShiftSchedule`) => Mối quan hệ giữa `Shift` và `UserShiftSchedule` là `1-n`: Mối quan hệ kết hợp.
- 1 phòng ban (`Department`) ghi nhận nhiều lịch phân ca (`UserShiftSchedule`) trong phạm vi quản lý => Mối quan hệ giữa `Department` và `UserShiftSchedule` là `1-n`: Mối quan hệ kết hợp.
- 1 văn bản quy chế (`Policy`) có thể làm căn cứ ban hành nhiều ngoại lệ lịch nghỉ lễ / làm bù (`CalendarException`) => Mối quan hệ giữa `Policy` và `CalendarException` là `0..1-n`: Mối quan hệ kết hợp.

**Cụm 3: Chấm công và Bảng công kỳ**

- 1 nhân sự (`User`) thực hiện nhiều bản ghi tổng hợp chấm công theo ca (`Attendance`) => Mối quan hệ giữa `User` và `Attendance` là `1-n`: Mối quan hệ kết hợp.
- 1 khung ca (`Shift`) có thể áp dụng cho nhiều bản ghi tổng hợp chấm công (`Attendance`) => Mối quan hệ giữa `Shift` và `Attendance` là `0..1-n`: Mối quan hệ kết hợp.
- 1 bản ghi chấm công (`Attendance`) ghi nhận nhiều lượt quẹt vào/ra chi tiết (`AttendanceLog`) => Mối quan hệ giữa `Attendance` và `AttendanceLog` là `1-n`: Mối quan hệ hợp thành.
- 1 chi nhánh (`Branch`) có thể xác định địa điểm quẹt của nhiều nhật ký chấm công (`AttendanceLog`) => Mối quan hệ giữa `Branch` và `AttendanceLog` là `0..1-n`: Mối quan hệ kết hợp.
- 1 kỳ bảng công (`TimesheetPeriod`) gồm nhiều biên bản xác nhận theo phòng ban (`TimesheetDeptConfirmation`) => Mối quan hệ giữa `TimesheetPeriod` và `TimesheetDeptConfirmation` là `1-n`: Mối quan hệ hợp thành.
- 1 kỳ bảng công (`TimesheetPeriod`) tổng hợp nhiều dòng bảng công cá nhân (`TimesheetLine`) => Mối quan hệ giữa `TimesheetPeriod` và `TimesheetLine` là `1-n`: Mối quan hệ hợp thành.
- 1 phòng ban (`Department`) có nhiều biên bản xác nhận công qua các kỳ (`TimesheetDeptConfirmation`) => Mối quan hệ giữa `Department` và `TimesheetDeptConfirmation` là `1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) có nhiều dòng tổng hợp công qua các kỳ (`TimesheetLine`) => Mối quan hệ giữa `User` và `TimesheetLine` là `1-n`: Mối quan hệ kết hợp.
- 1 phòng ban (`Department`) được chụp lịch sử đơn vị trên nhiều dòng bảng công (`TimesheetLine`) => Mối quan hệ giữa `Department` và `TimesheetLine` là `1-n`: Mối quan hệ kết hợp.

**Cụm 4: Đơn từ, Phê duyệt và Quỹ phép năm**

- 1 nhân sự (`User`) sở hữu nhiều kỳ quỹ phép năm (`AnnualLeavePeriod`) => Mối quan hệ giữa `User` và `AnnualLeavePeriod` là `1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) gửi nhiều đơn từ hành chính (`EmployeeRequest`) => Mối quan hệ giữa `User` và `EmployeeRequest` là `1-n`: Mối quan hệ kết hợp.
- 1 loại nghỉ phép (`LeaveType`) có thể phân loại chế độ cho nhiều đơn nghỉ phép (`EmployeeRequest`) => Mối quan hệ giữa `LeaveType` và `EmployeeRequest` là `0..1-n`: Mối quan hệ kết hợp.
- 1 bản ghi chấm công (`Attendance`) có thể là đối tượng đối chiếu của nhiều đơn giải trình / tăng ca (`EmployeeRequest`) => Mối quan hệ giữa `Attendance` và `EmployeeRequest` là `0..1-n`: Mối quan hệ kết hợp.
- 1 đơn từ (`EmployeeRequest`) phân bổ chi tiết nhiều ngày nghỉ (`LeaveRequestDay`) => Mối quan hệ giữa `EmployeeRequest` và `LeaveRequestDay` là `1-n`: Mối quan hệ hợp thành.
- 1 quỹ phép năm (`AnnualLeavePeriod`) có thể được khấu trừ thông qua nhiều chi tiết ngày nghỉ (`LeaveRequestDay`) => Mối quan hệ giữa `AnnualLeavePeriod` và `LeaveRequestDay` là `0..1-n`: Mối quan hệ kết hợp.
- 1 đơn từ (`EmployeeRequest`) ghi nhận nhiều lượt quyết định phê duyệt (`ApprovalDecision`) => Mối quan hệ giữa `EmployeeRequest` và `ApprovalDecision` là `1-n`: Mối quan hệ hợp thành.
- 1 người duyệt (`User`) thực hiện nhiều quyết định phê duyệt (`ApprovalDecision`) => Mối quan hệ giữa `User` và `ApprovalDecision` là `1-n`: Mối quan hệ kết hợp.

**Cụm 5: Tiền lương, Bảo hiểm, Tạm ứng và Lệnh chi**

- 1 chi nhánh (`Branch`) có thể gắn với nhiều quy tắc lương vùng (`CompensationRule`) => Mối quan hệ giữa `Branch` và `CompensationRule` là `0..1-n`: Mối quan hệ kết hợp.
- 1 vai trò hệ thống (`SystemRole`) có thể được áp dụng nhiều quy tắc khung lương và phụ cấp cố định (`CompensationRule`) => Mối quan hệ giữa `SystemRole` và `CompensationRule` là `0..1-n`: Mối quan hệ kết hợp.
- 1 văn bản quy chế (`Policy`) có thể là nguồn ban hành của nhiều quy tắc đãi ngộ (`CompensationRule`) => Mối quan hệ giữa `Policy` và `CompensationRule` là `0..1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) có thể có nhiều tờ khai tham gia bảo hiểm (`InsuranceEnrollment`) theo giai đoạn => Mối quan hệ giữa `User` và `InsuranceEnrollment` là `1-n`: Mối quan hệ kết hợp.
- 1 kỳ bảng công (`TimesheetPeriod`) cung cấp dữ liệu ngày công cho một hoặc nhiều đợt tính lương (`PayrollRun`) => Mối quan hệ giữa `TimesheetPeriod` và `PayrollRun` là `1-n`: Mối quan hệ kết hợp.
- 1 đợt tính lương chính thức (`PayrollRun`) có thể làm kỳ gốc cho các đợt điều chỉnh sau (`PayrollRun`) => Mối quan hệ giữa `PayrollRun` và `PayrollRun` là `0..1-n`: Mối quan hệ kết hợp.
- 1 đợt tính lương (`PayrollRun`) chứa nhiều phiếu lương chi tiết (`PayrollLine`) => Mối quan hệ giữa `PayrollRun` và `PayrollLine` là `1-n`: Mối quan hệ hợp thành.
- 1 nhân sự (`User`) nhận nhiều phiếu lương (`PayrollLine`) qua các kỳ => Mối quan hệ giữa `User` và `PayrollLine` là `1-n`: Mối quan hệ kết hợp.
- 1 phiên bản lương hợp đồng (`ContractSalaryVersion`) cấp căn cứ lương cho nhiều phiếu lương (`PayrollLine`) => Mối quan hệ giữa `ContractSalaryVersion` và `PayrollLine` là `1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) gửi nhiều đơn đề nghị tạm ứng lương (`SalaryAdvance`) => Mối quan hệ giữa `User` và `SalaryAdvance` là `1-n`: Mối quan hệ kết hợp.
- 1 quy tắc đãi ngộ (`CompensationRule`) giới hạn hạn mức cho nhiều đơn tạm ứng (`SalaryAdvance`) => Mối quan hệ giữa `CompensationRule` và `SalaryAdvance` là `1-n`: Mối quan hệ kết hợp.
- 1 đợt tính lương (`PayrollRun`) có thể phát sinh một hoặc nhiều lệnh chi ngân hàng (`BankDisbursementOrder`) => Mối quan hệ giữa `PayrollRun` và `BankDisbursementOrder` là `0..1-n`: Mối quan hệ kết hợp.
- 1 lệnh chi ngân hàng (`BankDisbursementOrder`) gồm nhiều khoản chi chi tiết (`DisbursementItem`) => Mối quan hệ giữa `BankDisbursementOrder` và `DisbursementItem` là `1-n`: Mối quan hệ hợp thành.
- 1 nhân sự (`User`) là người thụ hưởng của nhiều khoản chi ngân hàng (`DisbursementItem`) => Mối quan hệ giữa `User` và `DisbursementItem` là `1-n`: Mối quan hệ kết hợp.
- 1 phiếu lương (`PayrollLine`) có thể được tất toán thông qua nhiều khoản chi (`DisbursementItem`) => Mối quan hệ giữa `PayrollLine` và `DisbursementItem` là `0..1-n`: Mối quan hệ kết hợp.
- 1 đơn tạm ứng (`SalaryAdvance`) có thể được giải ngân thông qua nhiều khoản chi (`DisbursementItem`) => Mối quan hệ giữa `SalaryAdvance` và `DisbursementItem` là `0..1-n`: Mối quan hệ kết hợp.

**Cụm 6: Quy chế nội bộ và Trợ lý ảo Chatbot**

- 1 phòng ban (`Department`) có thể giới hạn phạm vi đọc của nhiều văn bản quy chế (`Policy`) => Mối quan hệ giữa `Department` và `Policy` là `0..1-n`: Mối quan hệ kết hợp.
- 1 mã quyền (`Permission`) có thể làm điều kiện xem cho nhiều văn bản quy chế (`Policy`) => Mối quan hệ giữa `Permission` và `Policy` là `0..1-n`: Mối quan hệ kết hợp.
- 1 nhân sự (`User`) soạn thảo nhiều văn bản quy chế (`Policy`) => Mối quan hệ giữa `User` và `Policy` là `1-n`: Mối quan hệ kết hợp.
- 1 văn bản quy chế (`Policy`) được phân mảnh thành nhiều đoạn tri thức (`PolicyKnowledgeChunk`) => Mối quan hệ giữa `Policy` và `PolicyKnowledgeChunk` là `1-n`: Mối quan hệ hợp thành.
- 1 đoạn tri thức mới (`PolicyKnowledgeChunk`) có thể thay thế cho đoạn tri thức phiên bản cũ (`PolicyKnowledgeChunk`) => Mối quan hệ giữa `PolicyKnowledgeChunk` và `PolicyKnowledgeChunk` là `0..1-n`: Mối quan hệ kết hợp.
- 1 người dùng (`User`) sở hữu nhiều phiên hội thoại với Trợ lý ảo (`ChatConversation`) => Mối quan hệ giữa `User` và `ChatConversation` là `1-n`: Mối quan hệ hợp thành.
- 1 phiên hội thoại (`ChatConversation`) gồm nhiều lượt hỏi – đáp (`ChatTurn`) => Mối quan hệ giữa `ChatConversation` và `ChatTurn` là `1-n`: Mối quan hệ hợp thành.
- 1 người dùng (`User`) khởi tạo nhiều tác vụ tạo đơn tự động (`ChatbotActionJob`) => Mối quan hệ giữa `User` và `ChatbotActionJob` là `1-n`: Mối quan hệ kết hợp.
- Nhiều tác vụ tạo đơn (`ChatbotActionJob`) sau khi hoàn tất có thể tạo ra tối đa 1 đơn từ kết quả (`EmployeeRequest`) => Mối quan hệ giữa `ChatbotActionJob` và `EmployeeRequest` là `n-0..1`: Mối quan hệ kết hợp.

**Cụm 7: Cấu hình hệ thống và Nhật ký kiểm toán**

- 1 người dùng (`User`) có thể thực hiện nhiều thao tác nhạy cảm được ghi vào nhật ký kiểm toán (`AuditLog`) => Mối quan hệ giữa `User` và `AuditLog` là `0..1-n`: Mối quan hệ kết hợp.

#### d) Biểu đồ lớp

Tổng hợp 39 lớp thực thể và 65 mối quan hệ trên, biểu đồ lớp tổng thể của toàn hệ thống được thể hiện tại `Hình 2.9`.

*(Chèn **Hình 2.9: Biểu đồ lớp hệ thống** từ tệp PlantUML [hinh-2-9-bieu-do-lop-tong-the.puml](../diagrams/class/hinh-2-9-bieu-do-lop-tong-the.puml))*

> *Ghi chú xem chi tiết theo phân hệ:* Để phóng to từng cụm nghiệp vụ phục vụ đọc bản in khổ A4, có thể tham chiếu bộ 7 sơ đồ chi tiết theo phân hệ tại thư mục [diagrams/class/theo-cum/](../diagrams/class/theo-cum/).

---

### 2.2.2. Xây dựng cơ sở dữ liệu

#### a) Lược đồ cơ sở dữ liệu

Ánh xạ trực tiếp 1–1 từ 39 lớp thực thể ở Mục 2.2.1 sang mô hình cơ sở dữ liệu quan hệ trên MySQL 8 (Engine `InnoDB`, bộ mã `utf8mb4`), lược đồ cơ sở dữ liệu tổng thể toàn hệ thống gồm 39 bảng và 84 liên kết khóa ngoại được thể hiện tại `Hình 2.10`.

*(Chèn **Hình 2.10: Lược đồ cơ sở dữ liệu hệ thống** từ tệp PlantUML [hinh-2-10-luoc-do-csdl-tong-the.puml](../diagrams/erd/hinh-2-10-luoc-do-csdl-tong-the.puml))*

> *Ghi chú xem chi tiết theo phân hệ:* Có thể tham chiếu 7 lược đồ ERD tách phóng theo từng cụm nghiệp vụ tại thư mục [diagrams/erd/theo-cum/](../diagrams/erd/theo-cum/).

#### b) Đặc tả chi tiết các bảng dữ liệu

Dưới đây là đặc tả chi tiết toàn bộ **39 bảng dữ liệu** của hệ thống (`Bảng 2.15` đến `Bảng 2.53`) sắp xếp theo 7 phân hệ nghiệp vụ:

##### Cụm 1: Tổ chức, Nhân sự và Phân quyền (Bảng 2.15 – Bảng 2.25)

**Bảng 2.15: Đặc tả bảng `branches` (Chi nhánh)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính chi nhánh |
| `branch_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã chi nhánh duy nhất |
| `branch_name` | `VARCHAR(255)` | `NOT NULL` | Tên chi nhánh / trụ sở |
| `address` | `VARCHAR(500)` | `NULL` | Địa chỉ chi nhánh |
| `latitude` | `DOUBLE` | `NULL` | Vĩ độ điểm chấm công |
| `longitude` | `DOUBLE` | `NULL` | Kinh độ điểm chấm công |
| `radius_meters` | `DOUBLE` | `NULL` | Bán kính cho phép chấm công (mét) |
| `accuracy_tolerance_meters` | `DOUBLE` | `NULL` | Sai số định vị cho phép |
| `allowed_ip_ranges` | `VARCHAR(500)` | `NULL` | Dải địa chỉ mạng nội bộ hợp lệ |
| `wifi_ssid` | `VARCHAR(255)` | `NULL` | Tên mạng Wi-Fi chi nhánh |
| `verification_mode` | `VARCHAR(30)` | `NULL` | Chế độ xác minh vị trí chấm công |
| `is_headquarters` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu trụ sở chính |
| `manager_id` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc / người phụ trách chi nhánh |
| `parent_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh cấp cha |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hoạt động |

**Bảng 2.16: Đặc tả bảng `departments` (Phòng ban)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính phòng ban |
| `department_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã phòng ban duy nhất |
| `department_name` | `VARCHAR(255)` | `NOT NULL` | Tên phòng ban |
| `domain` | `ENUM('GENERAL','HR','PAYROLL','TECH','BUSINESS')` | `NOT NULL` | Miền nhiệm vụ chuyên môn của phòng ban |
| `description` | `VARCHAR(500)` | `NULL` | Mô tả chức năng phòng ban |
| `branch_id` | `BIGINT` | `NOT NULL, FK -> branches(id)` | Chi nhánh trực thuộc |
| `manager_id` | `BIGINT` | `FK -> users(id), NULL` | Trưởng phòng phụ trách |
| `parent_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban cấp cha |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hoạt động |

**Bảng 2.17: Đặc tả bảng `job_titles` (Chức danh)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính chức danh |
| `title_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã chức danh |
| `title_name` | `VARCHAR(255)` | `NOT NULL` | Tên chức danh |
| `level` | `INT` | `NOT NULL, DEFAULT 0` | Thứ bậc hiển thị danh mục *(không dùng làm thứ bậc phê duyệt runtime)* |
| `default_role` | `VARCHAR(50)` | `NULL` | Mã vai trò gợi ý hiển thị trên biểu mẫu |
| `description` | `VARCHAR(500)` | `NULL` | Mô tả chức danh |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái sử dụng |

**Bảng 2.18: Đặc tả bảng `users` (Người dùng / Nhân viên)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính nhân viên |
| `employee_code` | `VARCHAR(50)` | `UK, NULL` | Mã nhân viên |
| `full_name` | `VARCHAR(255)` | `NOT NULL` | Họ và tên |
| `email` | `VARCHAR(255)` | `NOT NULL, UK` | Thư điện tử công vụ dùng đăng nhập |
| `password` | `VARCHAR(255)` | `NOT NULL` | Mật khẩu đã băm |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái tài khoản (`ACTIVE`, `LOCKED`, `RESIGNED`) |
| `must_change_password` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Bắt buộc đổi mật khẩu ở lần đăng nhập đầu |
| `face_encoding` | `TEXT` | `NULL` | Véc-tơ đặc trưng khuôn mặt (128/512 chiều) đã duyệt |
| `avatar_path` | `VARCHAR(500)` | `NULL` | Đường dẫn ảnh khuôn mặt đối soát |
| `phone_number` | `VARCHAR(30)` | `NULL` | Số điện thoại liên hệ cá nhân |
| `personal_email` | `VARCHAR(255)` | `NULL` | Thư điện tử cá nhân nhận thông báo khôi phục |
| `citizen_id` | `VARCHAR(30)` | `NULL` | Số định danh công dân |
| `gender` | `VARCHAR(20)` | `NULL` | Giới tính |
| `bank_account_number` | `VARCHAR(50)` | `NULL` | Số tài khoản ngân hàng nhận lương |
| `bank_account_name` | `VARCHAR(255)` | `NULL` | Tên chủ tài khoản |
| `bank_name` | `VARCHAR(255)` | `NULL` | Tên ngân hàng theo danh mục ngân hàng Việt Nam |
| `bank_bin` | `VARCHAR(20)` | `NULL` | Mã định danh liên ngân hàng |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh công tác |
| `department_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban trực thuộc |
| `job_title_id` | `BIGINT` | `FK -> job_titles(id), NULL` | Chức danh nhân sự |

> *Ghi chú tách bạch dữ liệu tài khoản và tiền lương:* Toàn bộ 4 cột tài chính di sản (`base_salary`, `insurance_salary`, `responsibility_allowance`, `other_allowance`) đã được loại bỏ khỏi `users`. Lương cơ sở và căn cứ bảo hiểm cá nhân lấy từ nguồn sự thật duy nhất `contract_salary_versions` (bảng 2.19), còn khung lương và phụ cấp cố định theo vai trò hệ thống lấy từ bảng `compensation_rules` (Bảng 2.40).
>
> *Ghi chú giữ đồng thời `branch_id` và `department_id` trên `users`:* Nhân sự từ cấp Trưởng phòng trở xuống bắt buộc thuộc một phòng ban thuộc cùng chi nhánh (`department_id` không rỗng); riêng Giám đốc Chi nhánh và Tổng Giám đốc không thuộc phòng ban tác nghiệp cụ thể (`department_id` có thể `NULL`) nên cần giữ `branch_id` trực tiếp trên `users` để xác định chi nhánh công tác và phạm vi điều hành. Trên Biểu đồ lớp `Biểu đồ lớp hệ thống (Hình 2.9)`, `managerId` được giữ làm thuộc tính của `Branch` và `Department` để tránh vẽ dây song song với quan hệ nhân sự thuộc đơn vị.

**Bảng 2.19: Đặc tả bảng `contract_salary_versions` (Phiên bản lương hợp đồng)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính phiên bản lương |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, version_number)` | Nhân viên được điều chỉnh lương |
| `version_number` | `INT` | `NOT NULL` | Số thứ tự phiên bản lương |
| `base_salary` | `DECIMAL(15,2)` | `NOT NULL` | Mức lương cơ bản mới |
| `insurance_salary` | `DECIMAL(15,2)` | `NULL` | Mức lương căn cứ đóng bảo hiểm theo hợp đồng |
| `allowance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Mức phụ cấp hợp đồng |
| `status` | `VARCHAR(24)` | `NOT NULL` | Trạng thái đề xuất (`PENDING`, `ACTIVE`, `REJECTED`, `SUPERSEDED`) |
| `effective_date` | `DATE` | `NOT NULL` | Ngày bắt đầu áp dụng mức lương |
| `decision_reference` | `VARCHAR(255)` | `NULL` | Số hiệu quyết định nhân sự |
| `proposed_by` | `BIGINT` | `FK -> users(id), NULL` | Người đề xuất *(miền Nhân sự)* |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Người phê duyệt *(Giám đốc)* |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm phê duyệt |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo bản ghi |

**Bảng 2.20: Đặc tả bảng `system_roles` (Vai trò hệ thống)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính vai trò |
| `role_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã vai trò (`ROLE_EMPLOYEE`, `ROLE_INTERN`, `ROLE_MANAGER`, `ROLE_DIRECTOR`, `ROLE_EXECUTIVE`, `ROLE_ADMIN`) |
| `role_name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị tiếng Việt |
| `description` | `VARCHAR(500)` | `NULL` | Mô tả trách nhiệm vai trò |
| `is_system_default` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu vai trò lõi không được xóa |

**Bảng 2.21: Đặc tả bảng `permissions` (Danh mục quyền)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quyền |
| `code` | `VARCHAR(100)` | `NOT NULL, UK` | Mã quyền chuẩn `phân_hệ:hành_động` |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên mô tả quyền |
| `module` | `VARCHAR(50)` | `NOT NULL` | Phân hệ nghiệp vụ tương ứng |
| `description` | `VARCHAR(500)` | `NULL` | Diễn giải phạm vi tác vụ |

**Bảng 2.22: Đặc tả bảng `user_roles` (Gán vai trò người dùng)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `user_id` | `BIGINT` | `PK, FK -> users(id)` | Mã nhân viên |
| `role_id` | `BIGINT` | `PK, FK -> system_roles(id)` | Mã vai trò hệ thống |
| `level` | `INT` | `NOT NULL, DEFAULT 0` | Cấp bậc vai trò phục vụ thứ bậc phê duyệt (0: Nhân viên/TTS, 1: Trưởng phòng/GĐ chi nhánh, 2: Tổng Giám đốc) |

**Bảng 2.23: Đặc tả bảng `role_permissions` (Quyền & phạm vi mặc định của vai trò)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `role_id` | `BIGINT` | `PK, FK -> system_roles(id)` | Mã vai trò |
| `permission_id` | `BIGINT` | `PK, FK -> permissions(id)` | Mã quyền |
| `scope_type` | `ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY')` | `NOT NULL` | Phạm vi dữ liệu mặc định khi cấp quyền từ vai trò |

**Bảng 2.24: Đặc tả bảng `domain_permissions` (Quyền chuyên môn theo miền phòng ban)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi ánh xạ miền |
| `domain` | `ENUM('GENERAL','HR','PAYROLL','TECH','BUSINESS')` | `NOT NULL, UK(domain, permission_id)` | Miền nhiệm vụ phòng ban |
| `permission_id` | `BIGINT` | `NOT NULL, FK -> permissions(id), UK(domain, permission_id)` | Mã quyền chuyên môn được cấp cho nhân sự thuộc miền |
| `scope_type` | `ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY')` | `NOT NULL` | Phạm vi mặc định của quyền theo miền |
| `description` | `VARCHAR(255)` | `NULL` | Ghi chú mục đích cấp quyền |

**Bảng 2.25: Đặc tả bảng `permission_grants` (Quyền hiệu lực runtime)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quyền hiệu lực |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK` | Nhân viên được cấp quyền |
| `permission_id` | `BIGINT` | `NOT NULL, FK -> permissions(id), UK` | Mã quyền được cấp |
| `source_type` | `ENUM('ROLE','DOMAIN','DIRECT')` | `NOT NULL, UK` | Nguồn phát sinh quyền *(Vai trò / Miền / Cấp trực tiếp)* |
| `scope_type` | `ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY')` | `NOT NULL` | Cấp độ phạm vi dữ liệu |
| `scope_key` | `VARCHAR(64)` | `NOT NULL, UK` | Khóa chuẩn hóa chống trùng (`SELF`, `COMPANY`, `DEPT:{id}`, `BRANCH:{id}`) |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh giới hạn *(khi phạm vi là chi nhánh)* |
| `department_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban giới hạn *(khi phạm vi là phòng/cây đơn vị)* |
| `status` | `ENUM('ACTIVE','REVOKED','EXPIRED','SUSPENDED')` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hiệu lực |
| `valid_from` | `DATETIME` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Mốc bắt đầu hiệu lực |
| `valid_to` | `DATETIME` | `NULL` | Mốc hết hạn *(NULL nếu vô thời hạn)* |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm cấp phát |

##### Cụm 2: Lịch làm việc, Ca kíp và Ngày lễ (Bảng 2.26 – Bảng 2.29)

**Bảng 2.26: Đặc tả bảng `shifts` (Khung giờ ca làm việc)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính khung ca |
| `shift_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã khung ca duy nhất |
| `shift_name` | `VARCHAR(255)` | `NOT NULL` | Tên khung ca làm việc |
| `start_time` | `TIME` | `NOT NULL` | Giờ bắt đầu ca |
| `end_time` | `TIME` | `NOT NULL` | Giờ kết thúc ca |
| `break_start_time` | `TIME` | `NULL` | Giờ bắt đầu nghỉ giữa ca |
| `break_end_time` | `TIME` | `NULL` | Giờ kết thúc nghỉ giữa ca |
| `break_duration_minutes` | `INT` | `NULL` | Tổng thời lượng nghỉ giữa ca (phút) |
| `is_overnight` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu ca làm qua nửa đêm |
| `night_allowance_percent` | `DOUBLE` | `NULL` | Tỷ lệ phụ cấp ca đêm (%) |
| `is_split_shift` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu ca gãy |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái sử dụng khung ca |

**Bảng 2.27: Đặc tả bảng `department_shift_capacities` (Định biên phòng ban theo ca)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi định biên |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id), UK(department_id, shift_id)` | Phòng ban đặt định biên |
| `shift_id` | `BIGINT` | `NOT NULL, FK -> shifts(id), UK(department_id, shift_id)` | Khung ca được giới hạn nhân sự |
| `max_slots` | `INT` | `NOT NULL, DEFAULT 0` | Số lượng nhân sự tối đa trong ca *(0 là không giới hạn)* |

**Bảng 2.28: Đặc tả bảng `user_shift_schedules` (Lịch phân công ca làm việc)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lịch phân ca |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, schedule_date, shift_id)` | Nhân viên được phân ca |
| `shift_id` | `BIGINT` | `NOT NULL, FK -> shifts(id), UK(user_id, schedule_date, shift_id)` | Khung ca làm việc |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id)` | Phòng ban chụp tại thời điểm phân ca để kiểm định biên |
| `schedule_date` | `DATE` | `NOT NULL, UK(user_id, schedule_date, shift_id)` | Ngày làm việc |
| `note` | `VARCHAR(500)` | `NULL` | Ghi chú phân công *(ví dụ lịch làm bù)* |
| `assigned_by` | `BIGINT` | `FK -> users(id), NULL` | Người lập lịch phân công |

**Bảng 2.29: Đặc tả bảng `calendar_exceptions` (Lịch ngày nghỉ lễ và ngày làm bù)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính ngày ngoại lệ |
| `title` | `VARCHAR(255)` | `NOT NULL` | Tên dịp nghỉ lễ hoặc lý do làm bù / nghỉ bù |
| `day_type` | `ENUM('PUBLIC_HOLIDAY','COMPENSATORY_OFF','COMPENSATORY_WORKDAY')` | `NOT NULL` | Loại ngày ngoại lệ *(Nghỉ lễ / Nghỉ bù / Làm bù)* |
| `start_date` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực |
| `end_date` | `DATE` | `NOT NULL` | Ngày kết thúc hiệu lực |
| `total_days` | `INT` | `NOT NULL, DEFAULT 1` | Tổng số ngày trong đợt |
| `pay_multiplier` | `DECIMAL(5,2)` | `NOT NULL, DEFAULT 1.00` | Hệ số hưởng lương áp dụng cho ngày ngoại lệ |
| `is_recurring_yearly` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu lặp lại cố định hàng năm |
| `description` | `VARCHAR(500)` | `NULL` | Diễn giải chi tiết |
| `source_policy_id` | `BIGINT` | `FK -> policies(id), NULL` | Văn bản thông báo nguồn *(NULL nếu cấu hình thủ công)* |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hiệu lực |

##### Cụm 3: Chấm công và Bảng công kỳ (Bảng 2.30 – Bảng 2.34)

**Bảng 2.30: Đặc tả bảng `attendances` (Tổng hợp chấm công theo ca)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi chấm công ca |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, work_date, shift_id)` | Nhân viên thực hiện chấm công |
| `shift_id` | `BIGINT` | `FK -> shifts(id), UK(user_id, work_date, shift_id), NULL` | Ca làm việc được chấm công |
| `work_date` | `DATE` | `NOT NULL, UK(user_id, work_date, shift_id)` | Ngày làm việc |
| `check_in_time` | `DATETIME` | `NULL` | Thời điểm điểm danh vào ca đầu tiên |
| `check_out_time` | `DATETIME` | `NULL` | Thời điểm điểm danh ra ca sau cùng |
| `status` | `ENUM('PRESENT','LATE','EARLY_LEAVE','ABSENT','PENDING_REMOTE','REMOTE_APPROVED','REMOTE_REJECTED')` | `NOT NULL` | Trạng thái tổng hợp của ca làm việc |
| `worked_minutes` | `INT` | `NULL` | Tổng số phút làm việc thực tế |
| `overtime_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Số phút tăng ca được ghi nhận |
| `night_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Số phút làm việc trong khung giờ ca đêm |
| `note` | `VARCHAR(500)` | `NULL` | Lý do chấm công từ xa hoặc ghi chú chốt ra ca thủ công |

**Bảng 2.31: Đặc tả bảng `attendance_logs` (Nhật ký lượt chấm công)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lượt quẹt chấm công |
| `attendance_id` | `BIGINT` | `NOT NULL, FK -> attendances(id)` | Bản ghi chấm công ca sở hữu lượt quẹt |
| `event_type` | `ENUM('CHECK_IN','CHECK_OUT')` | `NOT NULL` | Loại lượt chấm công *(Vào ca / Ra ca)* |
| `event_time` | `DATETIME` | `NOT NULL` | Thời điểm hệ thống ghi nhận lượt quẹt |
| `verify_method` | `ENUM('FACE_GPS','FACE_IP','REMOTE','MANUAL')` | `NOT NULL` | Phương thức ghi nhận lượt quẹt *(Khuôn mặt + GPS / Mạng nội bộ / Từ xa / Chốt hộ)* |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh nơi ghi nhận quẹt *(NULL nếu `REMOTE` hoặc `MANUAL`)* |
| `latitude` | `DOUBLE` | `NULL` | Vĩ độ thực tế lúc quẹt |
| `longitude` | `DOUBLE` | `NULL` | Kinh độ thực tế lúc quẹt |
| `ip_address` | `VARCHAR(45)` | `NULL` | Địa chỉ IP thực tế của thiết bị |
| `snapshot_path` | `VARCHAR(500)` | `NULL` | Đường dẫn ảnh khuôn mặt đối soát lưu trên kho đối tượng |

**Bảng 2.32: Đặc tả bảng `timesheet_periods` (Kỳ bảng công tháng)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính kỳ bảng công |
| `year` | `INT` | `NOT NULL, UK(year, month)` | Năm của kỳ bảng công |
| `month` | `INT` | `NOT NULL, UK(year, month)` | Tháng của kỳ bảng công |
| `current_revision` | `INT` | `NOT NULL, DEFAULT 1` | Số hiệu phiên bản bảng công hiện hành |
| `status` | `ENUM('OPEN','LOCKED','REOPENED_FOR_ADJUSTMENT')` | `NOT NULL, DEFAULT 'OPEN'` | Trạng thái kỳ công |
| `content_hash` | `VARCHAR(64)` | `NULL` | Mã băm SHA-256 kiểm chứng toàn vẹn số liệu khi khóa |
| `locked_at` | `DATETIME` | `NULL` | Thời điểm khóa kỳ công |
| `locked_by` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự miền Nhân sự thực hiện khóa kỳ |
| `reopen_reason` | `VARCHAR(500)` | `NULL` | Lý do mở điều chỉnh kỳ công sau khóa |

**Bảng 2.33: Đặc tả bảng `timesheet_dept_confirmations` (Xác nhận bảng công phòng ban)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính phiếu xác nhận phòng ban |
| `period_id` | `BIGINT` | `NOT NULL, FK -> timesheet_periods(id), UK(period_id, revision_number, department_id)` | Kỳ bảng công tương ứng |
| `revision_number` | `INT` | `NOT NULL, UK(period_id, revision_number, department_id)` | Phiên bản bảng công được xác nhận |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id), UK(period_id, revision_number, department_id)` | Phòng ban xác nhận |
| `status` | `ENUM('DRAFT','CONFIRMED','REJECTED_BY_HR')` | `NOT NULL, DEFAULT 'DRAFT'` | Trạng thái xác nhận phòng ban |
| `confirmed_by` | `BIGINT` | `FK -> users(id), NULL` | Trưởng phòng thực hiện xác nhận |
| `confirmed_at` | `DATETIME` | `NULL` | Thời điểm xác nhận |
| `note` | `VARCHAR(500)` | `NULL` | Ghi chú xác nhận hoặc lý do Nhân sự trả lại |

**Bảng 2.34: Đặc tả bảng `timesheet_lines` (Dòng tổng hợp bảng công kỳ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính dòng bảng công |
| `period_id` | `BIGINT` | `NOT NULL, FK -> timesheet_periods(id), UK(period_id, revision_number, user_id)` | Kỳ bảng công |
| `revision_number` | `INT` | `NOT NULL, UK(period_id, revision_number, user_id)` | Phiên bản tổng hợp công |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(period_id, revision_number, user_id)` | Nhân viên |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id)` | Phòng ban tại kỳ bảng công |
| `nominal_workdays` | `INT` | `NOT NULL` | Số ngày công chuẩn của tháng theo lịch làm việc |
| `standard_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ công chuẩn theo phân ca |
| `actual_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ làm việc thực tế |
| `paid_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ được hưởng lương *(gồm công làm + phép hưởng lương + lễ)* |
| `unpaid_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ không hưởng lương |
| `unpaid_leave_workdays` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày làm việc không hưởng lương *(phục vụ xét ngưỡng đóng bảo hiểm 14 ngày)* |
| `leave_days` | `DECIMAL(5,2)` | `NOT NULL, DEFAULT 0.00` | Tổng số ngày nghỉ phép đã duyệt trong kỳ |
| `overtime_hours` | `DECIMAL(10,2)` | `NOT NULL, DEFAULT 0.00` | Tổng số giờ làm thêm đã đối soát |
| `late_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Tổng số phút đi muộn |
| `early_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Tổng số phút về sớm |

##### Cụm 4: Đơn từ, Phê duyệt và Quỹ phép năm (Bảng 2.35 – Bảng 2.39)

**Bảng 2.35: Đặc tả bảng `leave_types` (Danh mục loại nghỉ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính loại nghỉ |
| `type_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã loại nghỉ duy nhất |
| `type_name` | `VARCHAR(255)` | `NOT NULL` | Tên loại nghỉ tiếng Việt |
| `is_paid` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Có hưởng lương từ doanh nghiệp hay không |
| `salary_rate` | `DECIMAL(5,2)` | `NOT NULL, DEFAULT 1.00` | Tỷ lệ hưởng lương áp dụng |
| `deduct_annual_leave` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Có trừ vào quỹ phép năm hay không |
| `requires_attachment` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Bắt buộc đính kèm minh chứng hay không |
| `max_days_allowed` | `INT` | `NULL` | Số ngày tối đa cho mỗi lần nộp *(NULL nếu không giới hạn cứng)* |
| `approval_tiers` | `INT` | `NOT NULL, DEFAULT 1` | Số cấp phê duyệt yêu cầu |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái sử dụng |

**Bảng 2.36: Đặc tả bảng `annual_leave_periods` (Kỳ quỹ phép năm)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính kỳ phép năm |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, leave_year)` | Nhân viên sở hữu quỹ phép |
| `leave_year` | `INT` | `NOT NULL, UK(user_id, leave_year)` | Năm áp dụng quỹ phép |
| `granted_days` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày phép được cấp trong năm |
| `carryover_days` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày phép chuyển từ năm trước |
| `adjustment_days` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày điều chỉnh tăng/giảm có căn cứ |
| `entitlement_basis` | `VARCHAR(100)` | `NULL` | Căn cứ định mức thâm niên (12/14/16 ngày) |
| `certified_by` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự miền Nhân sự xác nhận định mức |
| `certified_at` | `DATETIME` | `NULL` | Thời điểm xác nhận |
| `source_note` | `VARCHAR(500)` | `NULL` | Ghi chú căn cứ cấp hoặc điều chỉnh phép |

**Bảng 2.37: Đặc tả bảng `employee_requests` (Đơn từ hợp nhất)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính đơn từ |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên gửi đơn |
| `request_type` | `ENUM('LEAVE','OVERTIME','ATTENDANCE_CORRECTION','SHIFT_CHANGE','LATE_INTAKE')` | `NOT NULL` | Loại đơn từ |
| `leave_type_id` | `BIGINT` | `FK -> leave_types(id), NULL` | Loại nghỉ áp dụng *(khi là đơn nghỉ phép)* |
| `attendance_id` | `BIGINT` | `FK -> attendances(id), NULL` | Bản ghi chấm công cần giải trình *(khi là đơn giải trình)* |
| `start_date` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực đơn |
| `end_date` | `DATE` | `NOT NULL` | Ngày kết thúc hiệu lực đơn |
| `reason` | `VARCHAR(500)` | `NOT NULL` | Lý do đề nghị của nhân viên |
| `attachment_path` | `VARCHAR(500)` | `NULL` | Đường dẫn tệp minh chứng đính kèm |
| `is_post_payroll` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu đơn bổ sung sau khi kỳ công/lương đã khóa |
| `payload_json` | `JSON` | `NULL` | Thuộc tính mở rộng đặc thù theo `request_type` |
| `status` | `ENUM('PENDING_PEER','PENDING','APPROVED','REJECTED','CANCELLED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái xử lý đơn |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo đơn |
| `updated_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | Thời điểm cập nhật gần nhất |

**Bảng 2.38: Đặc tả bảng `leave_request_days` (Phân bổ chi tiết từng ngày nghỉ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính chi tiết ngày nghỉ |
| `request_id` | `BIGINT` | `NOT NULL, FK -> employee_requests(id), UK(request_id, leave_date)` | Đơn nghỉ phép gốc |
| `leave_date` | `DATE` | `NOT NULL, UK(request_id, leave_date)` | Ngày nghỉ cụ thể |
| `annual_leave_period_id` | `BIGINT` | `FK -> annual_leave_periods(id), NULL` | Kỳ quỹ phép năm bị khấu trừ *(nếu có)* |
| `pay_type` | `ENUM('PAID_ANNUAL','PAID_STATUTORY','SOCIAL_INSURANCE','UNPAID_EXCESS','UNPAID_FULL')` | `NOT NULL` | Chế độ hưởng công/lương của ngày nghỉ |
| `counts_against_period` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Cờ xác định ngày này có trừ vào số dư phép năm hay không |

**Bảng 2.39: Đặc tả bảng `approval_decisions` (Lịch sử quyết định phê duyệt)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quyết định duyệt |
| `request_id` | `BIGINT` | `NOT NULL, FK -> employee_requests(id)` | Đơn từ được xét duyệt |
| `approver_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Người thực hiện phê duyệt / từ chối |
| `decision` | `ENUM('APPROVED','REJECTED')` | `NOT NULL` | Kết quả quyết định |
| `reason` | `VARCHAR(500)` | `NULL` | Ghi chú hoặc lý do từ chối |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm ra quyết định |

##### Cụm 5: Tiền lương, Bảo hiểm, Tạm ứng và Lệnh chi (Bảng 2.40 – Bảng 2.46)

**Bảng 2.40: Đặc tả bảng `compensation_rules` (Quy tắc chính sách đãi ngộ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quy tắc chế độ |
| `rule_type` | `ENUM('ALLOWANCE','INSURANCE_RATE','REGIONAL_MIN_WAGE','OVERTIME_RATE','SALARY_ADVANCE_LIMIT')` | `NOT NULL` | Nhóm quy tắc đãi ngộ |
| `rule_name` | `VARCHAR(255)` | `NOT NULL` | Tên quy tắc hiển thị |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh áp dụng *(với lương tối thiểu vùng)* |
| `role_id` | `BIGINT` | `FK -> system_roles(id), NULL` | Vai trò hệ thống áp dụng *(với khung lương & phụ cấp cố định)* |
| `role_level` | `INT` | `NULL` | Cấp bậc vai trò áp dụng *(0, 1, 2)* |
| `domain` | `ENUM('ALL','GENERAL','HR','PAYROLL','TECH','BUSINESS')` | `NULL` | Miền nghiệp vụ áp dụng *(hoặc `ALL` cho toàn công ty)* |
| `source_policy_id` | `BIGINT` | `FK -> policies(id), NULL` | Văn bản quy chế nguồn liên kết |
| `effective_from` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực |
| `effective_to` | `DATE` | `NULL` | Ngày hết hiệu lực *(NULL nếu đang hiệu lực)* |
| `decision_reference` | `VARCHAR(255)` | `NOT NULL` | Số quyết định công ty hoặc văn bản pháp luật |
| `rule_payload` | `JSON` | `NOT NULL` | Tham số định lượng *(mức tiền, tỷ lệ %, hệ số ngày/đêm, trần tạm ứng)* |
| `status` | `ENUM('DRAFT','APPROVED','EXPIRED','REJECTED')` | `NOT NULL, DEFAULT 'DRAFT'` | Trạng thái phê duyệt quy tắc |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc phê duyệt |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm phê duyệt |

**Bảng 2.41: Đặc tả bảng `insurance_enrollments` (Hồ sơ tham gia & khai báo bảo hiểm)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính hồ sơ bảo hiểm |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên |
| `contract_type` | `ENUM('INDEFINITE','FIXED_TERM','PROBATION','SHORT_TERM','RETIREE','FOREIGN')` | `NOT NULL` | Loại hợp đồng lao động |
| `nationality` | `VARCHAR(50)` | `NOT NULL, DEFAULT 'VN'` | Quốc tịch *(xác định nghĩa vụ BHTN)* |
| `is_retired` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu người đang hưởng lương hưu |
| `participates_bhxh` | `BOOLEAN` | `NOT NULL` | Tham gia Bảo hiểm xã hội |
| `participates_bhyt` | `BOOLEAN` | `NOT NULL` | Tham gia Bảo hiểm y tế |
| `participates_bhtn` | `BOOLEAN` | `NOT NULL` | Tham gia Bảo hiểm thất nghiệp |
| `insurance_basis_override` | `DECIMAL(15,2)` | `NULL` | Căn cứ đóng điều chỉnh theo tờ khai tháng |
| `declaration_year` | `INT` | `NULL` | Năm tờ khai biến động bảo hiểm |
| `declaration_month` | `INT` | `NULL` | Tháng tờ khai biến động bảo hiểm |
| `effective_from` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực |
| `effective_to` | `DATE` | `NULL` | Ngày kết thúc |
| `decision_reference` | `VARCHAR(255)` | `NULL` | Số văn bản / phụ lục kê khai |
| `status` | `ENUM('PENDING','ACTIVE','INACTIVE','REJECTED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái hồ sơ |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc duyệt tờ khai |

**Bảng 2.42: Đặc tả bảng `payroll_runs` (Đợt tính lương & điều chỉnh)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính đợt tính lương |
| `timesheet_period_id` | `BIGINT` | `NOT NULL, FK -> timesheet_periods(id), UK(timesheet_period_id, run_type, run_no)` | Kỳ bảng công nguồn |
| `timesheet_revision_number` | `INT` | `NOT NULL` | Phiên bản bảng công đã khóa dùng để tính |
| `run_type` | `ENUM('REGULAR','ADJUSTMENT')` | `NOT NULL, UK(timesheet_period_id, run_type, run_no)` | Loại đợt (*Lương kỳ chính* / *Điều chỉnh sau kỳ*) |
| `run_no` | `INT` | `NOT NULL, UK(timesheet_period_id, run_type, run_no)` | Số thứ tự đợt tính |
| `base_run_id` | `BIGINT` | `FK -> payroll_runs(id), NULL` | Đợt lương gốc đối chiếu *(khi là đợt điều chỉnh)* |
| `state` | `ENUM('CALCULATED','VERIFIED','HR_CONFIRMED','APPROVED','PAID','REJECTED','INVALIDATED')` | `NOT NULL` | Trạng thái phê duyệt 4 vòng và thanh toán |
| `content_hash` | `VARCHAR(64)` | `NULL` | Mã băm SHA-256 niêm phong toàn bộ dòng lương |
| `maker_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Kế toán lập và tính lương |
| `checker_id` | `BIGINT` | `FK -> users(id), NULL` | Kế toán kiểm tra chéo độc lập |
| `hr_confirmer_id` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự xác nhận vòng Nhân sự |
| `approver_id` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc phê duyệt chi trả |
| `verified_at` | `DATETIME` | `NULL` | Thời điểm kiểm tra chéo |
| `hr_confirmed_at` | `DATETIME` | `NULL` | Thời điểm Nhân sự xác nhận |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm Giám đốc phê duyệt |
| `rejection_reason` | `VARCHAR(500)` | `NULL` | Lý do trả lại nếu bị từ chối |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm khởi tạo đợt |

**Bảng 2.43: Đặc tả bảng `payroll_lines` (Phiếu lương chi tiết nhân viên)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính dòng phiếu lương |
| `payroll_run_id` | `BIGINT` | `NOT NULL, FK -> payroll_runs(id), UK(payroll_run_id, user_id)` | Đợt tính lương |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(payroll_run_id, user_id)` | Nhân viên |
| `salary_version_id` | `BIGINT` | `NOT NULL, FK -> contract_salary_versions(id)` | Phiên bản lương hợp đồng làm căn cứ tính |
| `base_salary` | `DECIMAL(15,2)` | `NOT NULL` | Lương cơ bản tính theo ngày công hưởng lương |
| `allowance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Tổng phụ cấp áp dụng |
| `ot_salary` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Lương làm thêm giờ |
| `insurance_basis` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Mức lương căn cứ đóng bảo hiểm |
| `employee_insurance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Bảo hiểm phần người lao động đóng |
| `employer_insurance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Bảo hiểm phần doanh nghiệp đóng |
| `personal_income_tax` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Thuế thu nhập cá nhân khấu trừ |
| `deductions` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Các khoản khấu trừ khác |
| `advance_amount` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Khoản tạm ứng đã giải ngân được trừ vào kỳ lương |
| `net_salary` | `DECIMAL(15,2)` | `NOT NULL` | Lương thực nhận cuối cùng |
| `delta_amount` | `DECIMAL(15,2)` | `NULL` | Số tiền chênh lệch phải trả thêm (`>0`) hoặc thu hồi (`<0`) ở đợt điều chỉnh |
| `currency` | `VARCHAR(10)` | `NOT NULL, DEFAULT 'VND'` | Đơn vị tiền tệ |
| `policy_input_sha256` | `VARCHAR(64)` | `NOT NULL` | Mã băm chuỗi chính sách – công – hợp đồng đầu vào |

**Bảng 2.44: Đặc tả bảng `salary_advances` (Đề nghị tạm ứng lương)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính đơn tạm ứng |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên đề nghị tạm ứng |
| `year` | `INT` | `NOT NULL` | Năm tạm ứng |
| `month` | `INT` | `NOT NULL` | Tháng kỳ lương khấu trừ |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền đề nghị tạm ứng |
| `rule_id` | `BIGINT` | `NOT NULL, FK -> compensation_rules(id)` | Chính sách hạn mức tạm ứng hiệu lực lúc nộp/duyệt |
| `reason` | `VARCHAR(500)` | `NOT NULL` | Lý do tạm ứng |
| `status` | `ENUM('PENDING','APPROVED','REJECTED','DISBURSED','DEDUCTED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái xử lý & khấu trừ |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự Tiền lương duyệt tạm ứng |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm duyệt |
| `rejection_reason` | `VARCHAR(500)` | `NULL` | Lý do từ chối nếu không đạt |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo đề nghị |

**Bảng 2.45: Đặc tả bảng `bank_disbursement_orders` (Lệnh chi ngân hàng hợp nhất)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lệnh chi |
| `order_code` | `VARCHAR(64)` | `NOT NULL, UK` | Mã lệnh chi duy nhất |
| `order_type` | `ENUM('PAYROLL','SALARY_ADVANCE','ADJUSTMENT')` | `NOT NULL` | Loại lệnh chi |
| `payroll_run_id` | `BIGINT` | `FK -> payroll_runs(id), NULL` | Đợt tính lương/điều chỉnh nguồn *(NULL nếu chi đợt tạm ứng)* |
| `bank_provider` | `VARCHAR(50)` | `NOT NULL` | Ngân hàng / cổng chi trả |
| `total_amount` | `DECIMAL(15,2)` | `NOT NULL` | Tổng số tiền của lệnh chi |
| `total_recipients` | `INT` | `NOT NULL` | Tổng số người nhận / khoản xử lý |
| `payload_hash` | `VARCHAR(64)` | `NOT NULL` | Mã băm SHA-256 nội dung lệnh |
| `digital_signature` | `TEXT` | `NULL` | Chữ ký số điện tử của Giám đốc |
| `created_by` | `BIGINT` | `NOT NULL, FK -> users(id)` | Kế toán lập lệnh chi |
| `signed_by` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc ký duyệt lệnh chi |
| `signed_at` | `DATETIME` | `NULL` | Thời điểm ký duyệt |
| `status` | `ENUM('DRAFT','SIGNED','EXPORTED','PARTIALLY_PAID','PAID','FAILED')` | `NOT NULL, DEFAULT 'DRAFT'` | Trạng thái lệnh chi |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm lập lệnh |

**Bảng 2.46: Đặc tả bảng `disbursement_items` (Chi tiết khoản chi / thu hồi & bằng chứng đối soát)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính khoản thanh toán |
| `order_id` | `BIGINT` | `NOT NULL, FK -> bank_disbursement_orders(id)` | Lệnh chi cha |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên thụ hưởng hoặc hoàn trả |
| `payroll_line_id` | `BIGINT` | `FK -> payroll_lines(id), NULL` | Phiếu lương nguồn *(lương kỳ / điều chỉnh)* |
| `salary_advance_id` | `BIGINT` | `FK -> salary_advances(id), NULL` | Đề nghị tạm ứng nguồn |
| `direction` | `ENUM('PAY','RECOVER')` | `NOT NULL, DEFAULT 'PAY'` | Chiều dòng tiền (*Chi trả* / *Thu hồi chênh lệch âm*) |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền giao dịch *(trị tuyệt đối)* |
| `currency` | `VARCHAR(10)` | `NOT NULL, DEFAULT 'VND'` | Loại tiền tệ |
| `recipient_name` | `VARCHAR(255)` | `NOT NULL` | Họ tên người thụ hưởng chụp tại lúc lập lệnh |
| `recipient_account_name` | `VARCHAR(255)` | `NOT NULL` | Tên chủ tài khoản chụp cố định |
| `recipient_bank_name` | `VARCHAR(255)` | `NOT NULL` | Tên ngân hàng chụp cố định |
| `recipient_account_last4` | `VARCHAR(4)` | `NOT NULL` | 4 số cuối tài khoản phục vụ đối soát hiển thị |
| `recipient_account_hash` | `VARCHAR(64)` | `NOT NULL` | Mã băm số tài khoản đối chiếu phản hồi ngân hàng |
| `attempt_no` | `INT` | `NOT NULL, DEFAULT 1` | Lần thử gửi / đối soát |
| `status` | `ENUM('PENDING','SUCCESS','FAILED','VERIFIED_RECOVERY')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái thanh toán / thu hồi |
| `bank_transaction_id` | `VARCHAR(100)` | `NULL` | Mã giao dịch ngân hàng trả về |
| `bank_event_id` | `VARCHAR(100)` | `UK, NULL` | Mã sự kiện duy nhất chống ghi trùng phản hồi |
| `evidence_reference` | `VARCHAR(255)` | `NULL` | Số chứng từ ngân hàng hoặc biên lai thu hồi |
| `evidence_payload_hash` | `VARCHAR(64)` | `NULL` | Mã băm chứng từ đã ký xác thực |
| `failure_reason` | `VARCHAR(500)` | `NULL` | Lý do thất bại nếu ngân hàng từ chối |
| `reconciled_by` | `BIGINT` | `FK -> users(id), NULL` | Kế toán xác minh đối soát *(bốn mắt với thu hồi)* |
| `reconciled_at` | `DATETIME` | `NULL` | Thời điểm hoàn tất đối soát |

##### Cụm 6: Quy chế nội bộ và Trợ lý ảo Chatbot (Bảng 2.47 – Bảng 2.51)

**Bảng 2.47: Đặc tả bảng `policies` (Danh mục quy chế nội bộ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính văn bản quy chế |
| `title` | `VARCHAR(255)` | `NOT NULL` | Tiêu đề văn bản quy chế |
| `category` | `VARCHAR(100)` | `NOT NULL` | Nhóm chuyên đề *(Chấm công, Tiền lương, Nghỉ phép...)* |
| `summary` | `VARCHAR(500)` | `NULL` | Tóm tắt ngắn |
| `content` | `TEXT` | `NOT NULL` | Nội dung văn bản quy chế |
| `attachment_url` | `VARCHAR(500)` | `NULL` | Đường dẫn tệp văn bản gốc đính kèm |
| `attachment_name` | `VARCHAR(255)` | `NULL` | Tên tệp gốc |
| `file_type` | `VARCHAR(50)` | `NULL` | Định dạng tệp |
| `visibility` | `ENUM('PUBLIC','PRIVATE')` | `NOT NULL, DEFAULT 'PUBLIC'` | Chế độ hiển thị công khai nội bộ hay giới hạn quyền |
| `required_permission_id` | `BIGINT` | `FK -> permissions(id), NULL` | Quyền yêu cầu khi `visibility = 'PRIVATE'` |
| `department_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban áp dụng riêng *(nếu có)* |
| `effective_from` | `DATE` | `NOT NULL` | Ngày bắt đầu có hiệu lực |
| `effective_to` | `DATE` | `NULL` | Ngày hết hiệu lực |
| `is_active` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Trạng thái còn hiệu lực |
| `created_by` | `BIGINT` | `NOT NULL, FK -> users(id)` | Người soạn thảo *(miền Nhân sự)* |
| `updated_by` | `BIGINT` | `FK -> users(id), NULL` | Người cập nhật gần nhất |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm ban hành |

**Bảng 2.48: Đặc tả bảng `policy_knowledge_chunks` (Lát cắt tri thức quy chế)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lát cắt tri thức |
| `policy_id` | `BIGINT` | `NOT NULL, FK -> policies(id)` | Văn bản quy chế gốc |
| `section_code` | `VARCHAR(100)` | `NULL` | Ký hiệu điều/khoản |
| `title` | `VARCHAR(255)` | `NULL` | Tiêu đề mục điều khoản |
| `chunk_content` | `TEXT` | `NOT NULL` | Nội dung văn bản của lát cắt |
| `content_hash` | `VARCHAR(64)` | `NOT NULL` | Mã băm nội dung chống nạp trùng |
| `embedding_provider` | `VARCHAR(50)` | `NOT NULL` | Tên mô hình nhúng véc-tơ |
| `embedding_dimension` | `INT` | `NOT NULL` | Số chiều véc-tơ nhúng |
| `embedding_vector` | `MEDIUMBLOB` | `NULL` | Dữ liệu nhị phân véc-tơ ngữ nghĩa |
| `token_estimate` | `INT` | `NOT NULL, DEFAULT 0` | Số lượng token ước lượng |
| `lifecycle_stage` | `ENUM('ACTIVE','STAGING','ARCHIVED')` | `NOT NULL, DEFAULT 'ACTIVE'` | Giai đoạn vòng đời lát cắt |
| `cluster_namespace` | `VARCHAR(100)` | `NULL` | Cụm chuyên đề phục vụ thay thế vi mô |
| `is_active` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Cờ cho phép truy vấn tìm kiếm |
| `superseded_by_chunk_id` | `BIGINT` | `FK -> policy_knowledge_chunks(id), NULL` | Lát cắt mới thay thế lát cắt cũ cùng chuyên đề |

**Bảng 2.49: Đặc tả bảng `chat_conversations` (Phiên hội thoại Trợ lý ảo)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `VARCHAR(64)` | `PK` | Mã định danh phiên hội thoại |
| `owner_user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Chủ sở hữu phiên trò chuyện |
| `focus_json` | `JSON` | `NULL` | Trạng thái đồ thị ngữ cảnh và đối tượng trọng tâm |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm mở phiên |
| `updated_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | Thời điểm tương tác cuối |

**Bảng 2.50: Đặc tả bảng `chat_turns` (Lượt hỏi đáp hội thoại)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lượt hội thoại |
| `conversation_id` | `VARCHAR(64)` | `NOT NULL, FK -> chat_conversations(id)` | Phiên hội thoại cha |
| `user_message` | `TEXT` | `NOT NULL` | Nội dung câu hỏi của nhân viên |
| `bot_reply` | `TEXT` | `NOT NULL` | Câu trả lời tổng hợp của Trợ lý ảo |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm phát sinh lượt hỏi |

**Bảng 2.51: Đặc tả bảng `chatbot_action_jobs` (Hàng đợi tác vụ nền Trợ lý ảo)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính tác vụ nền |
| `tracking_id` | `VARCHAR(64)` | `NOT NULL, UK` | Khóa duy nhất chống thực thi trùng lặp |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên khởi tạo tác vụ |
| `action_type` | `VARCHAR(64)` | `NOT NULL` | Loại tác vụ tạo đơn |
| `payload` | `JSON` | `NOT NULL` | Tham số bản nháp đơn đã xác nhận |
| `status` | `ENUM('PENDING','AWAITING_PEER','PROCESSING','COMPLETED','FAILED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái xử lý tác vụ |
| `result_request_id` | `BIGINT` | `FK -> employee_requests(id), NULL` | Đơn từ kết quả được tạo thành công |
| `error_message` | `VARCHAR(500)` | `NULL` | Thông báo lỗi nếu thực thi thất bại |
| `retry_count` | `INT` | `NOT NULL, DEFAULT 0` | Số lần đã thử lại |
| `max_retries` | `INT` | `NOT NULL, DEFAULT 3` | Số lần thử lại tối đa |
| `next_retry_at` | `DATETIME` | `NULL` | Thời điểm thử lại kế tiếp |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo tác vụ |

##### Cụm 7: Cấu hình hệ thống và Nhật ký kiểm toán (Bảng 2.52 – Bảng 2.53)

**Bảng 2.52: Đặc tả bảng `system_metadata` (Tham số cấu hình hệ thống)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính tham số cấu hình |
| `config_group` | `VARCHAR(50)` | `NOT NULL` | Nhóm cấu hình *(Nhận diện khuôn mặt, Ngân hàng, Danh mục...)* |
| `config_key` | `VARCHAR(100)` | `NOT NULL, UK` | Mã khóa tham số duy nhất |
| `config_name` | `VARCHAR(255)` | `NOT NULL` | Tên tham số hiển thị |
| `config_value` | `TEXT` | `NOT NULL` | Giá trị cấu hình hiện hành |
| `data_type` | `VARCHAR(30)` | `NOT NULL` | Kiểu dữ liệu (`NUMBER`, `BOOLEAN`, `STRING`, `JSON`) |
| `description` | `VARCHAR(500)` | `NULL` | Diễn giải phạm vi ảnh hưởng và giá trị mặc định an toàn |
| `is_system` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu tham số lõi hệ thống |
| `updated_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | Thời điểm cập nhật gần nhất |

**Bảng 2.53: Đặc tả bảng `audit_logs` (Nhật ký kiểm toán)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi kiểm toán |
| `action` | `VARCHAR(100)` | `NOT NULL` | Hành động thực hiện |
| `entity_name` | `VARCHAR(100)` | `NOT NULL` | Tên thực thể hoặc bảng bị tác động |
| `entity_id` | `BIGINT` | `NULL` | Mã định danh bản ghi bị tác động |
| `performed_by_user_id` | `BIGINT` | `FK -> users(id), NULL` | Khóa ngoại trỏ tới người thực hiện *(NULL nếu tác vụ hệ thống)* |
| `performed_by_label` | `VARCHAR(255)` | `NOT NULL` | Nhãn tài khoản chụp tại thời điểm ghi log |
| `old_values` | `JSON` | `NULL` | Dữ liệu trạng thái trước thay đổi *(tuyệt đối không lưu mật khẩu hay dữ liệu khuôn mặt)* |
| `new_values` | `JSON` | `NULL` | Dữ liệu trạng thái sau thay đổi |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm ghi nhận bất biến |

##### Quy tắc toàn vẹn dữ liệu trọng tâm toàn hệ thống

1. **Ràng buộc phân tách tài khoản và thu nhập:** Mọi mức lương hợp đồng và căn cứ đóng bảo hiểm đều được quản lý theo phiên bản hiệu lực tại `contract_salary_versions`, tuyệt đối không lưu trực tiếp lên bảng hồ sơ nhân sự `users`.
2. **Ràng buộc đồng thời khi phân ca và khóa bảng công:** Trước khi ghi nhận phân ca (`user_shift_schedules`), hệ thống khóa hàng định biên phòng ban (`department_shift_capacities`) để không vượt định mức; mọi chỉnh sửa chấm công, duyệt đơn hoặc chạy lại lương đều bị chặn khi `timesheet_periods.status` là `LOCKED`.
3. **Chuỗi dấu vết chấm công và duyệt công – lương đa cấp:** Dữ liệu quẹt khuôn mặt thô nằm tách tại `attendance_logs` và tổng hợp vào `attendances`; bảng công kỳ chỉ hợp lệ để tính lương sau khi đủ xác nhận phòng ban (`timesheet_dept_confirmations`); đợt tính lương đi qua quy trình kiểm soát 4 bước (`CALCULATED` → `VERIFIED` → `HR_CONFIRMED` → `APPROVED`) kèm băm kiểm toàn vẹn dữ liệu `content_hash`.
4. **Hợp nhất đơn từ và kiểm soát quỹ phép năm:** Năm nhóm đơn hành chính dùng chung bảng `employee_requests` kèm khóa chống trùng đơn cùng loại trong một ngày; quỹ phép năm (`annual_leave_periods`) theo dõi tách biệt theo từng năm dương lịch và khóa bi quan khi phát sinh trừ hoặc hoàn phép qua `leave_request_days`.
5. **Bất biến chứng từ ngân hàng và tác vụ Trợ lý ảo:** Khoản chi tại `disbursement_items` lưu bản chụp số tài khoản thụ hưởng tại thời điểm lập lệnh để không bị sai lệch nếu nhân viên đổi ngân hàng sau này; tác vụ Trợ lý ảo (`chatbot_action_jobs`) chỉ được tạo đơn hợp lệ trong `employee_requests` khi đã qua bước xác nhận rõ ràng của người dùng.

---

### 2.2.3. Ma trận truy vết chéo giữa Use Case, Lớp thực thể và Cơ sở dữ liệu

Ma trận dưới đây đối soát 14 nhóm chức năng / Use Case đã đặc tả ở Mục 2.1 với tập lớp thực thể (`Hình 2.9`) và các bảng CSDL MySQL 8 tương ứng (`Hình 2.10`), bảo đảm mọi dữ liệu vào/ra đều có nơi lưu trữ và xử lý khép kín:

| Mã YC | Use Case liên quan (`Mục 2.1`) | Lớp thực thể tham gia (`Hình 2.9`) | Bảng CSDL lưu trữ (`Hình 2.10`) | Dữ liệu kiểm chứng trọng tâm |
| :---: | :--- | :--- | :--- | :--- |
| `FR-01` | **UC-01:** Xác thực tài khoản | `User`, `UserRole`, `SystemRole`, `PermissionGrant`, `Permission`, `AuditLog` | `users`, `user_roles`, `system_roles`, `permission_grants`, `permissions`, `audit_logs` | Tài khoản, mật khẩu băm, trạng thái khóa, quyền hiệu lực, dấu vết đăng nhập |
| `FR-02` | **UC-02:** Điểm danh khuôn mặt | `UserShiftSchedule`, `Shift`, `Attendance`, `AttendanceLog`, `Branch`, `User` | `user_shift_schedules`, `shifts`, `attendances`, `attendance_logs`, `branches`, `users` | Lịch ca trong ngày, lượt quẹt, ảnh đối soát, vĩ độ – kinh độ – khoảng cách, cờ tăng ca ngoài giờ |
| `FR-03` | **UC-03:** Gửi và theo dõi đơn từ cá nhân | `EmployeeRequest`, `LeaveType`, `LeaveRequestDay`, `AnnualLeavePeriod`, `UserShiftSchedule`, `Shift`, `CalendarException`, `Attendance`, `ChatbotActionJob` | `employee_requests`, `leave_types`, `leave_request_days`, `annual_leave_periods`, `user_shift_schedules`, `shifts`, `calendar_exceptions`, `attendances`, `chatbot_action_jobs` | Loại đơn, chi tiết ngày nghỉ trừ phép, ca đổi đề xuất, nhật ký chấm công đối chiếu, mã tác vụ chatbot |
| `FR-04` | **UC-04:** Tra cứu cá nhân, phiếu lương & hỏi đáp Trợ lý ảo | `User`, `Branch`, `Department`, `JobTitle`, `UserShiftSchedule`, `Shift`, `CalendarException`, `Attendance`, `AnnualLeavePeriod`, `TimesheetLine`, `PayrollLine`, `PayrollRun`, `InsuranceEnrollment`, `SalaryAdvance`, `Policy`, `PolicyKnowledgeChunk`, `ChatConversation`, `ChatTurn`, `ChatbotActionJob` | `users`, `branches`, `departments`, `job_titles`, `user_shift_schedules`, `shifts`, `calendar_exceptions`, `attendances`, `annual_leave_periods`, `timesheet_lines`, `payroll_lines`, `payroll_runs`, `insurance_enrollments`, `salary_advances`, `policies`, `policy_knowledge_chunks`, `chat_conversations`, `chat_turns`, `chatbot_action_jobs` | Hồ sơ – ngân hàng, đăng ký khuôn mặt, ca làm, quỹ phép, bảng công, phiếu lương, quy chế & lịch sử hỏi đáp Trợ lý ảo |
| `FR-05` | **UC-05:** Phân công ca & phê duyệt đơn phòng ban | `UserShiftSchedule`, `DepartmentShiftCapacity`, `Shift`, `CalendarException`, `EmployeeRequest`, `ApprovalDecision`, `AnnualLeavePeriod`, `LeaveRequestDay` | `user_shift_schedules`, `department_shift_capacities`, `shifts`, `calendar_exceptions`, `employee_requests`, `approval_decisions`, `annual_leave_periods`, `leave_request_days` | Lịch phân ca kèm định biên ca, quyết định duyệt/từ chối và biến động quỹ phép |
| `FR-06` | **UC-06:** Quản lý công & xác nhận bảng công | `TimesheetPeriod`, `TimesheetDeptConfirmation`, `TimesheetLine`, `Attendance`, `Department`, `AuditLog` | `timesheet_periods`, `timesheet_dept_confirmations`, `timesheet_lines`, `attendances`, `departments`, `audit_logs` | Trạng thái xác nhận công phòng ban theo kỳ, tổng hợp công tháng và dấu vết mở khóa |
| `FR-07` | **UC-07:** Nghiệp vụ nhân sự tổng hợp | `User`, `Department`, `JobTitle`, `ContractSalaryVersion`, `PermissionGrant`, `Shift`, `DepartmentShiftCapacity`, `CalendarException`, `LeaveType`, `AnnualLeavePeriod`, `Policy`, `PolicyKnowledgeChunk`, `AuditLog` | `users`, `departments`, `job_titles`, `contract_salary_versions`, `permission_grants`, `shifts`, `department_shift_capacities`, `calendar_exceptions`, `leave_types`, `annual_leave_periods`, `policies`, `policy_knowledge_chunks`, `audit_logs` | Hồ sơ nhân sự mới, duyệt sinh trắc học, đề xuất lương HĐ, ca – lễ, quỹ phép và tri thức quy chế |
| `FR-08` | **UC-08:** Chốt kỳ bảng công & xác nhận bảng lương | `TimesheetPeriod`, `TimesheetDeptConfirmation`, `TimesheetLine`, `PayrollRun`, `PayrollLine`, `AuditLog` | `timesheet_periods`, `timesheet_dept_confirmations`, `timesheet_lines`, `payroll_runs`, `payroll_lines`, `audit_logs` | Khóa kỳ công (`LOCKED`), đối soát công – lương vòng Nhân sự (`HR_CONFIRMED`) và băm dữ liệu |
| `FR-09` | **UC-09:** Tính lương, điều chỉnh, bảo hiểm & tạm ứng | `CompensationRule`, `SystemRole`, `Policy`, `InsuranceEnrollment`, `PayrollRun`, `PayrollLine`, `SalaryAdvance`, `ContractSalaryVersion`, `TimesheetLine`, `EmployeeRequest` | `compensation_rules`, `system_roles`, `policies`, `insurance_enrollments`, `payroll_runs`, `payroll_lines`, `salary_advances`, `contract_salary_versions`, `timesheet_lines`, `employee_requests` | Công thức đãi ngộ theo vai trò/miền, quy chế nguồn, tỷ lệ bảo hiểm, kết quả tính lương, kiểm tra chéo, tạm ứng và đợt điều chỉnh |
| `FR-10` | **UC-10:** Quản lý chi trả & đối soát ngân hàng | `BankDisbursementOrder`, `DisbursementItem`, `PayrollLine`, `SalaryAdvance`, `AuditLog` | `bank_disbursement_orders`, `disbursement_items`, `payroll_lines`, `salary_advances`, `audit_logs` | Lệnh chi tổng hợp, bản chụp tài khoản thụ hưởng, mã giao dịch ngân hàng và thu hồi chi sai |
| `FR-11` | **UC-11:** Phê duyệt bảng lương & ký lệnh chi | `PayrollRun`, `BankDisbursementOrder`, `DisbursementItem`, `AuditLog` | `payroll_runs`, `bank_disbursement_orders`, `disbursement_items`, `audit_logs` | Quyết định duyệt bảng lương (`APPROVED`), chữ ký số trên lệnh chi và dấu vết ký duyệt |
| `FR-12` | **UC-12:** Giám đốc duyệt chính sách, lương HĐ & đơn vượt cấp | `ContractSalaryVersion`, `Branch`, `Department`, `PermissionGrant`, `EmployeeRequest`, `ApprovalDecision`, `CompensationRule`, `InsuranceEnrollment`, `AuditLog` | `contract_salary_versions`, `branches`, `departments`, `permission_grants`, `employee_requests`, `approval_decisions`, `compensation_rules`, `insurance_enrollments`, `audit_logs` | Phê duyệt nâng lương HĐ, quy tắc đãi ngộ, tờ khai bảo hiểm và đơn từ vượt cấp |
| `FR-13` | **UC-13:** Quản trị tổ chức, tài khoản & phân quyền | `Branch`, `Department`, `JobTitle`, `User`, `SystemRole`, `RolePermission`, `UserRole`, `DomainPermission`, `Permission`, `PermissionGrant`, `AuditLog` | `branches`, `departments`, `job_titles`, `users`, `system_roles`, `role_permissions`, `user_roles`, `domain_permissions`, `permissions`, `permission_grants`, `audit_logs` | Tọa độ – bán kính chấm công chi nhánh, cây phòng ban, vai trò và quyền hiệu lực |
| `FR-14` | **UC-14:** Cấu hình hệ thống & nhật ký kiểm toán | `SystemMetadata`, `AuditLog` | `system_metadata`, `audit_logs` | Ngưỡng nhận diện khuôn mặt, cấu hình mặc định và truy xuất nhật ký kiểm toán |
