package com.act.pulse.modules.assistant.controller;

import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.assistant.dto.AssistantComposeRequest;
import com.act.pulse.modules.assistant.dto.AssistantParseRequest;
import com.act.pulse.modules.assistant.dto.AssistantParseResponse;
import com.act.pulse.modules.assistant.service.AssistantAgentService;
import com.act.pulse.modules.assistant.service.AssistantFeatureService;
import com.act.pulse.modules.assistant.service.AssistantLlmService;
import com.act.pulse.modules.assistant.service.AssistantPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Trợ lý ảo: fallback phân loại (LLM) + tra quy chế (grounded). Yêu cầu đăng nhập.
 * Không tạo/duyệt đơn — dữ liệu nghiệp vụ do client lấy từ endpoint có sẵn.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "0. Assistant")
public class AssistantController {

    private final AssistantLlmService assistantLlmService;
    private final AssistantPolicyService assistantPolicyService;
    private final AssistantFeatureService assistantFeatureService;
    private final AssistantAgentService assistantAgentService;

    @GetMapping("/assistant/features")
    @Operation(summary = "Cờ tính năng trợ lý ảo cho client (mọi người dùng đã đăng nhập)")
    public ApiResponse<Map<String, Object>> features() {
        return ApiResponse.ok(Map.of("enabled", assistantFeatureService.isEnabled()), "Cờ tính năng trợ lý ảo");
    }

    @PostMapping("/assistant/parse-intent")
    @Operation(summary = "Phân loại câu lệnh chưa nhận diện bằng LLM (schema chặt, không văn bản tự do)")
    public ApiResponse<AssistantParseResponse> parseIntent(@Valid @RequestBody AssistantParseRequest request) {
        ensureAssistantEnabled();
        return ApiResponse.ok(assistantLlmService.parse(CurrentUser.userId(), request.getText()), "OK");
    }

    @PostMapping("/assistant/policy")
    @Operation(summary = "Tra quy chế/nội quy (grounded từ Rule Engine, không dùng LLM để trả lời)")
    public ApiResponse<Map<String, Object>> policy(@Valid @RequestBody AssistantParseRequest request) {
        ensureAssistantEnabled();
        return ApiResponse.ok(assistantPolicyService.lookup(request.getText()), "OK");
    }

    @PostMapping("/assistant/compose")
    @Operation(summary = "Tổng hợp câu trả lời từ dữ liệu client đã lấy (LLM grounded, không thêm số liệu mới)")
    public ApiResponse<Map<String, Object>> compose(@Valid @RequestBody AssistantComposeRequest request) {
        ensureAssistantEnabled();
        String reply = assistantLlmService.compose(
                CurrentUser.userId(), request.getQuestion(), request.getSnippets());
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("reply", reply);
        out.put("usedLlm", reply != null);
        return ApiResponse.ok(out, "OK");
    }

    @PostMapping("/assistant/chat")
    @Operation(summary = "Trả lời câu hỏi bằng tool read-only (LLM chọn tool, server thực thi — không thao tác ghi)")
    public ApiResponse<Map<String, Object>> chat(@Valid @RequestBody AssistantParseRequest request) {
        ensureAssistantEnabled();
        return ApiResponse.ok(assistantAgentService.ask(CurrentUser.userId(), request.getText()), "OK");
    }

    /** Chặn toàn bộ API trợ lý khi HR/Admin đã tắt tính năng thử nghiệm. */
    private void ensureAssistantEnabled() {
        if (!assistantFeatureService.isEnabled()) {
            throw new AccessDeniedException("Trợ lý ảo đang tắt");
        }
    }
}
