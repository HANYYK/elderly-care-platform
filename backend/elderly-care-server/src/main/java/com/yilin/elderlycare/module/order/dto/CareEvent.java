package com.yilin.elderlycare.module.order.dto;

import java.time.LocalDateTime;

public record CareEvent(Long orderId, String itemName, String kind, LocalDateTime occurredAt) {}
