package com.rikkei.booking.controller;

import com.rikkei.booking.dto.BookingChatRequest;
import com.rikkei.booking.dto.BookingChatResponse;
import com.rikkei.booking.service.BookingTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static org.springframework.ai.chat.client.advisor.AbstractChatMemoryAdvisor.CHAT_MEMORY_CONVERSATION_ID_KEY;

@RestController
@RequestMapping("/api/v1/booking")
@CrossOrigin(origins = "*")
public class BookingAgentController {

    private static final Logger log = LoggerFactory.getLogger(BookingAgentController.class);

    private final ChatClient chatClient;

    public BookingAgentController(ChatModel chatModel, ChatMemory chatMemory, BookingTools bookingTools) {
        // Cấu hình ChatClient gắn kết trực tiếp với JdbcChatMemory qua MessageChatMemoryAdvisor
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem("""
                        Bạn là trợ lý đặt phòng khách sạn R-Hotels thông minh.
                        Hãy luôn nhớ tên khách hàng, sở thích, loại phòng và các chi tiết thảo luận ở các lượt chat trước.
                        """)
                .defaultAdvisors(new MessageChatMemoryAdvisor(chatMemory))
                .defaultTools(bookingTools)
                .build();
    }

    @PostMapping("/chat")
    public ResponseEntity<BookingChatResponse> chat(@RequestBody BookingChatRequest request) {
        // Phòng thủ: Tự động khởi tạo UUID nếu Client không truyền conversationId
        String conversationId = (request.conversationId() != null && !request.conversationId().trim().isEmpty())
                ? request.conversationId().trim()
                : UUID.randomUUID().toString();

        log.info("[CHAT-SESSION] ConversationId: {} | User message: '{}'", conversationId, request.message());

        // Thực thi gọi AI với context được liên kết qua CHAT_MEMORY_CONVERSATION_ID_KEY
        String aiResponse = this.chatClient.prompt()
                .advisors(a -> a.param(CHAT_MEMORY_CONVERSATION_ID_KEY, conversationId))
                .user(request.message())
                .call()
                .content();

        log.info("[CHAT-RESPONSE] Hoàn tất phản hồi cho Session: {}", conversationId);

        return ResponseEntity.ok(new BookingChatResponse(conversationId, request.message(), aiResponse));
    }
}
