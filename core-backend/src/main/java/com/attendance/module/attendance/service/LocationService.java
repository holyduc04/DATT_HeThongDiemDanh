package com.attendance.module.attendance.service;

import com.attendance.module.auth.model.Branch;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class LocationService {

    @Value("${attendance.geofence.lat:21.01839650660064}")
    private double companyLat;

    @Value("${attendance.geofence.lng:105.80957065556404}")
    private double companyLng;

    @Value("${attendance.geofence.radius-meters:100.0}")
    private double allowedRadiusMeters;

    // Công tắc bỏ qua GPS (phục vụ test face / chấm công từ xa).
    // Production để true để giữ hàng rào địa lý.
    @Value("${attendance.geofence.required:true}")
    private boolean gpsRequired;

    public double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371;
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);

        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                        * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c * 1000;
    }

    /**
     * Validates GPS coordinates.
     * @return error message if invalid, or null if valid.
     */
    public String validateGps(Map<String, String> payload, String actionName) {
        if (!gpsRequired) {
            return null;
        }

        String latStr = payload.get("lat");
        String lngStr = payload.get("lng");

        if (latStr == null || lngStr == null || latStr.isEmpty() || lngStr.isEmpty()) {
            return "Lỗi: Không lấy được vị trí GPS. Vui lòng bật định vị trên trình duyệt!";
        }

        try {
            double lat = Double.parseDouble(latStr);
            double lng = Double.parseDouble(lngStr);
            double distance = calculateDistance(companyLat, companyLng, lat, lng);
            if (distance > allowedRadiusMeters) {
                long roundedDistance = Math.round(distance);
                return actionName + " thất bại: Bạn đang cách công ty "
                        + roundedDistance + "m. Bán kính cho phép là " + allowedRadiusMeters + "m.";
            }
            return null;
        } catch (NumberFormatException e) {
            return "Lỗi: Định dạng tọa độ GPS không hợp lệ!";
        }
    }

    /**
     * Xác thực vị trí và IP đối với một Chi nhánh cụ thể theo cấu hình đa cơ sở.
     */
    public String validateBranchLocation(com.attendance.module.auth.model.Branch branch, Map<String, String> payload, String clientIp, String actionName) {
        if (!gpsRequired || branch == null) {
            return null;
        }

        String mode = branch.getVerificationMode() != null ? branch.getVerificationMode() : "GPS_OR_IP";
        boolean isGpsValid = false;
        boolean isIpValid = false;

        // 1. Kiểm tra IP mạng văn phòng
        if (clientIp != null && branch.getAllowedIpRanges() != null && !branch.getAllowedIpRanges().isBlank()) {
            for (String range : branch.getAllowedIpRanges().split(",")) {
                if (range.trim().equalsIgnoreCase(clientIp.trim())) {
                    isIpValid = true;
                    break;
                }
            }
        }

        // 2. Kiểm tra GPS
        String latStr = payload != null ? payload.get("lat") : null;
        String lngStr = payload != null ? payload.get("lng") : null;
        String accStr = payload != null ? payload.get("accuracy") : null;

        if (latStr != null && lngStr != null && !latStr.isEmpty() && !lngStr.isEmpty()) {
            try {
                double lat = Double.parseDouble(latStr);
                double lng = Double.parseDouble(lngStr);
                double accuracy = accStr != null && !accStr.isEmpty() ? Double.parseDouble(accStr) : 0.0;

                double maxAcc = branch.getMaxAllowedAccuracy() != null ? branch.getMaxAllowedAccuracy() : 150.0;
                if (accuracy > maxAcc) {
                    if ("GPS_ONLY".equals(mode) || "GPS_AND_IP".equals(mode) || (!isIpValid && "GPS_OR_IP".equals(mode))) {
                        return "Sai số GPS quá lớn (" + Math.round(accuracy) + "m > " + Math.round(maxAcc) + "m). Vui lòng di chuyển ra nơi thoáng đãng hoặc kết nối Wi-Fi văn phòng.";
                    }
                }

                double distance = calculateDistance(branch.getLatitude(), branch.getLongitude(), lat, lng);
                double tolerance = branch.getAccuracyToleranceMeters() != null ? branch.getAccuracyToleranceMeters() : 50.0;
                double allowedDistance = (branch.getRadiusMeters() != null ? branch.getRadiusMeters() : 100.0) + Math.min(accuracy * 0.5, tolerance);

                isGpsValid = distance <= allowedDistance;
            } catch (NumberFormatException ignored) {}
        }

        switch (mode) {
            case "GPS_ONLY":
                if (!isGpsValid) {
                    return actionName + " thất bại: Vị trí GPS nằm ngoài bán kính cho phép của chi nhánh " + branch.getBranchName();
                }
                break;
            case "IP_ONLY":
                if (!isIpValid) {
                    return actionName + " thất bại: Địa chỉ IP không thuộc danh sách cho phép của chi nhánh " + branch.getBranchName();
                }
                break;
            case "GPS_AND_IP":
                if (!isGpsValid || !isIpValid) {
                    return actionName + " thất bại: Yêu cầu cả GPS hợp lệ và kết nối Wi-Fi/LAN của chi nhánh " + branch.getBranchName();
                }
                break;
            case "GPS_OR_IP":
            default:
                if (!isGpsValid && !isIpValid) {
                    return actionName + " thất bại: Vị trí ngoài bán kính và IP không thuộc chi nhánh " + branch.getBranchName();
                }
                break;
        }

        return null;
    }
}
