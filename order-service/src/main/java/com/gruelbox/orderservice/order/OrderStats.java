package com.gruelbox.orderservice.order;

public record OrderStats(long totalOrders, long pending, long confirmed, long cancelled) {}
