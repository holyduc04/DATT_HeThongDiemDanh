package com.attendance.service;

import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class LocationService {

    private static final double COMPANY_LAT = 21.01839650660064;
    private static final double COMPANY_LNG = 105.80957065556404;
    private static final double ALLOWED_RADIUS_METERS = 100.0;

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
        String latStr = payload.get("lat");
        String lngStr = payload.get("lng");

        if (latStr == null || lngStr == null || latStr.isEmpty() || lngStr.isEmpty()) {
            return "Lỗi: Không lấy được vị trí GPS. Vui lòng bật định vị trên trình duyệt!";
        }

        try {
            double lat = Double.parseDouble(latStr);
            double lng = Double.parseDouble(lngStr);
            double distance = calculateDistance(COMPANY_LAT, COMPANY_LNG, lat, lng);
            if (distance > ALLOWED_RADIUS_METERS) {
                long roundedDistance = Math.round(distance);
                return actionName + " thất bại: Bạn đang cách công ty "
                        + roundedDistance + "m. Bán kính cho phép là " + ALLOWED_RADIUS_METERS + "m.";
            }
            return null;
        } catch (NumberFormatException e) {
            return "Lỗi: Định dạng tọa độ GPS không hợp lệ!";
        }
    }
}
