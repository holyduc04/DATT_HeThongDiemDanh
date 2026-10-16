package com.attendance.enums;

/** Base contract for status enums persisted by enum name. */
public interface PersistedStatus {
    /** So sánh nội bộ giữa hai enum trạng thái, không qua chuỗi persistence. */
    default boolean matches(PersistedStatus persistedStatus) {
        return this.equals(persistedStatus);
    }

    default boolean matches(String persistedValue) {
        return persistedValue != null && ((Enum<?>) this).name().equals(persistedValue);
    }

    default String value() {
        return ((Enum<?>) this).name();
    }
}
