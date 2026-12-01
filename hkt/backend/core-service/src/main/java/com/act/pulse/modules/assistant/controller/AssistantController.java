package com.act.pulse.modules.assistant.controller;

import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.assistant.dto.AssistantParseRequest;
import com.act.pulse.modules.assistant.dto.AssistantParseResponse;
import com.act.pulse.modules.assistant.service.AssistantLlmService;
import com.act.pulse.modules.assistant.service.AssistantPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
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

    @PostMapping("/assistant/parse-intent")
    @Operation(summary = "Phân loại câu lệnh chưa nhận diện bằng LLM (schema chặt, không văn bản tự do)")
    public ApiResponse<AssistantParseResponse> parseIntent(@RequestBody AssistantParseRequest request) {
        return ApiResponse.ok(assistantLlmService.parse(CurrentUser.userId(), request.getText()), "OK");
    }

    @PostMapping("/assistant/policy")
    @Operation(summary = "Tra quy chế/nội quy (grounded từ Rule Engine, không dùng LLM để trả lời)")
    public ApiResponse<Map<String, Object>> policy(@RequestBody AssistantParseRequest request) {
        return ApiResponse.ok(assistantPolicyService.lookup(request.getText()), "OK");
    }
}
