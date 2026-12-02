package com.act.pulse.modules.assistant.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Yêu cầu tổng hợp câu trả lời từ dữ liệu client ĐÃ lấy (grounded).
 * LLM chỉ được diễn đạt lại các snippet được cung cấp, không thêm số liệu mới.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssistantComposeRequest {

    /** Câu hỏi gốc của người dùng. */
    private String question;
    /** Các mẩu dữ liệu tra cứu đã lấy từ endpoint có sẵn. */
    private List<Snippet> snippets;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Snippet {
        private String label;
        private String text;
    }
}
