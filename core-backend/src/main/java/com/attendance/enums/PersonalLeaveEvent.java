package com.attendance.enums;

/** Những sự kiện nghỉ việc riêng hưởng nguyên lương theo Bộ luật Lao động Điều 115. */
public enum PersonalLeaveEvent {
    SELF_MARRIAGE(3),
    CHILD_MARRIAGE(1),
    PARENT_SPOUSE_CHILD_DEATH(3);

    private final int maximumDays;

    PersonalLeaveEvent(int maximumDays) {
        this.maximumDays = maximumDays;
    }

    public int maximumDays() {
        return maximumDays;
    }
}
