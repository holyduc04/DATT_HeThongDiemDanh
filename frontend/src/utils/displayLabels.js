const ROLE_LABELS = {
  ROLE_ADMIN: 'Quản trị viên IT',
  ROLE_HR_OFFICER: 'Chuyên viên Nhân sự (HR)',
  ROLE_PAYROLL_OFFICER: 'Kế toán Tiền lương (Payroll)',
  ROLE_HR_PAYROLL: 'Kế toán Tiền lương (Payroll)',
  ROLE_EXECUTIVE: 'Ban Giám Đốc',
  ROLE_DIRECTOR: 'Giám đốc',
  ROLE_LINE_MANAGER: 'Trưởng phòng ban',
  ROLE_MANAGER: 'Trưởng phòng',
  ROLE_SPECIALIST: 'Chuyên viên',
  ROLE_STAFF: 'Nhân viên',
  ROLE_EMPLOYEE: 'Nhân viên',
  ROLE_INTERN: 'Thực tập sinh',
};

const DEPARTMENT_DOMAIN_LABELS = {
  GENERAL: 'Điều hành chung',
  HR: 'Quản trị nhân sự',
  PAYROLL: 'Tiền lương và phúc lợi',
  BUSINESS: 'Kinh doanh và vận hành',
  TECH: 'Kỹ thuật và công nghệ',
};
const ALLOWANCE_DOMAIN_LABELS = { ALL: 'Toàn công ty', ...DEPARTMENT_DOMAIN_LABELS };

const POLICY_DOCUMENT_TYPE_LABELS = {
  POLICY: 'Quy chế & Nội quy',
  ANNOUNCEMENT: 'Thông báo',
};

const POLICY_VISIBILITY_LABELS = {
  PUBLIC: 'Công khai',
  PRIVATE: 'Giới hạn quyền xem',
};

const POLICY_CATEGORY_LABELS = {
  'CHẤM CÔNG': 'Chấm công và thời gian làm việc',
  'NGHỈ PHÉP': 'Nghỉ phép và chế độ nghỉ',
  'TIỀN LƯƠNG': 'Tiền lương và phúc lợi',
  'VĂN HÓA DOANH NGHIỆP': 'Văn hóa và tác phong doanh nghiệp',
  'QUY CHẾ CHUNG': 'Quy chế chung',
  'CHẾ TÀI & XỬ PHẠT': 'Chế tài và xử phạt',
  'LÀM THÊM GIỜ (OT)': 'Làm thêm giờ',
  'NỘI QUY CHUNG': 'Nội quy chung',
  LICH_NGHI_LE: 'Lịch nghỉ lễ / Tết',
  DOI_LICH_LAM: 'Đổi lịch làm (Làm bù / Hoán đổi)',
  NHAN_SU_TO_CHUC: 'Nhân sự & Tổ chức',
  SU_KIEN_NOI_BO: 'Văn hóa & Sự kiện nội bộ',
  THONG_BAO_CHUNG: 'Thông báo chung',
};

const AUTHORIZATION_SCOPE_LABELS = {
  SCOPE_SELF: 'Chính người dùng',
  SCOPE_DEPT_DIRECT: 'Phòng ban trực tiếp',
  SCOPE_UNIT_TREE: 'Đơn vị và cấp dưới',
  SCOPE_ASSIGNED_BRANCH: 'Chi nhánh được phân công',
  SCOPE_TENANT: 'Toàn công ty',
};

