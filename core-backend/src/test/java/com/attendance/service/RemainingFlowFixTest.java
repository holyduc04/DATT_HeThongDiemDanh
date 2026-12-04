package com.attendance.service;

import com.attendance.module.auth.service.RoleDomainPermissionPolicy;
import com.attendance.module.auth.service.RoleDomainPermissionPolicy.Grant;
import com.attendance.module.payroll.service.VndRounding;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RemainingFlowFixTest {
    @Test void workbookPreservesHistoricalFractionalAmounts() throws Exception {
        var dto=com.attendance.module.payroll.dto.PayrollResponseDTO.builder()
                .fullName("QA").baseSalary(new BigDecimal("100.11")).finalSalary(new BigDecimal("95.24")).build();
        var stream=new com.attendance.module.system.service.ExcelExportService().exportPayrollReport(List.of(dto),10,2026);
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(stream)) {
            assertEquals(100.11,book.getSheetAt(0).getRow(3).getCell(4).getNumericCellValue(),0.00001);
            assertEquals(95.24,book.getSheetAt(0).getRow(3).getCell(16).getNumericCellValue(),0.00001);
        }
    }
    @Test void cumulativeRoundingAvoidsDailyBiasAndPreservesSegments() {
        var parts = Collections.nCopies(27, new BigDecimal("370370.37"));
        var result = VndRounding.allocate(parts);
        assertEquals(new BigDecimal("10000000"), result.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        assertTrue(result.stream().allMatch(x -> x.scale() == 0 && x.signum() >= 0));
        assertEquals(List.of(new BigDecimal("1"),new BigDecimal("0")), VndRounding.allocate(List.of(new BigDecimal("0.50"),new BigDecimal("0.49"))));
    }
    @Test void hrUpdatesAndCeoKeyInitializationAreExactAppointments() {
        for(String role: Set.of("ROLE_ADMIN","ROLE_STAFF","ROLE_INTERN","ROLE_MANAGER","ROLE_DIRECTOR"))
            for(String domain:Set.of("HR","PAYROLL","BUSINESS","TECH","GENERAL"))
                for(int level=0;level<=2;level++) {
                    var g=RoleDomainPermissionPolicy.managementGrants(role,domain,level);
                    assertEquals(role.equals("ROLE_MANAGER") && domain.equals("HR") && level==1,g.contains(new Grant("user:update","SCOPE_TENANT")));
                    assertEquals(role.equals("ROLE_MANAGER") && domain.equals("HR") && level==1,g.contains(new Grant("user:delete","SCOPE_TENANT")));
                    assertEquals(role.equals("ROLE_DIRECTOR") && domain.equals("GENERAL") && level==2,g.contains(new Grant("bank:config","SCOPE_TENANT")));
                }
    }
}
