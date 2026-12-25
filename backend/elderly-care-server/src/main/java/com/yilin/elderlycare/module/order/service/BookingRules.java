package com.yilin.elderlycare.module.order.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class BookingRules {
    private BookingRules() {}
    public static final Map<String,List<String>> TASKS = Map.of(
        "CLEANING", List.of("地面清洁","家具擦拭","厨房清洁","卫生间清洁","物品整理","垃圾清理"),
        "BATH", List.of("洗浴协助","洗头协助","更衣协助"),
        "ESCORT", List.of("陪同挂号","陪同候诊","陪同检查","协助取药","办理手续","陪同返回"),
        "MEAL", List.of("确认取餐","配送到达","确认接收"));
    public static int length(String slot) { return "EVENING".equals(slot) ? 180 : 240; }
    public static LocalTime end(String slot) {
        return switch(slot) {
            case "MORNING" -> LocalTime.NOON;
            case "AFTERNOON" -> LocalTime.of(17,30);
            case "EVENING" -> LocalTime.of(21,0);
            default -> throw bad("服务时段不正确");
        };
    }
    public static int available(LocalDate date, String slot, LocalDateTime now) {
        long left = ChronoUnit.MINUTES.between(now, date.atTime(end(slot)));
        return (int)Math.max(0, Math.min(length(slot),left));
    }
    private static BusinessException bad(String message) {return new BusinessException(ResultCode.BAD_REQUEST,message);}
    public static void validate(String category, Map<String,String> data, String slot) {
        if(data==null) return; // 兼容旧客户端通用预约
        if(!TASKS.containsKey(category)) throw bad("此服务使用通用预约");
        String required = switch(category) {
            case "CLEANING" -> "areas,supplies,tasks";
            case "BATH" -> "mobility,present,contact,tasks";
            case "ESCORT" -> "hospital,time,meeting,contact,tasks";
            default -> "period,receiver,tasks";
        };
        if(data.size()>10 || data.values().stream().anyMatch(x->x==null || x.length()>200))
            throw bad("专项服务信息过长");
        for(String key: required.split(",")) if(data.getOrDefault(key,"").isBlank()) throw bad("请补充专项服务信息");
        var tasks = Arrays.asList(data.get("tasks").split("、",-1));
        if(!TASKS.get(category).containsAll(tasks) || new HashSet<>(tasks).size()!=tasks.size())
            throw bad("服务事项不正确");
        if ("MEAL".equals(category)) {
            if (!tasks.containsAll(TASKS.get(category))) throw bad("送餐必须包括取餐、配送和接收确认");
            if (!Set.of("本人接收","家属代收").contains(data.get("receiver"))) throw bad("接收方式不正确");
        }
        if("ESCORT".equals(category)) {
            try {
                LocalTime time=LocalTime.parse(data.get("time"));
                if(time.isBefore(end(slot).minusMinutes(length(slot))) || !time.isBefore(end(slot))) throw bad("就诊时间超出班次");
            } catch(java.time.format.DateTimeParseException ex) {throw bad("就诊时间格式错误");}
        }
        if("MEAL".equals(category) && (!"午餐".equals(data.get("period")) || !"MORNING".equals(slot)))
            throw bad("午餐配送请选择上午班");
    }
}