const PERMISSION_LABELS = {
  'attendance:checkin': 'Chấm công vào/ra',
  'attendance:read_own': 'Xem lịch sử công của mình',
  'leave:submit_own': 'Gửi đơn nghỉ phép',
  'leave:submit': 'Gửi đơn từ',
  'leave:read_own': 'Xem đơn và số dư phép của mình',
  'leave:cancel_own': 'Rút đơn chưa duyệt',
  'correction:submit': 'Gửi giải trình công',
  'schedule:read_own': 'Xem lịch ca của mình',
  'schedule:read': 'Xem lịch ca của phòng/đơn vị',
  'schedule:assign': 'Phân công ca làm việc',
  'payroll:read_own': 'Xem phiếu lương của mình',
  'compensation:read_own': 'Xem lương hợp đồng và phụ cấp của mình',
  'insurance:read_own': 'Xem bảo hiểm của mình',
  'salary-advance:read_own': 'Xem tạm ứng của mình',
  'salary-advance:submit_own': 'Gửi yêu cầu tạm ứng',
  'user:read_own': 'Xem hồ sơ cá nhân',
  'user:update_contact_own': 'Cập nhật thông tin liên hệ',
  'user:update_bank_own': 'Cập nhật tài khoản nhận lương',
  'face:register_first': 'Đăng ký khuôn mặt lần đầu',
  'face:request_reregister': 'Yêu cầu đăng ký lại khuôn mặt',
  'shift:read': 'Xem danh mục khung giờ ca',
  'shift:swap_propose': 'Đề xuất đổi ca',
  'shift:swap_accept': 'Đồng ý đổi ca',
  'shift:swap_approve': 'Duyệt đổi ca',
  'policy:read': 'Xem chính sách và quy chế chung',
  'policy:manage': 'Quản lý chính sách',
  'attendance:read_all': 'Xem công toàn công ty',
  'attendance:read_scope': 'Xem công trong phạm vi quản lý',
  'attendance:read_dept': 'Xem công của phòng',
  'attendance:approve_remote': 'Duyệt chấm công từ xa',
  'attendance:manual_checkout': 'Chốt giờ ra thủ công',
  'attendance:export': 'Xuất bảng công',
  'leave:read_all': 'Xem đơn toàn công ty',
  'leave:read_scope': 'Xem đơn trong phạm vi quản lý',
  'leave:approve': 'Duyệt đơn nghỉ',
  'leave:approve_ot': 'Duyệt làm thêm giờ',
  'leave:policy_manage': 'Quản lý chính sách nghỉ',
  'correction:approve': 'Duyệt giải trình công',
  'timesheet:unlock': 'Mở khóa bảng công',
  'timesheet:confirm_dept': 'Xác nhận bảng công phòng',
  'payroll:read_all': 'Xem bảng lương toàn công ty',
  'payroll:calculate': 'Tính lương',
  'payroll:verify': 'Thẩm tra bảng lương',
  'payroll:approve': 'Phê duyệt bảng lương',
  'payroll:lock': 'Khóa bảng lương',
  'payroll:export': 'Xuất bảng lương',
  'payroll:export_unc': 'Xuất ủy nhiệm chi',
  'payroll:reconcile_paid': 'Đối soát chi lương',
  'payroll:reject': 'Từ chối bảng lương',
  'payroll:reopen': 'Mở lại bảng lương',
  'payroll:sign_lock': 'Ký khóa sổ lương',
  'disbursement:create': 'Lập lệnh chi',
  'insurance:enrollment_manage': 'Quản lý tham gia bảo hiểm',
  'insurance:declaration_approve': 'Duyệt khai báo bảo hiểm',
  'salary-advance:read': 'Xem tạm ứng của nhân viên',
  'salary-advance:policy_manage': 'Quản lý chính sách tạm ứng',
  'salary:change_approve': 'Duyệt thay đổi lương',
  'allowance:policy_approve': 'Duyệt chính sách phụ cấp',
  'audit:read': 'Xem nhật ký kiểm toán',
  'audit:read_tenant': 'Xem nhật ký toàn công ty',
  'report:executive': 'Báo cáo điều hành',
  'report:payroll_summary': 'Báo cáo tổng hợp lương',
  'report:branch': 'Báo cáo chi nhánh',
  'report:department': 'Báo cáo phòng ban',
  'report:export': 'Xuất báo cáo',
  'org:read': 'Xem cơ cấu tổ chức',
  'org:structure_approve': 'Duyệt cơ cấu tổ chức',
  'org:device_location_manage': 'Quản lý thiết bị và địa điểm chấm công',
  'system:config': 'Cấu hình hệ thống',
  'user:read': 'Xem hồ sơ nhân sự',
  'user:read_core': 'Xem thông tin cơ bản nhân sự',
  'user:onboard': 'Tiếp nhận nhân sự mới',
  'face:manage': 'Quản lý dữ liệu khuôn mặt',
  'user:create': 'Tạo nhân sự mới',
  'user:update': 'Cập nhật hồ sơ nhân sự',
  'user:delete': 'Khóa tài khoản nhân sự',
  'user:reset_password': 'Đặt lại mật khẩu nhân sự',
  'attendance:read': 'Xem dữ liệu chấm công',
  'audit:read_platform': 'Xem nhật ký toàn hệ thống',
  'contract:salary_read': 'Xem hợp đồng và mức lương',
  'contract:salary_propose': 'Đề xuất điều chỉnh lương',
  'disbursement:sign_approve': 'Ký duyệt lệnh chi lương',
  'holiday:manage': 'Quản lý ngày nghỉ lễ',
  'leave:read': 'Xem danh sách đơn từ',
  'org:write': 'Quản lý chi nhánh và phòng ban',
  'payroll:adjustment_create': 'Tạo kỳ điều chỉnh lương',
  'payroll:export_excel': 'Xuất bảng lương Excel',
  'payroll:hr_confirm': 'Nhân sự xác nhận bảng lương',
  'role:manage': 'Quản lý vai trò và phân quyền',
  'salary-advance:approve': 'Duyệt tạm ứng lương',
  'salary-advance:create_for_employee': 'Tạo tạm ứng cho nhân viên',
  'shift:write': 'Quản lý khung giờ ca',
  'timesheet:lock_company': 'Khóa bảng công toàn công ty',
  'timesheet:read_locked': 'Xem bảng công đã khóa',
  'timesheet:reject_dept': 'Trả lại bảng công phòng ban',
};

