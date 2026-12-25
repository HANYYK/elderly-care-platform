package com.yilin.elderlycare;

import com.yilin.elderlycare.module.order.service.*;
import com.yilin.elderlycare.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ServiceRulesTest {
    @Test void mealCannotOmitDeliveryConfirmation() {
        var detail = new java.util.HashMap<>(Map.of("period","午餐","receiver","本人接收","tasks","确认取餐、配送到达"));
        assertThrows(BusinessException.class,()->BookingRules.validate("MEAL",detail,"MORNING"));
        detail.put("tasks","确认取餐、配送到达、确认接收");
        BookingRules.validate("MEAL",detail,"MORNING");
        assertThrows(BusinessException.class,()->BookingRules.validate("MEAL",detail,"EVENING"));
        detail.put("receiver","其他");
        assertThrows(BusinessException.class,()->BookingRules.validate("MEAL",detail,"MORNING"));
    }
    @Test void endAndDurationBoundaries() {
        LocalDate date=LocalDate.of(2027,1,2);
        assertEquals(0,BookingRules.available(date,"MORNING",date.atTime(12,0)));
        assertEquals(30,BookingRules.available(date,"MORNING",date.atTime(11,30)));
        assertEquals(0,BookingRules.available(date,"AFTERNOON",date.atTime(17,30)));
        assertEquals(180,BookingRules.available(date,"EVENING",date.atTime(8,0)));
        assertEquals(0,BookingRules.available(date,"EVENING",date.atTime(21,0)));
    }
    @Test void escortMustMatchShift() {
        var detail=Map.of("hospital","测试医院","time","10:45","meeting","医院","contact","测试联系人","tasks","陪同检查");
        BookingRules.validate("ESCORT",detail,"MORNING");
        assertThrows(BusinessException.class,()->BookingRules.validate("ESCORT",detail,"EVENING"));
    }
    @Test void scoresHaveSixVariableFactors() {
        var s=new StaffMetrics.Stats(240,0,0,0,0,0,0,0,0,0).scores(1,1);
        assertEquals(6,s.size());
        assertEquals(82,s.values().stream().mapToDouble(Number::doubleValue).sum(),0.001);
        assertEquals(10,new StaffMetrics.Stats(240,120,0,30,0,0,0,0,0,0).scores(.5,.5).get("服务熟悉").intValue());
    }
    @Test void levelIndexHandlesNullAndUnknownSafely() {
        assertEquals(0, StaffRecommendService.resolveLevelIndex(null, "JUNIOR"));
        assertEquals(0, StaffRecommendService.resolveLevelIndex("  ", "JUNIOR"));
        assertEquals(0, StaffRecommendService.resolveLevelIndex("UNKNOWN_LEVEL", "JUNIOR"));
        assertEquals(1, StaffRecommendService.resolveLevelIndex(null, "STANDARD"));
        assertEquals(2, StaffRecommendService.resolveLevelIndex("senior", "JUNIOR"));
        assertEquals(3, StaffRecommendService.resolveLevelIndex("EXPERT", "JUNIOR"));
    }
}
