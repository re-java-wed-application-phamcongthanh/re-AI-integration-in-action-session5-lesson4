package com.rikkei.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

@Service
public class BookingTools {

    private static final Logger log = LoggerFactory.getLogger(BookingTools.class);

    @Tool(description = "Tra cứu thông tin và đơn giá các hạng phòng của khách sạn R-Hotels (Standard, Deluxe, Suite, Ocean View).")
    public String getRoomInfo(String roomType) {
        log.info("[TOOL-CALL] getRoomInfo for roomType: {}", roomType);
        if ("Deluxe".equalsIgnoreCase(roomType)) {
            return "Phòng Deluxe: Diện tích 35m2, giường King-size, ban công thoáng đãng. Giá: 1.500.000 VNĐ/đêm.";
        } else if ("Suite".equalsIgnoreCase(roomType) || "Ocean View".equalsIgnoreCase(roomType)) {
            return "Phòng Suite Hướng Biển: Diện tích 55m2, view biển trực diện, bồn tắm sục. Giá: 2.800.000 VNĐ/đêm.";
        }
        return "Phòng Standard: Diện tích 25m2, tiện nghi hiện đại. Giá: 800.000 VNĐ/đêm.";
    }
}