const ACCOUNT_STATUS_LABELS = {
  ACTIVE: 'Đang hoạt động',
  INACTIVE: 'Tạm ngừng',
  LOCKED: 'Đã khóa',
};

const ANNUAL_LEAVE_CATEGORY_LABELS = {
  NORMAL: 'Điều kiện bình thường: 12 ngày',
  MINOR_OR_DISABLED_OR_HAZARDOUS: 'Chưa thành niên, khuyết tật hoặc công việc nặng nhọc: 14 ngày',
  ESPECIALLY_HAZARDOUS: 'Công việc đặc biệt nặng nhọc: 16 ngày',
};

const REQUEST_STATUS_LABELS = {
  PENDING: 'Chờ phê duyệt',
  APPROVED: 'Đã phê duyệt',
  REJECTED: 'Bị từ chối',
  CANCELLED: 'Đã rút đơn',
  EXPIRED: 'Đã hết hạn',
};

const SALARY_DECISION_STATUS_LABELS = {
  DRAFT: 'Bản nháp',
  PENDING_APPROVAL: 'Chờ phê duyệt',
  ACTIVE: 'Đang áp dụng',
  SUPERSEDED: 'Đã thay thế',
  CANCELLED: 'Đã hủy',
};

const CONTRACT_KIND_LABELS = {
  LABOR_CONTRACT: 'Hợp đồng lao động',
  SEPARATE_PROBATION: 'Hợp đồng thử việc riêng',
};

const CITIZENSHIP_LABELS = {
  VIETNAMESE: 'Việt Nam',
  FOREIGN: 'Nước ngoài',
};

const GENDER_LABELS = {
  MALE: 'Nam',
  FEMALE: 'Nữ',
  OTHER: 'Khác',
};

const EMPLOYMENT_STATUS_LABELS = {
  ACTIVE: 'Chính thức',
  PROBATION: 'Thử việc',
  INTERN: 'Thực tập',
  TERMINATED: 'Đã nghỉ việc',
};


export const REQUEST_STATUS = Object.freeze({
  PENDING: 'PENDING',
  APPROVED: 'APPROVED',
  REJECTED: 'REJECTED',
  CANCELLED: 'CANCELLED',
  EXPIRED: 'EXPIRED',
});

const DISBURSEMENT_STATUS_LABELS = {
  DRAFT: 'Bản nháp',
  SIGNED: 'Đã ký số',
  EXPORTED_PENDING_RECONCILIATION: 'Đã xuất UNC chờ đối soát',
  PROCESSING: 'Đang xử lý ngân hàng',
  SUCCESS: 'Đã giải ngân thành công',
  FAILED: 'Lỗi giải ngân',
};

const DISBURSEMENT_ITEM_STATUS_LABELS = {
  RESERVED: 'Đã giữ tiền',
  EXPORTED: 'Đã xuất lệnh',
  SUCCESS: 'Đã chi trả',
  FAILED: 'Chi trả thất bại',
};

export const TIMESHEET_STATUS_LABELS = {
  OPEN: 'Đang mở',
  LOCKED: 'Đã khóa sổ',
  REOPENED: 'Đã mở lại',
  ARCHIVED: 'Đã lưu trữ',
};

export const TIMESHEET_CONFIRM_STATUS_LABELS = {
  PENDING: 'Chờ xác nhận',
  CONFIRMED: 'Đã xác nhận',
  REJECTED: 'Bị từ chối',
};

export const PAYROLL_REVISION_STATUS_LABELS = {
  DRAFT: 'Bản nháp',
  CALCULATED: 'Đã tính toán',
  VERIFIED: 'Đã thẩm tra',
  HR_CONFIRMED: 'Nhân sự đã xác nhận',
  APPROVED: 'Đã phê duyệt',
  PAID: 'Đã chi trả',
  INVALIDATED: 'Đã hủy hiệu lực',
};

export const SERVICE_STATUS_LABELS = {
  UP: 'Hoạt động bình thường',
  DOWN: 'Mất kết nối',
  DEGRADED: 'Chập chờn / Cảnh báo',
};

const ATTENDANCE_STATUS_LABELS = {
  ON_TIME: 'Đúng giờ', LATE: 'Đi muộn', EARLY_LEAVE: 'Về sớm',
  LATE_AND_EARLY_LEAVE: 'Đi muộn và về sớm', HALF_DAY: 'Nửa ngày',
  FORGOT_CHECKOUT: 'Quên chấm công ra', ABSENT: 'Vắng mặt',
  APPROVED_LEAVE: 'Nghỉ phép đã duyệt', REMOTE: 'Làm việc từ xa',
  PENDING_REMOTE: 'Chờ duyệt làm việc từ xa', PENDING_REMOTE_CHECKOUT: 'Chờ duyệt ra ca từ xa',
  OUT_TIME: 'Ngoài giờ làm việc',
  REJECTED: 'Bị từ chối', DAY_OFF: 'Ngày nghỉ', NOT_CHECKED_IN: 'Chưa chấm công',
};

