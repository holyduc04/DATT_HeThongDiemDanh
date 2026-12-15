package com.attendance.module.system.service;

import com.attendance.enums.ApprovalStatus;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.mail.internet.MimeMessage;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${attendance.app.base-url:}")
    private String appBaseUrl;

    // 1. KỊCH BẢN 1: GỬI THƯ CHÀO MỪNG TÀI KHOẢN MỚI
    public void sendWelcomeEmail(String toEmail, String fullName) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setSubject("🎉 Chào mừng bạn gia nhập công ty!");

            String htmlMsg = "<div style='font-family: Arial, sans-serif; line-height: 1.6; color: #333;'>"
                    + "<h2 style='color: #4f46e5;'>Chào mừng " + fullName + "!</h2>"
                    + "<p>Tài khoản nhân viên của bạn trên hệ thống AttendanceSys đã được tạo thành công.</p>"
                    + "<div style='background-color: #f3f4f6; padding: 15px; border-radius: 8px; margin: 15px 0;'>"
                    + "<b>Email đăng nhập:</b> " + toEmail + "<br>"
                    + "<b>Mật khẩu mặc định:</b> <span style='color: #e11d48; font-weight: bold;'>123456</span>"
                    + "</div>"
                    + "<p>⚠️ <i>Vì lý do bảo mật, vui lòng đăng nhập và truy cập trang cá nhân để <b>Đổi mật khẩu</b> ngay trong lần sử dụng đầu tiên.</i></p>"
                    + "<p>Trân trọng,<br><b>Ban Quản Trị Hệ Thống</b></p>"
                    + "</div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Lỗi gửi email chào mừng: " + e.getMessage());
        }
    }

    // 2. KỊCH BẢN 2: THÔNG BÁO DUYỆT/TỪ CHỐI LÀM TỪ XA
    public void sendRemoteWorkStatusEmail(String toEmail, String fullName, String status) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);

            boolean approved = ApprovalStatus.fromValue(status) == ApprovalStatus.APPROVED;
            String statusText = approved ? "ĐÃ ĐƯỢC DUYỆT" : "BỊ TỪ CHỐI";
            String color = approved ? "#16a34a" : "#dc2626";

            helper.setSubject("🔔 Kết quả xét duyệt đơn làm từ xa");

            String htmlMsg = "<div style='font-family: Arial, sans-serif; color: #333;'>"
                    + "<h3>Xin chào " + fullName + ",</h3>"
                    + "<p>Đơn yêu cầu Check-in làm việc từ xa của bạn có kết quả: <b style='color:" + color + ";'>"
                    + statusText + "</b>.</p>";

            if (approved) {
                htmlMsg += "<p>Hệ thống đã tự động ghi nhận trạng thái LÀM TỪ XA cho ngày hôm nay của bạn.</p>";
            } else {
                htmlMsg += "<p>Yêu cầu đã bị từ chối. Vui lòng có mặt tại công ty để thực hiện Check-in qua Camera như quy định.</p>";
            }

            htmlMsg += "<p>Trân trọng,<br><b>Bộ phận Nhân sự</b></p></div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Lỗi gửi email xét duyệt: " + e.getMessage());
        }
    }

    // 3. KỊCH BẢN 3: CẢNH BÁO VẮNG MẶT TỪ CRON JOB
    public void sendAbsenceWarningEmail(String toEmail, String fullName, String dateStr) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setSubject("⚠️ CẢNH BÁO: Ghi nhận Vắng mặt ngày " + dateStr);

            String htmlMsg = "<div style='font-family: Arial, sans-serif; color: #333; border: 1px solid #e5e7eb; padding: 20px; border-radius: 8px;'>"
                    + "<h2 style='color: #dc2626;'>Thông báo Vắng mặt</h2>"
                    + "<p>Xin chào <b>" + fullName + "</b>,</p>"
                    + "<p>Hệ thống tự động quét lúc 23:00 và nhận thấy bạn <b>không có dữ liệu điểm danh</b> cũng như không có đơn xin phép nào được duyệt trong ngày <b>"
                    + dateStr + "</b>.</p>"
                    + "<p>Hệ thống đã tự động lưu trạng thái <b style='color: #dc2626;'>VẮNG MẶT</b> cho ca làm việc này.</p>"
                    + "<hr style='border: 0; border-top: 1px solid #e5e7eb; margin: 20px 0;'>"
                    + "<p style='font-size: 0.9em; color: #6b7280;'>Nếu đây là sự cố kỹ thuật, vui lòng liên hệ Admin hoặc Quản lý trực tiếp để được làm đơn giải trình sửa công.</p>"
                    + "</div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Lỗi gửi email cảnh báo vắng mặt: " + e.getMessage());
        }
    }

    // 4. KỊCH BẢN 4: CẢNH BÁO QUÊN CHECK-OUT TỪ CRON JOB
    public void sendForgotCheckOutEmail(String toEmail, String fullName, String dateStr) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setSubject("⚠️ [AttendanceSys] Cảnh báo quên Check-out ngày " + dateStr);

            String htmlContent = "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e5e7eb; rounded-xl: 12px;'>"
                    + "<h2 style='color: #ef4444; margin-bottom: 16px;'>Cảnh Báo Quên Quẹt Thẻ Ra!</h2>"
                    + "<p>Xin chào <strong>" + fullName + "</strong>,</p>"
                    + "<p>Hệ thống kiểm tra cuối ngày ghi nhận bạn <strong>ĐÃ CHECK-IN</strong> nhưng <strong>CHƯA CHECK-OUT</strong> (quên quẹt thẻ về) trong ngày hôm nay ("
                    + dateStr + ").</p>"
                    + "<p>Trạng thái ngày công hiện tại của bạn đã bị chuyển thành: <span style='color: #dc2626; font-weight: bold;'>QUÊN CHECK-OUT</span>.</p>"
                    + "<div style='background-color: #fffbeb; border-left: 4px solid #f59e0b; padding: 12px; margin: 20px 0;'>"
                    + "  <p style='margin: 0; color: #b45309; font-size: 14px;'>"
                    + "    <strong>Hướng dẫn xử lý:</strong> Vui lòng truy cập vào ứng dụng trên điện thoại, chọn mục <strong>Quản Lý Đơn Từ</strong> -> <strong>Sửa giờ chấm công</strong> để gửi yêu cầu bổ sung giờ ra chính xác. Đơn này sẽ được chuyển tới Quản lý/Admin phê duyệt."
                    + "  </p>"
                    + "</div>"
                    + "<p style='font-size: 13px; color: #6b7280; margin-top: 24px;'>Đây là email tự động từ hệ thống, vui lòng không phản hồi email này.</p>"
                    + "<hr style='border: none; border-top: 1px solid #e5e7eb; margin: 20px 0;'>"
                    + "<p style='font-size: 14px; font-weight: bold; color: #4f46e5;'>Ban Quản Trị AttendanceSys</p>"
                    + "</div>";

            helper.setText(htmlContent, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("-> [LỖI KHẨN CẤP] Không thể tạo hoặc gửi email quên Check-out cho: " + fullName);
            e.printStackTrace();
        }
    }

    // 5. KỊCH BẢN 5: GỬI EMAIL THIẾT LẬP MẬT KHẨU BAN ĐẦU
    public void sendWelcomeEmail(String toEmail, String fullName, String resetToken) {
        sendWelcomeEmail(toEmail, fullName, resetToken, null);
    }

    public void sendWelcomeEmail(String toEmail, String fullName, String resetToken, String requestBaseUrl) {
        try {
            String resetUrl = buildResetUrl(resetToken, requestBaseUrl);
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setSubject("[AttendanceSys] Tài khoản của bạn đã được tạo");

            String htmlMsg = "<div style='font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 620px;'>"
                    + "<h2 style='color: #4f46e5;'>Chào mừng " + escapeHtml(fullName) + "!</h2>"
                    + "<p>Tài khoản AttendanceSys của bạn đã được tạo thành công.</p>"
                    + "<div style='background-color: #f3f4f6; padding: 15px; border-radius: 8px; margin: 15px 0;'>"
                    + "<b>Email đăng nhập:</b> " + escapeHtml(toEmail) + "<br>"
                    + "<b>Trạng thái:</b> Cần thiết lập mật khẩu lần đầu"
                    + "</div>"
                    + "<p>Vui lòng bấm nút bên dưới để thiết lập mật khẩu riêng. Liên kết này hết hạn sau 7 ngày.</p>"
                    + "<p><a href='" + resetUrl
                    + "' style='display:inline-block;background:#4f46e5;color:#fff;text-decoration:none;padding:12px 18px;border-radius:8px;font-weight:bold;'>Đổi mật khẩu</a></p>"
                    + "<p style='font-size:13px;color:#6b7280;'>Nếu nút không hoạt động, hãy mở liên kết:<br>"
                    + "<span style='word-break:break-all;'>" + resetUrl + "</span></p>"
                    + "<p>Trân trọng,<br><b>Ban Quản Trị Hệ Thống</b></p>"
                    + "</div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Loi gui email chao mung: " + e.getMessage());
        }
    }

    // 6. KỊCH BẢN 6: GỬI EMAIL ĐẶT LẠI MẬT KHẨU
    public void sendPasswordResetEmail(String toEmail, String fullName, String resetToken) {
        sendPasswordResetEmail(toEmail, fullName, resetToken, null);
    }

    public void sendPasswordResetEmail(String toEmail, String fullName, String resetToken, String requestBaseUrl) {
        try {
            String resetUrl = buildResetUrl(resetToken, requestBaseUrl);
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(toEmail);
            helper.setSubject("[AttendanceSys] Đặt lại mật khẩu");

            String htmlMsg = "<div style='font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 620px;'>"
                    + "<h2 style='color: #4f46e5;'>Yêu cầu đặt lại mật khẩu</h2>"
                    + "<p>Xin chào " + escapeHtml(fullName) + ",</p>"
                    + "<p>Hệ thống vừa nhận được yêu cầu đặt lại mật khẩu cho tài khoản AttendanceSys của bạn.</p>"
                    + "<p><a href='" + resetUrl
                    + "' style='display:inline-block;background:#4f46e5;color:#fff;text-decoration:none;padding:12px 18px;border-radius:8px;font-weight:bold;'>Đặt lại mật khẩu</a></p>"
                    + "<p style='font-size:13px;color:#6b7280;'>Liên kết hết hạn sau 30 phút. Nếu bạn không yêu cầu, có thể bỏ qua email này.</p>"
                    + "<p style='font-size:13px;color:#6b7280;word-break:break-all;'>" + resetUrl + "</p>"
                    + "</div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Loi gui email dat lai mat khau: " + e.getMessage());
        }
    }

    // 7. KỊCH BẢN 7: GỬI THƯ CHÀO MỪNG ONBOARDING ĐẾN EMAIL CÁ NHÂN
    public void sendOnboardingWelcomeEmail(
            String personalEmail,
            String fullName,
            String companyEmail,
            String defaultPassword,
            String resetToken,
            String baseUrl) {
        if (personalEmail == null || personalEmail.isBlank()) {
            return;
        }
        try {
            String resetUrl = buildResetUrl(resetToken, baseUrl);
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(personalEmail);
            helper.setSubject("🎉 Chào mừng bạn gia nhập công ty - Thông tin tài khoản AttendanceSys");

            String htmlMsg = "<div style='font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 620px;'>"
                    + "<h2 style='color: #4f46e5;'>Chào mừng " + escapeHtml(fullName) + " gia nhập công ty!</h2>"
                    + "<p>Tài khoản nhân sự của bạn trên hệ thống AttendanceSys đã được khởi tạo thành công.</p>"
                    + "<div style='background-color: #f3f4f6; padding: 16px; border-radius: 8px; margin: 16px 0;'>"
                    + "  <p style='margin: 4px 0;'><b>Email công vụ (Tên đăng nhập):</b> <span style='color: #4f46e5; font-weight: bold;'>" + escapeHtml(companyEmail) + "</span></p>"
                    + "  <p style='margin: 4px 0;'><b>Mật khẩu ban đầu:</b> <span style='color: #e11d48; font-weight: bold;'>" + escapeHtml(defaultPassword != null ? defaultPassword : "123456") + "</span></p>"
                    + "</div>"
                    + "<p>⚠️ <i>Vì lý do bảo mật, vui lòng đăng nhập hoặc bấm nút bên dưới để thiết lập mật khẩu riêng ngay trong lần sử dụng đầu tiên:</i></p>"
                    + "<p><a href='" + resetUrl
                    + "' style='display:inline-block;background:#4f46e5;color:#fff;text-decoration:none;padding:12px 20px;border-radius:8px;font-weight:bold;'>Thiết lập mật khẩu</a></p>"
                    + "<p style='font-size:13px;color:#6b7280;'>Nếu nút không hoạt động, hãy copy đường dẫn sau vào trình duyệt:<br>"
                    + "<span style='word-break:break-all;'>" + resetUrl + "</span></p>"
                    + "<p>Trân trọng,<br><b>Ban Quản Trị Hệ Thống & Bộ phận Nhân sự</b></p>"
                    + "</div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Lỗi gửi email onboarding: " + e.getMessage());
        }
    }

    @Async
    public void sendSupportHandoffEmail(
            String toEmail,
            String assigneeName,
            String requesterName,
            String fieldLabel,
            String summary,
            String currentValue,
            String proposedValue) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(toEmail);
            helper.setSubject("[Trợ lý AI] Yêu cầu hỗ trợ từ " + (requesterName != null ? requesterName : "nhân viên"));

            StringBuilder diffHtml = new StringBuilder();
            if (currentValue != null && !currentValue.isBlank()) {
                diffHtml.append("<p style='margin: 4px 0;'><b>Giá trị hiện tại:</b> ").append(escapeHtml(currentValue)).append("</p>");
            }
            if (proposedValue != null && !proposedValue.isBlank()) {
                diffHtml.append("<p style='margin: 4px 0;'><b>Giá trị đề nghị:</b> <span style='color:#4f46e5;font-weight:bold;'>")
                        .append(escapeHtml(proposedValue)).append("</span></p>");
            }

            String htmlMsg = "<div style='font-family: Arial, sans-serif; line-height: 1.6; color: #333; max-width: 620px;'>"
                    + "<h3 style='color: #4f46e5;'>Xin chào " + escapeHtml(assigneeName != null ? assigneeName : "") + ",</h3>"
                    + "<p>Trợ lý AI vừa chuyển một yêu cầu hỗ trợ cần bạn xem xét:</p>"
                    + "<div style='background-color: #f8fafc; border: 1px solid #e2e8f0; padding: 14px; border-radius: 8px; margin: 14px 0;'>"
                    + "<p style='margin: 4px 0;'><b>Nhân viên yêu cầu:</b> " + escapeHtml(requesterName) + "</p>"
                    + "<p style='margin: 4px 0;'><b>Hạng mục:</b> " + escapeHtml(fieldLabel) + "</p>"
                    + diffHtml
                    + "<p style='margin: 4px 0;'><b>Nội dung:</b> " + escapeHtml(summary) + "</p>"
                    + "</div>"
                    + "<p>Vui lòng mở <b>Trợ lý AI</b> trên hệ thống để cập nhật trực tiếp hoặc xử lý trên trang quản lý.</p>"
                    + "</div>";

            helper.setText(htmlMsg, true);
            mailSender.send(message);
        } catch (Exception e) {
            System.out.println("Bỏ qua lỗi gửi email yêu cầu hỗ trợ: " + e.getMessage());
        }
    }

    private String buildResetUrl(String resetToken, String requestBaseUrl) {
        String configuredBaseUrl = appBaseUrl == null ? "" : appBaseUrl.trim();
        String baseUrl = !configuredBaseUrl.isBlank()
                ? configuredBaseUrl
                : requestBaseUrl;
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://localhost:5173";
        }
        baseUrl = baseUrl.replaceAll("/+$", "");
        return baseUrl + "/reset-password?token="
                + URLEncoder.encode(resetToken, StandardCharsets.UTF_8);
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
