package com.attendance.module.workday.adapter.out;

import com.attendance.module.workday.port.out.ClockPort;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
public class SystemClockAdapter implements ClockPort {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Override
    public LocalDate today() {
        return LocalDate.now(VN_ZONE);
    }

    @Override
    public LocalDateTime now() {
        return LocalDateTime.now(VN_ZONE);
    }
}
