package com.act.pulse.modules.assistant.dto;

import jakarta.validation.constraints.Size;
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
    @Size(max = 500, message = "Câu hỏi tối đa 500 ký tự")
    private String question;
    /** Các mẩu dữ liệu tra cứu đã lấy từ endpoint có sẵn (tối đa 10). */
    @Size(max = 10, message = "Tối đa 10 mẩu dữ liệu")
    private List<Snippet> snippets;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Snippet {
        @Size(max = 200, message = "Nhãn tối đa 200 ký tự")
        private String label;
        @Size(max = 1000, message = "Nội dung tối đa 1000 ký tự")
        private String text;
    }
}
