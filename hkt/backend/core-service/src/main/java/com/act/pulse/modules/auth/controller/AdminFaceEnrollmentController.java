package com.act.pulse.modules.auth.controller;

import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.modules.auth.dto.response.FaceEnrollmentRequestDto;
import com.act.pulse.modules.auth.dto.response.FaceIdentityDto;
import com.act.pulse.modules.auth.service.FaceEnrollmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Màn HR duyệt đăng ký khuôn mặt (S27b).
 * <p>Đã được bảo vệ bởi SecurityConfig: {@code /admin/**} chỉ ADMIN/HR_ADMIN.</p>
 */
@RestController
@RequestMapping("/admin/face-enrollments")
@RequiredArgsConstructor
@Tag(name = "HR duyệt khuôn mặt", description = "Duyệt/từ chối yêu cầu đăng ký khuôn mặt trước khi cho phép chấm công")
public class AdminFaceEnrollmentController {

    private final FaceEnrollmentService faceEnrollmentService;

    @GetMapping
    @Operation(summary = "Danh sách yêu cầu đăng ký khuôn mặt (mặc định: chờ duyệt)")
    public ApiResponse<List<FaceEnrollmentRequestDto>> list(
            @RequestParam(required = false) String status) {
        return ApiResponse.ok(faceEnrollmentService.list(status), "Danh sách yêu cầu đăng ký khuôn mặt");
    }

    @GetMapping("/pending-count")
    @Operation(summary = "Số hồ sơ đang chờ duyệt — dùng cho badge menu HR")
    public ApiResponse<Map<String, Long>> pendingCount() {
        return ApiResponse.ok(Map.of("count", faceEnrollmentService.pendingCount()),
                "Số yêu cầu chờ duyệt");
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Duyệt yêu cầu — kích hoạt khuôn mặt để chấm công")
    public ApiResponse<FaceEnrollmentRequestDto> approve(@PathVariable UUID id) {
        return ApiResponse.ok(faceEnrollmentService.approve(id), "Đã duyệt khuôn mặt nhân viên");
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Từ chối yêu cầu kèm lý do")
    public ApiResponse<FaceEnrollmentRequestDto> reject(@PathVariable UUID id,
                                                        @RequestBody Map<String, String> body) {
        String reason = body != null ? body.get("reason") : null;
        return ApiResponse.ok(faceEnrollmentService.reject(id, reason), "Đã từ chối yêu cầu đăng ký khuôn mặt");
    }

    @GetMapping("/profiles")
    @Operation(summary = "Danh sách hồ sơ khuôn mặt đang active — chỉ HR/ADMIN")
    public ApiResponse<List<FaceIdentityDto>> profiles() {
        return ApiResponse.ok(faceEnrollmentService.listActiveProfiles(), "Danh sách hồ sơ khuôn mặt đã nạp");
    }

    @DeleteMapping("/profiles/{employeeCode}")
    @Operation(summary = "Xoá / đặt lại hồ sơ khuôn mặt của một nhân viên — chỉ HR/ADMIN")
    public ApiResponse<Boolean> resetProfile(@PathVariable String employeeCode) {
        boolean ok = faceEnrollmentService.resetProfile(employeeCode);
        return ApiResponse.ok(ok, "Đã xoá hồ sơ khuôn mặt cho nhân viên: " + employeeCode);
    }
}
