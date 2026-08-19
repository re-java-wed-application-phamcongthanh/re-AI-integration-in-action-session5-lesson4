package com.rikkei.booking.dto;

public record BookingChatResponse(
        String conversationId,
        String query,
        String response
) {}
