package com.rikkei.booking.config;

import org.springframework.ai.chat.memory.ChatMemory;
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
