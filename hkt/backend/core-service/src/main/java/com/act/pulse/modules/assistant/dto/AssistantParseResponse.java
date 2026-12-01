package com.act.pulse.modules.assistant.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Kết quả phân loại câu lệnh.
 *
 * <p>{@code intent} chỉ nhận trong allowlist:</p>
 * <ul>
 *   <li>{@code BALANCE} — hỏi số phép còn lại</li>
 *   <li>{@code LEAVE} — muốn tạo đơn nghỉ (kèm {@link LeaveDraft})</li>
 *   <li>{@code LEAVE_TYPES} — tra cứu danh mục loại nghỉ</li>
 *   <li>{@code POLICY} — tra cứu quy chế/nội quy (client gọi /assistant/policy)</li>
 *   <li>{@code MY_TIMESHEET} / {@code MY_STATUS} / {@code MY_SHIFT} — dữ liệu của chính mình</li>
 *   <li>{@code TEAM_SCHEDULE} — lịch nhóm (theo phân quyền)</li>
 *   <li>{@code OUT_OF_SCOPE} — ngoài phạm vi; client hiện câu TỪ CHỐI soạn sẵn</li>
 *   <li>{@code UNAVAILABLE} — chưa cấu hình LLM / lỗi; client giữ gợi ý mặc định</li>
 * </ul>
 * LLM KHÔNG bao giờ trả văn bản tự do — chỉ JSON theo schema này — để chặn lạm dụng.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssistantParseResponse {

    private String intent;
    private LeaveDraft leave;
    /** Tham số tháng dạng YYYY-MM cho các intent tra cứu (nếu người dùng nêu). */
    private String month;

    public static AssistantParseResponse unavailable() {
        return AssistantParseResponse.builder().intent("UNAVAILABLE").build();
    }

    public static AssistantParseResponse outOfScope() {
        return AssistantParseResponse.builder().intent("OUT_OF_SCOPE").build();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LeaveDraft {
        private String startDate;      // ISO yyyy-MM-dd
        private String endDate;        // ISO yyyy-MM-dd
        private boolean halfDay;
        private String halfDayPeriod;  // MORNING | AFTERNOON
        private String leaveType;      // AL | S | CL | ML | NL
        private String reason;
    }
}
