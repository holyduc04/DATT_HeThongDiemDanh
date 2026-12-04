package com.attendance.service;
import com.attendance.module.system.service.ReportService;
import com.attendance.module.system.service.ExcelExportService;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.*;
import java.sql.Date;
import static org.mockito.Mockito.*;
@ExtendWith(MockitoExtension.class)
class ReportExportFilterTest {
    @InjectMocks ReportService service;
    @Mock AttendanceRepository records;
    @Mock ExcelExportService excel;
    @Test void attendanceExportFiltersRecordedShiftEvenWhenUserDefaultDiffers() throws Exception {
        var shift=new Shift();shift.setId(5L);
        var record=Attendance.builder().user(User.builder().id(1L).build()).shift(shift).build();
        var start=Date.valueOf("2026-10-01");var end=Date.valueOf("2026-10-31");
        when(records.findByDateBetweenAndUserIdIn(start,end,Set.of(1L))).thenReturn(List.of(record));
        service.exportAttendanceReport(start,end,null,5L,1L,Set.of(1L));
        verify(excel).exportAttendanceReport(List.of(record));
        service.exportAttendanceReport(start,end,null,6L,1L,Set.of(1L));
        verify(excel).exportAttendanceReport(List.of());
    }
}