const VERIFICATION_MODE_LABELS = {
  GPS_ONLY: 'GPS', IP_ONLY: 'Địa chỉ IP', GPS_OR_IP: 'GPS hoặc địa chỉ IP', GPS_AND_IP: 'GPS và địa chỉ IP',
};

const AUDIT_ACTION_LABELS = {
  CREATE_USER: 'Tạo tài khoản',
  UPDATE_USER: 'Cập nhật tài khoản',
  DELETE_USER: 'Xóa tài khoản',
  MANUAL_CHECKOUT: 'Chấm công ra thủ công',
  MANUAL_MARK_ABSENT: 'Chốt vắng mặt thủ công',
  REMOTE_CHECKOUT: 'Check-out từ xa',
  CANCEL_REMOTE_CHECKOUT: 'Thu hồi Check-out từ xa',
  AUTO_EXPIRE_SHIFT_CHANGE: 'Tự động hết hạn đơn đổi ca',
  AUTO_EXPIRE_OVERTIME: 'Tự động hết hạn đơn tăng ca',
  AUTO_EXPIRE_ATTENDED_LEAVE: 'Tự động hết hạn đơn nghỉ do đã chấm công',
  APPROVE_LEAVE: 'Phê duyệt đơn nghỉ phép',
  REJECT_LEAVE: 'Từ chối đơn nghỉ phép',
  UPDATE_SHIFT: 'Cập nhật ca làm việc',
  DELETE_SHIFT: 'Xóa ca làm việc',
  RESET_PASSWORD: 'Đặt lại mật khẩu',
  CREATE_ROLE: 'Tạo vai trò',
  UPDATE_ROLE: 'Cập nhật vai trò',
  DELETE_ROLE: 'Xóa vai trò',
  ASSIGN_USER_ROLES: 'Phân vai trò cho nhân sự',
  UPDATE_JOB_TITLE_PERMISSIONS: 'Cập nhật quyền chức danh',
  CREATE_DEPARTMENT: 'Tạo phòng ban',
  UPDATE_DEPARTMENT: 'Cập nhật phòng ban',
  ASSIGN_DEPARTMENT_MANAGER: 'Bổ nhiệm trưởng phòng',
  UNASSIGN_DEPARTMENT_MANAGER: 'Miễn nhiệm trưởng phòng',
  CREATE_BRANCH: 'Tạo chi nhánh',
  UPDATE_BRANCH: 'Cập nhật chi nhánh',
  CONFIRM_TIMESHEET: 'Xác nhận bảng công',
  LOCK_TIMESHEET: 'Khóa bảng công kỳ',
  APPROVE_PAYROLL: 'Phê duyệt bảng lương',
  CREATE_POLICY: 'Tạo chính sách',
  UPDATE_POLICY: 'Cập nhật chính sách',
};

const METADATA_GROUP_LABELS = {
  AI_BIOMETRICS: 'AI & Sinh trắc học', ATTENDANCE_RULES: 'Chấm công & Điểm danh',
  PAYROLL_POLICIES: 'Lương & Phúc lợi', GEOFENCE_GPS: 'Định vị GPS',
};

const LEAVE_PAY_POLICY_LABELS = {
  NGHI_PHEP: 'Nghỉ phép', NGHI_KHONG_LUONG: 'Nghỉ không hưởng lương', TANG_CA: 'Làm thêm giờ', OVERTIME: 'Làm thêm giờ', OT: 'Làm thêm giờ',
};
const REQUEST_KIND_LABELS = { LEAVE: 'Đơn xin nghỉ', OVERTIME: 'Đăng ký làm thêm giờ' };

const LEAVE_PAY_TYPE_LABELS = {
  PAID_ANNUAL: 'Phép năm hưởng lương',
  UNPAID: 'Nghỉ không hưởng lương',
  PAID_PERSONAL: 'Nghỉ việc riêng hưởng lương',
  SOCIAL_INSURANCE: 'Nghỉ chế độ BHXH',
};

const ADVANCE_DISBURSEMENT_STATUS_LABELS = {
  PENDING: 'Chưa gửi chi', PROCESSING: 'Chờ kết quả ngân hàng',
  DISBURSED: 'Đã chi thành công', FAILED: 'Chi trả thất bại',
};

const LATE_REQUEST_STATUS_LABELS = {
  REQUESTED: 'Chờ nhân sự xem xét', AUTHORIZED: 'Đã cho phép nộp',
  OPENED: 'Đã mở kỳ để nộp', SUBMITTED: 'Đã nộp đơn',
  REJECTED: 'Bị từ chối', EXPIRED: 'Đã hết hạn',
};

