package com.attendance.module.workday.port.out;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Outbound Port: cung cấp thời gian hệ thống (tách rời để test đơn vị thuần Java dễ dàng).
 */
public interface ClockPort {

    LocalDate today();

    LocalDateTime now();
}
