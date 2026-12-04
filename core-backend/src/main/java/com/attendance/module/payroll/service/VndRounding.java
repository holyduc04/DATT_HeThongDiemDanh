package com.attendance.module.payroll.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Round the cumulative amount so segment totals equal the rounded period amount. */
public final class VndRounding {
    private VndRounding() {}
    public static BigDecimal amount(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP);
    }
    public static List<BigDecimal> allocate(List<BigDecimal> amounts) {
        List<BigDecimal> result = new ArrayList<>();
        BigDecimal cumulative = BigDecimal.ZERO, allocated = BigDecimal.ZERO;
        for (BigDecimal value : amounts) {
            cumulative = cumulative.add(value);
            BigDecimal rounded = amount(cumulative);
            result.add(rounded.subtract(allocated));
            allocated = rounded;
        }
        return result;
    }
}