const PAYROLL_ADJUSTMENT_STATUS_LABELS = {
  AWAITING_CALCULATION: 'Chờ tính chênh lệch', IN_PROGRESS: 'Đang xử lý',
  NO_CHANGE: 'Không phát sinh chênh lệch', CALCULATED: 'Đã tính chênh lệch',
  HR_CONFIRMED: 'Nhân sự đã xác nhận', APPROVED: 'Đã phê duyệt',
  REJECTED: 'Bị từ chối', SETTLED: 'Đã tất toán',
};

const PAYROLL_ADJUSTMENT_DIRECTION_LABELS = {
  PAY: 'Chi bổ sung', RECOVER: 'Thu hồi',
};

const PAYROLL_ADJUSTMENT_SOURCE_LABELS = {
  LEAVE: 'Đơn xin nghỉ', ATTENDANCE_CORRECTION: 'Giải trình chấm công',
  SALARY_ADVANCE: 'Tạm ứng lương',
};

const PAYROLL_ADJUSTMENT_CASE_KIND_LABELS = {
  LATE_REQUEST: 'Đơn phát sinh muộn', CANCEL_APPROVED: 'Hủy đơn đã duyệt',
  LATE_BANK_RESULT: 'Kết quả ngân hàng đến muộn',
};

const PAYROLL_ADJUSTMENT_OBLIGATION_STATE_LABELS = {
  PENDING: 'Chờ xử lý', SETTLED: 'Đã tất toán',
};

const PAYROLL_ADJUSTMENT_ORDER_STATUS_LABELS = {
  DRAFT: 'Bản nháp', SIGNED: 'Đã ký', EXPORTED: 'Chờ đối soát ngân hàng',
  SUCCESS: 'Đã chi thành công', FAILED: 'Chi trả thất bại',
};

const PAYROLL_ADJUSTMENT_EVIDENCE_KIND_LABELS = {
  BANK_CREDIT: 'Chứng từ tiền về ngân hàng', SET_OFF: 'Chứng từ bù trừ',
};

const PAYROLL_ADJUSTMENT_EVIDENCE_STATUS_LABELS = {
  UNVERIFIED: 'Chưa xác minh', VERIFIED: 'Đã xác minh', REJECTED: 'Bị từ chối',
};

const OVERTIME_TIME_BAND_LABELS = {
  DAY: 'Ban ngày', NIGHT: 'Ban đêm',
};

const OVERTIME_DAY_TYPE_LABELS = {
  WORKDAY: 'Ngày làm việc', REST_DAY: 'Ngày nghỉ hằng tuần', HOLIDAY: 'Ngày lễ, tết',
};

const FACE_VERIFICATION_JOB_STATUS_LABELS = {
  PENDING_PUBLISH: 'Đang chờ xếp hàng',
  QUEUED: 'Đang trong hàng đợi AI',
  PROCESSING: 'AI đang xác thực',
  VERIFIED_MATCH: 'Khớp khuôn mặt (đang ghi sổ)',
  APPLIED: 'Đã ghi nhận chấm công',
  FAILED_VERIFY: 'Không khớp khuôn mặt',
  SPOOF_REJECTED: 'Cảnh báo giả mạo',
  FAILED_SYSTEM: 'Lỗi hệ thống AI',
  MANUALLY_OVERRIDDEN: 'Admin đã xử lý thủ công',
};

const FACE_VERIFY_RESULT_LABELS = {
  MATCH: 'Khớp khuôn mặt',
  MISMATCH: 'Khuôn mặt không khớp',
  SPOOF: 'Phát hiện giả mạo',
  OCCLUDED: 'Khuôn mặt bị che khuất',
  NO_FACE: 'Không tìm thấy khuôn mặt',
  MULTI_FACE: 'Nhiều khuôn mặt trong khung hình',
  SYSTEM_ERROR: 'Lỗi xử lý AI',
};

const FACE_REVIEW_ACTION_LABELS = {
  RETRY: 'Chạy lại xác thực',
  MANUAL_APPROVE: 'Duyệt thủ công',
  MANUAL_REJECT: 'Từ chối thủ công',
};

const FACE_EVENT_TYPE_LABELS = {
  CHECK_IN: 'Vào ca (Check-in)',
  CHECK_OUT: 'Tan ca (Check-out)',
};

const TIMESHEET_SHIFT_TYPE_LABELS = {
  MAIN: 'Ca chính',
  OVERTIME: 'Tăng ca',
  UNMATCHED: 'Ngoài lịch',
};

