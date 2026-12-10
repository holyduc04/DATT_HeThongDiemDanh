package com.attendance.module.attendance.service;

import com.attendance.module.auth.model.Branch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocationServiceTest {

    private LocationService locationService;

    @BeforeEach
    void setUp() {
        locationService = new LocationService();
        ReflectionTestUtils.setField(locationService, "gpsRequired", true);
        ReflectionTestUtils.setField(locationService, "companyLat", 21.01839650660064);
        ReflectionTestUtils.setField(locationService, "companyLng", 105.80957065556404);
        ReflectionTestUtils.setField(locationService, "allowedRadiusMeters", 100.0);
    }

    @Test
    void validateBranchLocation_AcceptsCoordinatesWithinUpdatedBranchRadius() {
        Branch branch = Branch.builder()
                .id(8L)
                .branchName("Chi nhánh Hà Nội thử nghiệm")
                .latitude(20.979848)
                .longitude(105.780347)
                .radiusMeters(100.0)
                .maxAllowedAccuracy(150.0)
                .accuracyToleranceMeters(50.0)
                .verificationMode("GPS_OR_IP")
                .allowedIpRanges("192.168.4.0/24")
                .build();

        String error = locationService.validateBranchLocation(
                branch,
                Map.of("lat", "20.979850", "lng", "105.780350"),
                "203.113.1.10",
                "Check-in"
        );

        assertNull(error);
    }

    @Test
    void validateBranchLocation_RejectsOutsideBranchRadiusWithBranchDistanceDetails() {
        Branch branch = Branch.builder()
                .id(8L)
                .branchName("Chi nhánh Hà Nội thử nghiệm")
                .latitude(20.979848)
                .longitude(105.780347)
                .radiusMeters(100.0)
                .maxAllowedAccuracy(150.0)
                .accuracyToleranceMeters(50.0)
                .verificationMode("GPS_ONLY")
                .build();

        String error = locationService.validateBranchLocation(
                branch,
                Map.of("lat", "20.985000", "lng", "105.780347"),
                "203.113.1.10",
                "Check-in"
        );

        assertTrue(error != null && error.contains("Chi nhánh Hà Nội thử nghiệm") && error.contains("bán kính cho phép 100m"));
    }

    @Test
    void validateBranchLocation_AllowsIpv4CidrInGpsOrIpMode() {
        Branch branch = Branch.builder()
                .id(8L)
                .branchName("Chi nhánh Hà Nội thử nghiệm")
                .latitude(20.979848)
                .longitude(105.780347)
                .radiusMeters(100.0)
                .verificationMode("GPS_OR_IP")
                .allowedIpRanges("192.168.4.0/24")
                .build();

        String error = locationService.validateBranchLocation(
                branch,
                Map.of(),
                "192.168.4.42",
                "Check-in"
        );

        assertNull(error);
    }

    @Test
    void validateBranchLocation_FallsBackToDefaultCompanyGpsWhenBranchHasNoCoordinates() {
        Branch branchWithoutGps = Branch.builder()
                .id(99L)
                .branchName("Chi nhánh chưa cấu hình")
                .build();

        String pass = locationService.validateBranchLocation(
                branchWithoutGps,
                Map.of("lat", "21.0183965", "lng", "105.8095707"),
                null,
                "Check-in"
        );
        String fail = locationService.validateBranchLocation(
                branchWithoutGps,
                Map.of("lat", "20.979848", "lng", "105.780347"),
                null,
                "Check-in"
        );

        assertNull(pass);
        assertTrue(fail != null && fail.contains("Bán kính cho phép là 100.0m"));
    }
}
