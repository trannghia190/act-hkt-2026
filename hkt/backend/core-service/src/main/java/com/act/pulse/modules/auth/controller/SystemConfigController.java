package com.act.pulse.modules.auth.controller;

import com.act.pulse.common.security.Roles;
import com.act.pulse.common.entity.SystemConfig;
import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.common.service.SystemConfigService;
import com.act.pulse.modules.assistant.service.AssistantFeatureService;
import com.act.pulse.modules.assistant.service.AssistantLlmConfigService;
import com.act.pulse.modules.assistant.service.AssistantLlmService;
import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/admin/system-config")
@RequiredArgsConstructor
@Tag(name = "System Configuration", description = "Quản lý cấu hình hệ thống tập trung (Domain Host, Base URL)")
public class SystemConfigController {

    private final SystemConfigService systemConfigService;
    private final AuditLogRepository auditLogRepository;
    private final AssistantLlmConfigService llmConfigService;
    private final AssistantLlmService assistantLlmService;
    private final AssistantFeatureService assistantFeatureService;

    @Data
    public static class UpdateDomainRequest {
        private String domainHost;
        private String reason;
    }

    @Data
    public static class UpdateLlmRequest {
        private Boolean enabled;
        private String baseUrl;
        private String model;
        private String apiKey;
        private Long timeoutSeconds;
        private String reason;
    }

    @Data
    public static class UpdateAssistantFeatureRequest {
        private Boolean enabled;
        private String reason;
    }

    @GetMapping("/domain")
    @Operation(summary = "Lấy thông tin cấu hình Domain Host hiện tại của hệ thống (Chỉ dành cho Admin & HR)")
    public ApiResponse<Map<String, Object>> getDomainHostConfig() {
        checkAdminOrHr();
        SystemConfig config = systemConfigService.getDomainHostConfig();
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("domainHost", systemConfigService.getDomainHost());
        res.put("defaultHost", SystemConfigService.DEFAULT_DOMAIN_HOST);
        res.put("configKey", config.getConfigKey());
        res.put("description", config.getDescription());
        res.put("updatedBy", config.getUpdatedBy());
        res.put("updatedAt", config.getUpdatedAt());
        return ApiResponse.ok(res, "Thông tin cấu hình Domain Host");
    }