const TIMESHEET_SHIFT_STATUS_LABELS = {
  RECORDED: 'Đã chấm công',
  APPROVED_LEAVE: 'Nghỉ phép',
  ABSENT: 'Vắng mặt',
  UNRESOLVED: 'Chưa xử lý',
  UNMATCHED: 'Lệch ca',
  CONFLICT: 'Xung đột',
  APPROVED_NOT_RECORDED: 'Chưa chấm OT',
};

const BANK_RECONCILIATION_JOB_STATUS_LABELS = {
  WAITING_BANK: 'Đang chờ ngân hàng xử lý',
  QUEUED: 'Đang chờ trong hàng đợi',
  PROCESSING: 'Đang đối soát',
  COMPLETED: 'Hoàn tất đối soát',
  COMPLETED_WITH_ERRORS: 'Hoàn tất (có dòng lỗi)',
  FAILED: 'Đối soát thất bại',
};

const BANK_RECONCILIATION_ITEM_STATUS_LABELS = {
  QUEUED: 'Đang chờ xử lý',
  SUCCEEDED: 'Thành công',
  SKIPPED_DUPLICATE: 'Bỏ qua (đã đối soát trước đó)',
  FAILED_VALIDATION: 'Lỗi xác minh / sai lệch',
  FAILED_DLQ: 'Lỗi hệ thống (DLQ)',
};

const labelFrom = (labels, value) => labels[value] || 'Chưa xác định';

