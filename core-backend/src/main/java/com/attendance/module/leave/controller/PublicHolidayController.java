package com.attendance.module.leave.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.leave.dto.PublicHolidayDTO;
import com.attendance.module.leave.service.PublicHolidayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/public-holidays")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "Public Holiday Management", description = "APIs quản lý danh mục lịch nghỉ Lễ / Tết toàn quốc")
public class PublicHolidayController {

    private final PublicHolidayService holidayService;

    @GetMapping
    @Operation(summary = "Lấy danh sách các ngày nghỉ Lễ / Tết (hỗ trợ lọc activeOnly)")
    public ResponseEntity<ApiResponse<List<PublicHolidayDTO.Response>>> getHolidays(
            @RequestParam(name = "activeOnly", defaultValue = "false") boolean activeOnly) {
        List<PublicHolidayDTO.Response> list = activeOnly ? holidayService.getActiveHolidays() : holidayService.getAllHolidays();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ngày nghỉ lễ thành công", list));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Lấy chi tiết ngày nghỉ lễ theo ID")
    public ResponseEntity<ApiResponse<PublicHolidayDTO.Response>> getHolidayById(@PathVariable("id") Long id) {
        PublicHolidayDTO.Response item = holidayService.getHolidayById(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết ngày lễ thành công", item));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('holiday:manage')")
    @Operation(summary = "Thêm mới ngày nghỉ Lễ / Tết (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<PublicHolidayDTO.Response>> createHoliday(
            @Valid @RequestBody PublicHolidayDTO.Request request) {
        PublicHolidayDTO.Response created = holidayService.createHoliday(request);
        return ResponseEntity.ok(ApiResponse.success("Tạo ngày nghỉ lễ thành công", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('holiday:manage')")
    @Operation(summary = "Cập nhật ngày nghỉ Lễ / Tết (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<PublicHolidayDTO.Response>> updateHoliday(
            @PathVariable("id") Long id,
            @Valid @RequestBody PublicHolidayDTO.Request request) {
        PublicHolidayDTO.Response updated = holidayService.updateHoliday(id, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật ngày nghỉ lễ thành công", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('holiday:manage')")
    @Operation(summary = "Xóa ngày nghỉ Lễ / Tết (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<Void>> deleteHoliday(@PathVariable("id") Long id) {
        holidayService.deleteHoliday(id);
        return ResponseEntity.ok(ApiResponse.success("Xóa ngày nghỉ lễ thành công", null));
    }
}
