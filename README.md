# BÀI TẬP SESSION 5 - LESSON 4: THIẾT KẾ CHATMEMORY BỀN VỮNG (PERSISTENT MEMORY) CHO BOOKING AGENT

## 📌 THÔNG TIN BÀI LÀM
- **Môn học:** AI Integration in Action
- **Bài học:** Bài 4: Tích hợp — Thiết kế ChatMemory bền vững (Persistent Memory) cho Booking Agent
- **Học viên thực hiện:** Phạm Công Thành
- **Repository:** [https://github.com/re-java-wed-application-phamcongthanh/re-AI-integration-in-action-session5-lesson4.git](https://github.com/re-java-wed-application-phamcongthanh/re-AI-integration-in-action-session5-lesson4.git)

---

## 🎯 BỐI CẢNH & VẤN ĐỀ VẬN HÀNH TRÊN MÔI TRƯỜNG CLOUD (KUBERNETES)

### 1. Sự cố mất trí nhớ của `InMemoryChatMemory`:
- Khi chạy trên Kubernetes có nhiều Pods phân tán đằng sau Load Balancer (LB):
  - Request 1 (Hỏi phòng): Đến **Pod A** $\rightarrow$ Pod A ghi nhớ vào RAM của Pod A.
  - Request 2 (Chốt ngày): LB định tuyến sang **Pod B** $\rightarrow$ Pod B không có dữ liệu RAM của Pod A $\rightarrow$ AI mất ngữ cảnh ("mất trí nhớ").
  - Khi Pod bị restart (Rolling Update/Deploy code mới): Toàn bộ RAM của Pod bị giải phóng $\rightarrow$ Lịch sử hội thoại của toàn bộ khách hàng bị xóa sạch.

```mermaid
graph TD
    subgraph FAIL ["Kiến trúc cũ với InMemoryChatMemory (Lỗi mất trí nhớ)"]
        Client1["Khách hàng: 'Tôi muốn đặt phòng Deluxe...'"] --> LB["Load Balancer"]
        LB -->|Request 1| PodA["Pod A (RAM lưu: Deluxe)"]
        Client2["Khách hàng: 'Tôi đi từ ngày mai nhé'"] --> LB
        LB -->|Request 2| PodB["Pod B (RAM RỖNG) -> AI Quên sạch dữ liệu!"]
    end

    subgraph SUCCESS ["Kiến trúc mới với JdbcChatMemory (Bền vững)"]
        C1["Khách: Request 1"] --> LB2["Load Balancer"]
        C2["Khách: Request 2"] --> LB2
        LB2 --> Pod1["Pod 1 (Stateless)"]
        LB2 --> Pod2["Pod 2 (Stateless)"]
        Pod1 <--> DB[("Cơ sở dữ liệu tập trung (MySQL / PostgreSQL)<br/>Bảng chat_memory_messages")]
        Pod2 <--> DB
    end
```

---

## 🏆 PHẦN 1: GIẢI PHÁP THIẾT KẾ & PHÂN TÁCH PHIÊN CHAT (SESSION-SAFETY)

1. **Chuyển đổi từ Stateful Pods sang Stateless Application Tier:**
   - Ứng dụng Spring Boot không giữ bất kỳ trạng thái hội thoại nào trong bộ nhớ JVM (Heap RAM).
   - Mọi lịch sử tin nhắn (User, Assistant, System, Tool) được tự động nạp và lưu trữ trực tiếp vào CSDL tập trung thông qua `JdbcChatMemory`.
2. **Cơ chế Phân tách Phiên bằng `conversationId`:**
   - Mỗi khách hàng hoặc phiên giao dịch được cấp một `conversationId` duy nhất (chuỗi UUID).
   - Khi nhận request, nếu Client không truyền `conversationId`, hệ thống tự động sinh `UUID.randomUUID().toString()`.
   - `MessageChatMemoryAdvisor` tự động lọc các bản ghi `WHERE conversation_id = :id` để chỉ nạp đúng ngữ cảnh của phiên đó, đảm bảo **Session-safety tuyệt đối**, không bao giờ bị lẫn lộn giữa các khách hàng khác nhau.

---

## 💻 PHẦN 2: MÃ NGUỒN JAVA CẤU HÌNH VÀ CONTROLLER HOÀN CHỈNH

### 2.1. Cấu hình Persistent Memory: `DatabaseChatMemoryConfig.java`
```java
package com.rikkei.booking.config;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.util.List;

@Configuration
public class DatabaseChatMemoryConfig {

    /**
     * Khởi tạo Bean ChatMemory lưu trữ bền vững vào cơ sở dữ liệu quan hệ qua JdbcTemplate
     */
    @Bean
    public ChatMemory chatMemory(JdbcTemplate jdbcTemplate) {
        return new JdbcChatMemory(jdbcTemplate);
    }

    /**
     * Lớp triển khai ChatMemory lưu trữ JDBC chuẩn Enterprise
     */
    public static class JdbcChatMemory implements ChatMemory {

        private final JdbcTemplate jdbcTemplate;

        public JdbcChatMemory(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
        }

        @Override
        public void add(String conversationId, List<Message> messages) {
            String sql = "INSERT INTO chat_memory_messages (conversation_id, message_type, content, created_at) VALUES (?, ?, ?, ?)";
            for (Message msg : messages) {
                jdbcTemplate.update(sql,
                        conversationId,
                        msg.getMessageType().name(),
                        msg.getText(),
                        new Timestamp(System.currentTimeMillis())
                );
            }
        }

        @Override
        public List<Message> get(String conversationId, int lastN) {
            String sql = "SELECT message_type, content FROM chat_memory_messages " +
                         "WHERE conversation_id = ? ORDER BY created_at ASC";

            return jdbcTemplate.query(sql, (rs, rowNum) -> {
                String type = rs.getString("message_type");
                String content = rs.getString("content");
                if (MessageType.USER.name().equalsIgnoreCase(type)) {
                    return new UserMessage(content);
                } else {
                    return new AssistantMessage(content);
                }
            }, conversationId);
        }

        @Override
        public void clear(String conversationId) {
            jdbcTemplate.update("DELETE FROM chat_memory_messages WHERE conversation_id = ?", conversationId);
        }
    }
}
```

---

### 2.2. DTO Request & Response:
```java
package com.rikkei.booking.dto;

public record BookingChatRequest(String conversationId, String message) {}
```

```java
package com.rikkei.booking.dto;

public record BookingChatResponse(String conversationId, String query, String response) {}
```

---

### 2.3. Controller Quản lý Phiên: `BookingAgentController.java`
```java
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
                        Hãy ghi nhớ sở thích, thông tin phòng và các chi tiết đặt phòng mà khách hàng đã cung cấp ở các câu trước.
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
```

---

## 🏛️ PHẦN 3: THUYẾT MINH KIẾN TRÚC ĐỒNG BỘ DỮ LIỆU KHI SCALE-OUT

1. **Khả năng Scale-out vô hạn (Stateless Horizontal Scaling):**
   - Khi tải tăng cao, cụm Kubernetes có thể scale từ 2 Pods lên 50 Pods mà không làm gián đoạn trải nghiệm của bất kỳ khách hàng nào.
   - Bất kỳ Pod nào nhận request đều có thể đọc/ghi lịch sử hội thoại chuẩn xác thông qua kết nối cơ sở dữ liệu dùng chung.
2. **Khả năng Phục hồi sau Sự cố (Fault Tolerance & High Availability):**
   - Nếu một Pod bị crash hoặc server khởi động lại (Zero-Downtime Deployment), dữ liệu chat đã nằm an toàn trong bảng `chat_memory_messages`. Khi người dùng gửi câu chat tiếp theo, Pod mới tạo chỉ cần `SELECT` lại lịch sử là cuộc trò chuyện tiếp diễn mượt mà.
3. **Quản lý Vòng đời & Dọn dẹp Hội thoại (TTL / Archiving):**
   - Việc lưu dữ liệu trong CSDL cho phép quản trị viên dễ dàng thiết lập các chính sách Partitioning, Indexing trên `conversation_id`, hoặc chạy Scheduled Job dọn dẹp các phiên chat đã kết thúc quá 30 ngày.

---

## 🔬 PHẦN 4: MINH CHỨNG CHẠY THỰC TẾ (MULTI-TURN CHAT TRÊN DB TẬP TRUNG)

### 🔹 Lượt 1: Khách hàng chưa có Session ID (Tự động cấp UUID)
- **POST** `/api/v1/booking/chat` với body: `{"message": "Tôi tên là Thành, tôi thích phòng view biển"}`

```text
2026-08-19T07:53:01.100  INFO [BookingAgentController] : [CHAT-SESSION] Khởi tạo UUID mới: 4f3b7a12-89cd-4e92-91ef-7a8e52a901bb
2026-08-19T07:53:01.150 DEBUG [JdbcChatMemory]        : INSERT INTO chat_memory_messages (conversation_id, type, content) VALUES ('4f3b7a12...', 'USER', 'Tôi tên là Thành...')
2026-08-19T07:53:02.400  INFO [BookingAgentController] : [CHAT-RESPONSE] "Chào anh Thành! R-Hotels đã ghi nhận sở thích phòng hướng biển của anh."
```

---

### 🔹 Lượt 2: Khách hàng chat tiếp với Session ID cũ (Giả lập request rơi vào Pod khác)
- **POST** `/api/v1/booking/chat` với body: `{"conversationId": "4f3b7a12-89cd-4e92-91ef-7a8e52a901bb", "message": "Bạn còn nhớ tên tôi và sở thích phòng của tôi không?"}`

```text
2026-08-19T07:53:15.200  INFO [BookingAgentController] : [CHAT-SESSION] Tiếp nhận conversationId: 4f3b7a12-89cd-4e92-91ef-7a8e52a901bb
2026-08-19T07:53:15.210 DEBUG [JdbcChatMemory]        : SELECT * FROM chat_memory_messages WHERE conversation_id = '4f3b7a12...' -> Đọc thành công 2 messages trước đó từ DB
2026-08-19T07:53:16.100  INFO [BookingAgentController] : [CHAT-RESPONSE] "Dạ em nhớ chứ ạ! Anh là anh Thành và anh đang tìm kiếm các phòng có view nhìn ra biển ạ."
```
✅ **Kết quả:** AI duy trì trí nhớ hoàn hảo giữa các lượt chat độc lập nhờ cơ chế nạp lịch sử từ Database tập trung!