export const getRoleLabel = (value) => labelFrom(ROLE_LABELS, value);
export const getDepartmentDomainLabel = (value) => labelFrom(DEPARTMENT_DOMAIN_LABELS, value);
export const getAllowanceDomainLabel = (value) => labelFrom(ALLOWANCE_DOMAIN_LABELS, value);
export const getPolicyDocumentTypeLabel = (value) => labelFrom(POLICY_DOCUMENT_TYPE_LABELS, value);
export const getPolicyVisibilityLabel = (value) => labelFrom(POLICY_VISIBILITY_LABELS, value);
export const getPolicyCategoryLabel = (value) => labelFrom(POLICY_CATEGORY_LABELS, value);
export const POLICY_CATEGORY_OPTIONS = [
  { value: 'CHẤM CÔNG', label: 'Chấm công và thời gian làm việc' },
  { value: 'LÀM THÊM GIỜ (OT)', label: 'Làm thêm giờ' },
  { value: 'NGHỈ PHÉP', label: 'Nghỉ phép và chế độ nghỉ' },
  { value: 'TIỀN LƯƠNG', label: 'Tiền lương và phúc lợi' },
  { value: 'VĂN HÓA DOANH NGHIỆP', label: 'Văn hóa và tác phong doanh nghiệp' },
  { value: 'QUY CHẾ CHUNG', label: 'Quy chế chung' },
];
export const ANNOUNCEMENT_CATEGORY_OPTIONS = [
  { value: 'LICH_NGHI_LE', label: 'Lịch nghỉ lễ / Tết' },
  { value: 'DOI_LICH_LAM', label: 'Đổi lịch làm (Làm bù / Hoán đổi)' },
  { value: 'NHAN_SU_TO_CHUC', label: 'Nhân sự & Tổ chức' },
  { value: 'SU_KIEN_NOI_BO', label: 'Văn hóa & Sự kiện nội bộ' },
  { value: 'THONG_BAO_CHUNG', label: 'Thông báo chung' },
];
export const getPermissionLabel = (value) => labelFrom(PERMISSION_LABELS, value);
export const DEPARTMENT_DOMAIN_OPTIONS = Object.entries(DEPARTMENT_DOMAIN_LABELS).map(([value, label]) => ({ value, label }));
export const ALLOWANCE_DOMAIN_OPTIONS = Object.entries(ALLOWANCE_DOMAIN_LABELS).map(([value, label]) => ({ value, label }));
export const getAccountStatusLabel = (value) => labelFrom(ACCOUNT_STATUS_LABELS, value);
export const getAnnualLeaveCategoryLabel = (value) => labelFrom(ANNUAL_LEAVE_CATEGORY_LABELS, value);
export const getRequestStatusLabel = (value) => labelFrom(REQUEST_STATUS_LABELS, value);
export const getSalaryDecisionStatusLabel = (value) => labelFrom(SALARY_DECISION_STATUS_LABELS, value);
export const getContractKindLabel = (value) => labelFrom(CONTRACT_KIND_LABELS, value);
export const getCitizenshipLabel = (value) => labelFrom(CITIZENSHIP_LABELS, value);
export const getGenderLabel = (value) => labelFrom(GENDER_LABELS, value);
export const GENDER_OPTIONS = Object.entries(GENDER_LABELS).map(([value, label]) => ({ value, label }));
export const getEmploymentStatusLabel = (value) => labelFrom(EMPLOYMENT_STATUS_LABELS, value);
export const EMPLOYMENT_STATUS_OPTIONS = Object.entries(EMPLOYMENT_STATUS_LABELS).map(([value, label]) => ({ value, label }));
export const getAttendanceStatusLabel = (value) => labelFrom(ATTENDANCE_STATUS_LABELS, value);
export const getVerificationModeLabel = (value) => labelFrom(VERIFICATION_MODE_LABELS, value);
export const getAuditActionLabel = (value) => labelFrom(AUDIT_ACTION_LABELS, value);
export const getMetadataGroupLabel = (value) => labelFrom(METADATA_GROUP_LABELS, value);
export const getLeavePayPolicyLabel = (value) => labelFrom(LEAVE_PAY_POLICY_LABELS, value);
export const LEAVE_PAY_POLICY_OPTIONS = [
  'NGHI_PHEP', 'NGHI_KHONG_LUONG',
].map((value) => ({ value, label: LEAVE_PAY_POLICY_LABELS[value] }));
export const getRequestKindLabel = (value) => labelFrom(REQUEST_KIND_LABELS, value);
export const getLeavePayTypeLabel = (value) => labelFrom(LEAVE_PAY_TYPE_LABELS, value);
export const getAdvanceDisbursementStatusLabel = (value) => labelFrom(ADVANCE_DISBURSEMENT_STATUS_LABELS, value);
export const getLateRequestStatusLabel = (value) => labelFrom(LATE_REQUEST_STATUS_LABELS, value);
export const getPayrollAdjustmentStatusLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_STATUS_LABELS, value);
export const getPayrollAdjustmentDirectionLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_DIRECTION_LABELS, value);
export const getPayrollAdjustmentSourceLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_SOURCE_LABELS, value);
export const getPayrollAdjustmentCaseKindLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_CASE_KIND_LABELS, value);
export const getPayrollAdjustmentObligationStateLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_OBLIGATION_STATE_LABELS, value);
export const getPayrollAdjustmentOrderStatusLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_ORDER_STATUS_LABELS, value);
export const getPayrollAdjustmentEvidenceKindLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_EVIDENCE_KIND_LABELS, value);
export const getPayrollAdjustmentEvidenceStatusLabel = (value) => labelFrom(PAYROLL_ADJUSTMENT_EVIDENCE_STATUS_LABELS, value);
export const PAYROLL_ADJUSTMENT_SOURCE_OPTIONS = Object.entries(PAYROLL_ADJUSTMENT_SOURCE_LABELS).map(([value, label]) => ({ value, label }));
export const PAYROLL_ADJUSTMENT_CASE_KIND_OPTIONS = Object.entries(PAYROLL_ADJUSTMENT_CASE_KIND_LABELS).map(([value, label]) => ({ value, label }));
export const PAYROLL_ADJUSTMENT_EVIDENCE_KIND_OPTIONS = Object.entries(PAYROLL_ADJUSTMENT_EVIDENCE_KIND_LABELS).map(([value, label]) => ({ value, label }));
export const getOvertimeTimeBandLabel = (value) => labelFrom(OVERTIME_TIME_BAND_LABELS, value);
export const OVERTIME_TIME_BAND_OPTIONS = Object.entries(OVERTIME_TIME_BAND_LABELS).map(([value, label]) => ({ value, label }));
export const getOvertimeDayTypeLabel = (value) => labelFrom(OVERTIME_DAY_TYPE_LABELS, value);
export const OVERTIME_DAY_TYPE_OPTIONS = Object.entries(OVERTIME_DAY_TYPE_LABELS).map(([value, label]) => ({ value, label }));
export const getFaceVerificationJobStatusLabel = (value) => labelFrom(FACE_VERIFICATION_JOB_STATUS_LABELS, value);
export const FACE_VERIFICATION_JOB_STATUS_OPTIONS = Object.entries(FACE_VERIFICATION_JOB_STATUS_LABELS).map(([value, label]) => ({ value, label }));
export const getFaceVerifyResultLabel = (value) => labelFrom(FACE_VERIFY_RESULT_LABELS, value);
export const getFaceReviewActionLabel = (value) => labelFrom(FACE_REVIEW_ACTION_LABELS, value);
export const getFaceEventTypeLabel = (value) => labelFrom(FACE_EVENT_TYPE_LABELS, value);
export const getDisbursementStatusLabel = (value) => labelFrom(DISBURSEMENT_STATUS_LABELS, value);
export const getDisbursementItemStatusLabel = (value) => labelFrom(DISBURSEMENT_ITEM_STATUS_LABELS, value);
export const getServiceStatusLabel = (value) => labelFrom(SERVICE_STATUS_LABELS, value);
export const getTimesheetStatusLabel = (value) => labelFrom(TIMESHEET_STATUS_LABELS, value);
export const getTimesheetConfirmStatusLabel = (value) => labelFrom(TIMESHEET_CONFIRM_STATUS_LABELS, value);
export const getTimesheetShiftTypeLabel = (value) => labelFrom(TIMESHEET_SHIFT_TYPE_LABELS, value);
export const getTimesheetShiftStatusLabel = (value) => labelFrom(TIMESHEET_SHIFT_STATUS_LABELS, value);
export const getBankReconciliationJobStatusLabel = (value) => labelFrom(BANK_RECONCILIATION_JOB_STATUS_LABELS, value);
export const getBankReconciliationItemStatusLabel = (value) => labelFrom(BANK_RECONCILIATION_ITEM_STATUS_LABELS, value);
export const getPayrollRevisionStatusLabel = (value) => labelFrom(PAYROLL_REVISION_STATUS_LABELS, value);