    @PostMapping("/domain")
    @Operation(summary = "Cập nhật Domain Host mới của hệ thống (Chỉ dành cho Admin & HR)")
    public ApiResponse<Map<String, Object>> updateDomainHost(@RequestBody UpdateDomainRequest request) {
        checkAdminOrHr();
        if (request == null || request.getDomainHost() == null || request.getDomainHost().trim().isBlank()) {
            throw new IllegalArgumentException("Vui lòng cung cấp URL Domain Host hợp lệ (ví dụ: https://hrm.ascendtech.vn)");
        }

        String oldHost = systemConfigService.getDomainHost();
        String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode()
                : (CurrentUser.role() != null ? CurrentUser.role() : "SYSTEM");

        SystemConfig saved = systemConfigService.updateDomainHost(request.getDomainHost(), actor);

        try {
            AuditLog audit = AuditLog.builder()
                    .action("UPDATE_DOMAIN_HOST")
                    .entityName("SYSTEM_CONFIG")
                    .entityId("SYSTEM_DOMAIN_HOST")
                    .userId(CurrentUser.userId())
                    .userCode(actor)
                    .userName(actor)
                    .oldValue("Domain cũ: " + oldHost)
                    .newValue("Domain mới: " + saved.getConfigValue())
                    .reason(request.getReason() != null && !request.getReason().isBlank()
                            ? request.getReason().trim()
                            : "Cập nhật domain host điều hướng hệ thống (Admin/HR)")
                    .ipAddress("127.0.0.1")
                    .build();
            auditLogRepository.save(audit);
        } catch (Exception ex) {
            log.warn("Không thể ghi audit log cập nhật domain: {}", ex.getMessage());
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("domainHost", saved.getConfigValue());
        res.put("previousHost", oldHost);
        res.put("updatedBy", saved.getUpdatedBy());
        res.put("updatedAt", saved.getUpdatedAt());

        return ApiResponse.ok(res, "Đã cập nhật Domain Host hệ thống thành công: " + saved.getConfigValue());
    }

    @GetMapping("/public-domain")
    @Operation(summary = "Lấy Domain Host công khai hiện tại để các màn hình hiển thị liên kết chính xác")
    public ApiResponse<Map<String, String>> getPublicDomain() {
        return ApiResponse.ok(
                Map.of("domainHost", systemConfigService.getDomainHost()),
                "Domain host hiện tại"
        );
    }

    // ── Cấu hình LLM cho trợ lý ảo (HR/Admin) ────────────────────────────────

    @GetMapping("/llm")
    @Operation(summary = "Lấy cấu hình LLM của trợ lý ảo (API key đã được mask)")
    public ApiResponse<Map<String, Object>> getLlmConfig() {
        checkAdminOrHr();
        return ApiResponse.ok(llmConfigService.maskedView(), "Cấu hình LLM của trợ lý ảo");
    }

    @PutMapping("/llm")
    @Operation(summary = "Cập nhật cấu hình LLM cho trợ lý ảo (HR/Admin)")
    public ApiResponse<Map<String, Object>> updateLlmConfig(@RequestBody UpdateLlmRequest request) {
        checkAdminOrHr();
        String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode()
                : (CurrentUser.role() != null ? CurrentUser.role() : "SYSTEM");

        llmConfigService.update(new AssistantLlmConfigService.UpdateRequest(
                request.getEnabled(), request.getBaseUrl(), request.getModel(),
                request.getApiKey(), request.getTimeoutSeconds(), request.getReason()), actor);

        try {
            AuditLog audit = AuditLog.builder()
                    .action("UPDATE_LLM_CONFIG")
                    .entityName("SYSTEM_CONFIG")
                    .entityId("LLM_CONFIG")
                    .userId(CurrentUser.userId())
                    .userCode(actor)
                    .userName(actor)
                    .newValue("Đã cập nhật cấu hình LLM của trợ lý ảo (API key được mask)")
                    .reason(request.getReason() != null ? request.getReason() : "Cấu hình LLM trợ lý ảo")
                    .build();
            auditLogRepository.save(audit);
        } catch (Exception e) {
            log.warn("Không ghi được audit log cấu hình LLM: {}", e.getMessage());
        }

        return ApiResponse.ok(llmConfigService.maskedView(), "Đã lưu cấu hình LLM");
    }

    @PostMapping("/llm/test")
    @Operation(summary = "Kiểm tra kết nối tới nhà cung cấp LLM đã cấu hình")
    public ApiResponse<Map<String, Object>> testLlmConfig() {
        checkAdminOrHr();
        return ApiResponse.ok(assistantLlmService.testConnection(), "Kết quả kiểm tra kết nối LLM");
    }

    // ── Cờ bật/tắt trợ lý ảo (tính năng thử nghiệm) ──────────────────────────

    @GetMapping("/assistant")
    @Operation(summary = "Lấy trạng thái bật/tắt trợ lý ảo (tính năng thử nghiệm)")
    public ApiResponse<Map<String, Object>> getAssistantFeature() {
        checkAdminOrHr();
        return ApiResponse.ok(assistantFeatureService.view(), "Trạng thái trợ lý ảo");
    }

    @PutMapping("/assistant")
    @Operation(summary = "Bật/tắt trợ lý ảo cho toàn hệ thống (HR/Admin)")
    public ApiResponse<Map<String, Object>> updateAssistantFeature(@RequestBody UpdateAssistantFeatureRequest request) {
        checkAdminOrHr();
        if (request == null || request.getEnabled() == null) {
            throw new IllegalArgumentException("Vui lòng cung cấp trạng thái bật/tắt trợ lý ảo");
        }
        String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode()
                : (CurrentUser.role() != null ? CurrentUser.role() : "SYSTEM");

        assistantFeatureService.update(request.getEnabled(), actor);

        try {
            AuditLog audit = AuditLog.builder()
                    .action("UPDATE_ASSISTANT_FEATURE")
                    .entityName("SYSTEM_CONFIG")
                    .entityId(AssistantFeatureService.KEY_ENABLED)
                    .userId(CurrentUser.userId())
                    .userCode(actor)
                    .userName(actor)
                    .newValue(request.getEnabled() ? "Bật trợ lý ảo (tính năng thử nghiệm)" : "Tắt trợ lý ảo")
                    .reason(request.getReason() != null ? request.getReason() : "Bật/tắt trợ lý ảo")
                    .build();
            auditLogRepository.save(audit);
        } catch (Exception e) {
            log.warn("Không ghi được audit log bật/tắt trợ lý ảo: {}", e.getMessage());
        }

        return ApiResponse.ok(assistantFeatureService.view(), "Đã cập nhật trạng thái trợ lý ảo");
    }

    private void checkAdminOrHr() {
        String role = CurrentUser.role();
        boolean isHrOrAdmin = Roles.isHrLike(role);
        if (!isHrOrAdmin) {
            throw new AccessDeniedException("Chỉ HR hoặc Quản trị viên mới có quyền xem và cấu hình Domain Host hệ thống.");
        }
    }
}
