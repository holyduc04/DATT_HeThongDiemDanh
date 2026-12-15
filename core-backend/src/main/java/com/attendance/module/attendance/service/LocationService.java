package com.attendance.module.attendance.service;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.system.service.SystemConfigService;

import org.springframework.beans.factory.annotation.Autowired;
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

    // Công tắc bỏ qua GPS (mặc định đọc động từ bảng system_configs -> key gps_check_required;
    // fallback về giá trị mặc định nếu chạy unit test không có DB).
    @Value("${attendance.geofence.required:true}")
    private boolean gpsRequired = true;

    @Autowired(required = false)
    private SystemConfigService systemConfigService;

    private boolean isGpsCheckRequired() {
        return systemConfigService != null
                ? systemConfigService.getBoolean("gps_check_required", gpsRequired)
                : gpsRequired;
    }

    private double getDefaultRadiusMeters() {
        return systemConfigService != null
                ? systemConfigService.getDouble("gps_default_radius_meters", allowedRadiusMeters)
                : allowedRadiusMeters;
    }

    private double getDefaultAccuracyToleranceMeters() {
        return systemConfigService != null
                ? systemConfigService.getDouble("gps_accuracy_tolerance_meters", 50.0)
                : 50.0;
    }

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
        if (!isGpsCheckRequired()) {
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
            double effectiveRadius = getDefaultRadiusMeters();
            double distance = calculateDistance(companyLat, companyLng, lat, lng);
            if (distance > effectiveRadius) {
                long roundedDistance = Math.round(distance);
                return actionName + " thất bại: Bạn đang cách công ty "
                        + roundedDistance + "m. Bán kính cho phép là " + effectiveRadius + "m.";
            }
            return null;
        } catch (NumberFormatException e) {
            return "Lỗi: Định dạng tọa độ GPS không hợp lệ!";
        }
    }

    /**
     * Xác thực vị trí và IP đối với một Chi nhánh cụ thể theo cấu hình đa cơ sở.
     */
    public String validateBranchLocation(Branch branch, Map<String, String> payload, String clientIp, String actionName) {
        if (!isGpsCheckRequired()) {
            return null;
        }
        if (branch == null || branch.getLatitude() == null || branch.getLongitude() == null) {
            return validateGps(payload != null ? payload : Map.of(), actionName);
        }

        String mode = branch.getVerificationMode() != null ? branch.getVerificationMode() : "GPS_OR_IP";
        boolean isGpsValid = false;
        boolean hasGpsInput = false;
        Double measuredDistanceMeters = null;
        double baseRadius = branch.getRadiusMeters() != null ? branch.getRadiusMeters() : getDefaultRadiusMeters();
        double allowedDistanceMeters = baseRadius;
        boolean isIpValid = isIpAllowed(clientIp, branch.getAllowedIpRanges());

        // 2. Kiểm tra GPS
        String latStr = payload != null ? payload.get("lat") : null;
        String lngStr = payload != null ? payload.get("lng") : null;
        String accStr = payload != null ? payload.get("accuracy") : null;

        if (latStr != null && lngStr != null && !latStr.isEmpty() && !lngStr.isEmpty()) {
            hasGpsInput = true;
            try {
                double lat = Double.parseDouble(latStr);
                double lng = Double.parseDouble(lngStr);
                double accuracy = accStr != null && !accStr.isEmpty() ? Double.parseDouble(accStr) : 0.0;

                double maxAcc = branch.getMaxAllowedAccuracy() != null ? branch.getMaxAllowedAccuracy() : 150.0;
                if (accuracy > maxAcc) {
                    if ("GPS_ONLY".equals(mode) || "GPS_AND_IP".equals(mode) || (!isIpValid && "GPS_OR_IP".equals(mode))) {
                        return "Sai số GPS quá lớn (" + Math.round(accuracy) + "m > " + Math.round(maxAcc)
                                + "m). Vui lòng di chuyển ra nơi thoáng đãng hoặc kết nối Wi-Fi văn phòng.";
                    }
                }

                double distance = calculateDistance(branch.getLatitude(), branch.getLongitude(), lat, lng);
                double tolerance = branch.getAccuracyToleranceMeters() != null ? branch.getAccuracyToleranceMeters() : getDefaultAccuracyToleranceMeters();
                allowedDistanceMeters = baseRadius + Math.min(accuracy * 0.5, tolerance);
                measuredDistanceMeters = distance;

                isGpsValid = distance <= allowedDistanceMeters;
            } catch (NumberFormatException e) {
                if ("GPS_ONLY".equals(mode) || "GPS_AND_IP".equals(mode) || (!isIpValid && "GPS_OR_IP".equals(mode))) {
                    return "Lỗi: Định dạng tọa độ GPS không hợp lệ!";
                }
            }
        }

        String branchName = branch.getBranchName() != null ? branch.getBranchName() : "chi nhánh";
        switch (mode) {
            case "GPS_ONLY":
                if (!isGpsValid) {
                    return formatOutOfBranchGpsMessage(actionName, branchName, hasGpsInput, measuredDistanceMeters, allowedDistanceMeters, null);
                }
                break;
            case "IP_ONLY":
                if (!isIpValid) {
                    return actionName + " thất bại: Địa chỉ IP không thuộc danh sách cho phép của chi nhánh " + branchName + ".";
                }
                break;
            case "GPS_AND_IP":
                if (!isGpsValid || !isIpValid) {
                    return formatOutOfBranchGpsMessage(actionName, branchName, hasGpsInput, measuredDistanceMeters, allowedDistanceMeters,
                            "Yêu cầu cả GPS hợp lệ và kết nối Wi-Fi/LAN của chi nhánh " + branchName + ".");
                }
                break;
            case "GPS_OR_IP":
            default:
                if (!isGpsValid && !isIpValid) {
                    return formatOutOfBranchGpsMessage(actionName, branchName, hasGpsInput, measuredDistanceMeters, allowedDistanceMeters,
                            "IP mạng hiện tại cũng không thuộc chi nhánh " + branchName + ".");
                }
                break;
        }

        return null;
    }

    private String formatOutOfBranchGpsMessage(
            String actionName,
            String branchName,
            boolean hasGpsInput,
            Double measuredDistanceMeters,
            double allowedDistanceMeters,
            String extraReason) {
        if (!hasGpsInput) {
            return "Lỗi: Không lấy được vị trí GPS. Vui lòng bật định vị trên trình duyệt!";
        }
        if (measuredDistanceMeters != null) {
            return actionName + " thất bại: Bạn đang cách " + branchName + " "
                    + Math.round(measuredDistanceMeters) + "m (bán kính cho phép "
                    + Math.round(allowedDistanceMeters) + "m)."
                    + (extraReason != null && !extraReason.isBlank() ? " " + extraReason : "");
        }
        return actionName + " thất bại: Vị trí GPS không hợp lệ đối với chi nhánh " + branchName + ".";
    }

    private boolean isIpAllowed(String clientIp, String allowedIpRanges) {
        if (clientIp == null || clientIp.isBlank() || allowedIpRanges == null || allowedIpRanges.isBlank()) {
            return false;
        }
        String normalizedClient = clientIp.trim();
        for (String rawRange : allowedIpRanges.split(",")) {
            String range = rawRange.trim();
            if (range.isEmpty()) {
                continue;
            }
            if (range.equalsIgnoreCase(normalizedClient)) {
                return true;
            }
            if (range.contains("/") && matchesIpv4Cidr(normalizedClient, range)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesIpv4Cidr(String ip, String cidr) {
        try {
            String[] parts = cidr.split("/", 2);
            int prefix = Integer.parseInt(parts[1].trim());
            if (prefix < 0 || prefix > 32) {
                return false;
            }
            byte[] targetBytes = java.net.InetAddress.getByName(ip).getAddress();
            byte[] networkBytes = java.net.InetAddress.getByName(parts[0].trim()).getAddress();
            if (targetBytes.length != 4 || networkBytes.length != 4) {
                return false;
            }
            int mask = prefix == 0 ? 0 : (0xFFFFFFFF << (32 - prefix));
            int targetInt = ((targetBytes[0] & 0xFF) << 24)
                    | ((targetBytes[1] & 0xFF) << 16)
                    | ((targetBytes[2] & 0xFF) << 8)
                    | (targetBytes[3] & 0xFF);
            int networkInt = ((networkBytes[0] & 0xFF) << 24)
                    | ((networkBytes[1] & 0xFF) << 16)
                    | ((networkBytes[2] & 0xFF) << 8)
                    | (networkBytes[3] & 0xFF);
            return (targetInt & mask) == (networkInt & mask);
        } catch (Exception ignored) {
            return false;
        }
    }
}