const TIMESHEET_DAILY_SOURCE_LABELS = {
  WORKED: 'Đi làm',
  ABSENT: 'Vắng mặt',
  PAID_LEAVE: 'Nghỉ phép hưởng lương',
  PAID_PERSONAL_LEAVE: 'Nghỉ việc riêng hưởng lương',
  UNPAID_LEAVE: 'Nghỉ không lương',
  SOCIAL_INSURANCE_LEAVE: 'Nghỉ chế độ BHXH',
  HOLIDAY: 'Nghỉ lễ hưởng lương',
  REST: 'Ngày nghỉ',
  DAY_OFF: 'Ngày nghỉ cuối tuần',
  EXCUSED_STOP_WORK: 'Ngừng việc hưởng lương',
  NO_SCHEDULE: 'Không có lịch ca',
};
export const getTimesheetDailySourceLabel = (value) => labelFrom(TIMESHEET_DAILY_SOURCE_LABELS, value);
export const getAuthorizationScopeLabel = (value) => labelFrom(AUTHORIZATION_SCOPE_LABELS, value);
export const AUTHORIZATION_SCOPE_OPTIONS = Object.entries(AUTHORIZATION_SCOPE_LABELS).map(([value, label]) => ({ value, label }));

export const ROLE_OPTIONS = ['ROLE_ADMIN', 'ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_EMPLOYEE', 'ROLE_INTERN'].map((value) => ({ value, label: ROLE_LABELS[value] }));
export const ACCOUNT_STATUS_OPTIONS = Object.entries(ACCOUNT_STATUS_LABELS).map(([value, label]) => ({ value, label }));
export const ANNUAL_LEAVE_CATEGORY_OPTIONS = Object.entries(ANNUAL_LEAVE_CATEGORY_LABELS).map(([value, label]) => ({ value, label }));
export const REQUEST_STATUS_OPTIONS = Object.entries(REQUEST_STATUS_LABELS).map(([value, label]) => ({ value, label }));
export const ATTENDANCE_STATUS_OPTIONS = Object.entries(ATTENDANCE_STATUS_LABELS).map(([value, label]) => ({ value, label }));
export const AUDIT_ACTION_OPTIONS = Object.entries(AUDIT_ACTION_LABELS).map(([value, label]) => ({ value, label }));
export const METADATA_GROUP_OPTIONS = Object.entries(METADATA_GROUP_LABELS).map(([value, label]) => ({ value, label }));
export const DISBURSEMENT_STATUS_OPTIONS = Object.entries(DISBURSEMENT_STATUS_LABELS).map(([value, label]) => ({ value, label }));
export const SERVICE_STATUS_OPTIONS = Object.entries(SERVICE_STATUS_LABELS).map(([value, label]) => ({ value, label }));

export const hasRoleLabel = (value) => Object.prototype.hasOwnProperty.call(ROLE_LABELS, value);
export const hasAccountStatusLabel = (value) => Object.prototype.hasOwnProperty.call(ACCOUNT_STATUS_LABELS, value);
export const hasRequestStatusLabel = (value) => Object.prototype.hasOwnProperty.call(REQUEST_STATUS_LABELS, value);
export const hasAttendanceStatusLabel = (value) => Object.prototype.hasOwnProperty.call(ATTENDANCE_STATUS_LABELS, value);
export const hasDisbursementStatusLabel = (value) => Object.prototype.hasOwnProperty.call(DISBURSEMENT_STATUS_LABELS, value);
export const hasServiceStatusLabel = (value) => Object.prototype.hasOwnProperty.call(SERVICE_STATUS_LABELS, value);

export const cleanVietnameseText = (str) => {
  if (!str) return '';
  if (typeof str !== 'string') return str;
  if (!str.includes('Ã') && !str.includes('Â') && !str.includes('áº') && !str.includes('á»')) {
    return str;
  }
  try {
    const codePoints = [...str].map((c) => c.codePointAt(0));
    if (codePoints.some((codePoint) => codePoint > 0xff)) return str;
    const decoded = new TextDecoder('utf-8', { fatal: true }).decode(Uint8Array.from(codePoints));
    return decoded.includes('�') ? str : decoded;
  } catch (e) {
    return str;
  }
};
