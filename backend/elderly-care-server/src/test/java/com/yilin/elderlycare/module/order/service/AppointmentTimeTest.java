package com.yilin.elderlycare.module.order.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 预约时段边界时间校验单元测试
 */
class AppointmentTimeTest {
    @Test
    void rejectsSlotAtItsEndTimeAndAllowsNextDay() {
        LocalDate today = LocalDate.of(2026, 12, 25);
        assertEquals(0, BookingRules.available(today, "MORNING", LocalDateTime.of(2026, 12, 25, 12, 0)));
        assertEquals(0, BookingRules.available(today, "AFTERNOON", LocalDateTime.of(2026, 12, 25, 17, 30)));
        assertEquals(0, BookingRules.available(today, "EVENING", LocalDateTime.of(2026, 12, 25, 21, 0)));
        assertTrue(BookingRules.available(today, "MORNING", LocalDateTime.of(2026, 12, 25, 11, 59)) >= 1);
        assertEquals(240, BookingRules.available(today.plusDays(1), "MORNING", LocalDateTime.of(2026, 12, 25, 21, 0)));
    }
}
