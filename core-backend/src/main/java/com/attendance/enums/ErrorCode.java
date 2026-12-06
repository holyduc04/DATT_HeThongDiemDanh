package com.attendance.enums;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    // ==========================================
    // 0. CHUNG / HỆ THỐNG (SYS_xxx)
    // ==========================================
    SUCCESS("SUCCESS", "Thao tác thành công", HttpStatus.OK),
    INTERNAL_SERVER_ERROR("SYS_001", "Lỗi máy chủ nội bộ. Vui lòng thử lại sau.", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_REQUEST("SYS_002", "Yêu cầu không hợp lệ hoặc sai định dạng dữ liệu.", HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND("SYS_003", "Không tìm thấy tài nguyên yêu cầu.", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED("SYS_004", "Phương thức HTTP không được hỗ trợ.", HttpStatus.METHOD_NOT_ALLOWED),
    DATABASE_ERROR("SYS_005", "Lỗi xử lý dữ liệu hệ thống.", HttpStatus.INTERNAL_SERVER_ERROR),
    FILE_STORAGE_ERROR("SYS_006", "Lỗi lưu trữ tệp tin.", HttpStatus.INTERNAL_SERVER_ERROR),

    // ==========================================
    // 1. XÁC THỰC & PHÂN QUYỀN (AUTH_xxx)
    // ==========================================
    UNAUTHENTICATED("AUTH_001", "Chưa đăng nhập hoặc phiên làm việc không hợp lệ.", HttpStatus.UNAUTHORIZED),
    UNAUTHORIZED("AUTH_002", "Bạn không có quyền thực hiện hành động này.", HttpStatus.FORBIDDEN),
    FORBIDDEN("AUTH_002", "Bạn không có quyền thực hiện hành động này.", HttpStatus.FORBIDDEN),
    AUTH_FORBIDDEN("AUTH_002", "Bạn không có quyền thực hiện hành động này.", HttpStatus.FORBIDDEN),
    INVALID_CREDENTIALS("AUTH_003", "Sai email hoặc mật khẩu.", HttpStatus.BAD_REQUEST),
    ACCOUNT_LOCKED("AUTH_004", "Tài khoản của bạn đã bị vô hiệu hóa. Vui lòng liên hệ Admin.", HttpStatus.FORBIDDEN),
    TOKEN_EXPIRED("AUTH_005", "Token đăng nhập đã hết hạn. Vui lòng đăng nhập lại.", HttpStatus.UNAUTHORIZED),
    MUST_CHANGE_PASSWORD("AUTH_006", "Tài khoản cần đổi mật khẩu trước khi tiếp tục thao tác.", HttpStatus.FORBIDDEN),
    OLD_PASSWORD_INCORRECT("AUTH_007", "Mật khẩu hiện tại không chính xác.", HttpStatus.BAD_REQUEST),
    PASSWORD_CONFIRM_MISMATCH("AUTH_008", "Mật khẩu xác nhận không khớp.", HttpStatus.BAD_REQUEST),
    RESET_TOKEN_INVALID("AUTH_009", "Mã đặt lại mật khẩu không hợp lệ hoặc đã hết hạn.", HttpStatus.BAD_REQUEST),

    // ==========================================
    // 2. VALIDATION DỮ LIỆU ĐẦU VÀO (VAL_xxx)
    // ==========================================
    VALIDATION_FAILED("VAL_001", "Dữ liệu đầu vào không hợp lệ.", HttpStatus.BAD_REQUEST),
    VAL_INVALID_INPUT("VAL_001", "Dữ liệu đầu vào không hợp lệ.", HttpStatus.BAD_REQUEST),
    MISSING_REQUIRED_FIELD("VAL_002", "Thiếu trường thông tin bắt buộc.", HttpStatus.BAD_REQUEST),

    // ==========================================
    // 3. ĐIỂM DANH & NHẬN DIỆN KHUÔN MẶT AI (ATT_xxx)
    // ==========================================
    FACE_NOT_REGISTERED("ATT_001", "Nhân viên chưa đăng ký dữ liệu khuôn mặt trong hệ thống.", HttpStatus.BAD_REQUEST),
    FACE_IMAGE_MISSING("ATT_002", "Thiếu ảnh khuôn mặt để thực hiện điểm danh.", HttpStatus.BAD_REQUEST),
    FACE_NOT_MATCH("ATT_003", "Khuôn mặt không khớp với hồ sơ nhân viên đã đăng ký.", HttpStatus.BAD_REQUEST),
    FACE_SPOOF_DETECTED("ATT_004", "Cảnh báo gian lận: Phát hiện ảnh giả mạo hoặc màn hình phát lại.", HttpStatus.BAD_REQUEST),
    FACE_NOT_DETECTED("ATT_005", "Không nhận diện được khuôn mặt trong khung hình. Vui lòng giữ thẳng mặt trước camera.", HttpStatus.BAD_REQUEST),
    MULTIPLE_FACES_DETECTED("ATT_006", "Phát hiện nhiều hơn 1 khuôn mặt trong khung hình.", HttpStatus.BAD_REQUEST),
    AI_SERVICE_UNAVAILABLE("ATT_007", "Dịch vụ AI nhận diện khuôn mặt tạm thời mất kết nối.", HttpStatus.SERVICE_UNAVAILABLE),
    OUT_OF_GEOFENCE("ATT_008", "Vị trí của bạn nằm ngoài bán kính cho phép của cơ quan.", HttpStatus.BAD_REQUEST),
    GPS_INVALID("ATT_009", "Tọa độ GPS không hợp lệ hoặc thiết bị chưa cấp quyền vị trí.", HttpStatus.BAD_REQUEST),
    VERIFICATION_JOB_NOT_FOUND("ATT_016", "Không tìm thấy phiên xác thực khuôn mặt.", HttpStatus.NOT_FOUND),
    VERIFICATION_JOB_IN_PROGRESS("ATT_017", "Yêu cầu chấm công cho ca này đang được xác thực, vui lòng đợi hoàn tất.", HttpStatus.CONFLICT),
    ATTENDANCE_ALREADY_CHECKED_IN("ATT_010", "Hôm nay bạn đã check-in rồi.", HttpStatus.BAD_REQUEST),
    ATT_ALREADY_CHECKED_IN("ATT_010", "Hôm nay bạn đã check-in rồi.", HttpStatus.BAD_REQUEST),
    ATTENDANCE_NOT_CHECKED_IN("ATT_011", "Bạn chưa thực hiện check-in ca hôm nay.", HttpStatus.BAD_REQUEST),
    ATTENDANCE_ALREADY_CHECKED_OUT("ATT_012", "Bạn đã hoàn tất check-out hôm nay rồi.", HttpStatus.BAD_REQUEST),
    OUTSIDE_SHIFT_TIME("ATT_013", "Ngoài khung giờ làm việc cho phép của ca.", HttpStatus.BAD_REQUEST),
    ATT_RECORD_NOT_FOUND("ATT_014", "Không tìm thấy bản ghi điểm danh.", HttpStatus.NOT_FOUND),
    INVALID_ATTENDANCE_STATE("ATT_015", "Trạng thái điểm danh không hợp lệ cho thao tác này.", HttpStatus.BAD_REQUEST),

    // ==========================================
    // 4. CA LÀM VIỆC & LỊCH TRÌNH (SHIFT_xxx)
    // ==========================================
    SHIFT_NOT_FOUND("SHIFT_001", "Không tìm thấy thông tin ca làm việc.", HttpStatus.NOT_FOUND),
    SHIFT_NAME_DUPLICATE("SHIFT_002", "Tên ca làm việc đã tồn tại.", HttpStatus.BAD_REQUEST),
    SHIFT_TIME_INVALID("SHIFT_003", "Thời gian bắt đầu và kết thúc ca làm việc không hợp lệ.", HttpStatus.BAD_REQUEST),
    SCHEDULE_NOT_FOUND("SHIFT_004", "Không tìm thấy lịch phân ca của nhân viên.", HttpStatus.NOT_FOUND),
    SHIFT_REQUEST_NOT_FOUND("SHIFT_005", "Không tìm thấy yêu cầu đổi ca.", HttpStatus.NOT_FOUND),
    SHIFT_SLOT_FULL("SHIFT_006", "Ca làm việc này trong ngày đã đủ định biên người đăng ký (Hết chỗ trống)!", HttpStatus.CONFLICT),

    // ==========================================
    // 5. ĐƠN TỪ & NGHỈ PHÉP & GIẢI TRÌNH (REQ_xxx)
    // ==========================================
    LEAVE_REQUEST_NOT_FOUND("REQ_001", "Không tìm thấy đơn xin nghỉ phép.", HttpStatus.NOT_FOUND),
    REQ_NOT_FOUND("REQ_001", "Không tìm thấy đơn hoặc yêu cầu.", HttpStatus.NOT_FOUND),
    INSUFFICIENT_LEAVE_BALANCE("REQ_002", "Số ngày nghỉ phép năm còn lại không đủ.", HttpStatus.BAD_REQUEST),
    LEAVE_DATE_OVERLAPPING("REQ_003", "Khoảng thời gian xin nghỉ bị trùng với đơn đã có.", HttpStatus.BAD_REQUEST),
    REQUEST_ALREADY_PROCESSED("REQ_004", "Đơn này đã được xử lý trước đó và không thể thay đổi.", HttpStatus.BAD_REQUEST),
    REQ_ALREADY_PROCESSED("REQ_004", "Đơn này đã được xử lý trước đó và không thể thay đổi.", HttpStatus.BAD_REQUEST),
    CORRECTION_NOT_FOUND("REQ_005", "Không tìm thấy yêu cầu giải trình điểm danh.", HttpStatus.NOT_FOUND),
    REMOTE_REQUEST_NOT_FOUND("REQ_006", "Không tìm thấy yêu cầu làm việc từ xa.", HttpStatus.NOT_FOUND),

    // ==========================================
    // 6. QUẢN LÝ NHÂN SỰ & NGƯỜI DÙNG (USER_xxx)
    // ==========================================
    USER_NOT_FOUND("USER_001", "Không tìm thấy nhân viên trong hệ thống.", HttpStatus.NOT_FOUND),
    USER_EMAIL_EXISTS("USER_002", "Email này đã được sử dụng bởi nhân viên khác.", HttpStatus.BAD_REQUEST),
    EMPLOYEE_CODE_EXISTS("USER_003", "Mã nhân viên đã tồn tại trong hệ thống.", HttpStatus.BAD_REQUEST),
    CANNOT_DELETE_ADMIN("USER_004", "Không được phép xóa tài khoản Quản trị viên cấp cao.", HttpStatus.BAD_REQUEST),

    // ==========================================
    // 7. CHỐNG SPAM & IDEMPOTENCY (IDEMP_xxx)
    // ==========================================
    IDEMPOTENCY_KEY_IN_PROGRESS("IDEMP_001", "Yêu cầu với Idempotency Key này đang được xử lý hoặc vừa hoàn tất, vui lòng không gửi lại liên tục.", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
