package com.rikkei.booking.dto;

public record BookingChatRequest(
        String conversationId,
        String message
) {}
