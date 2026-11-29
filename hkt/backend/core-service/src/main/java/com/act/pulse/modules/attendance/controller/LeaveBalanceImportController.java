package com.act.pulse.modules.attendance.controller;

import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.modules.attendance.dto.response.LeaveBalanceImportResultDto;
import com.act.pulse.modules.attendance.service.LeaveBalanceImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequiredArgsConstructor
@Tag(name = "Leave Balance Import", description = "Nhập CSV số dư phép cho nhiều nhân viên")
public class LeaveBalanceImportController {

    private final LeaveBalanceImportService leaveBalanceImportService;

    @GetMapping("/leaves/import-template")
    @Operation(summary = "Tải file CSV mẫu nhập số dư phép")
    public ResponseEntity<byte[]> downloadTemplate() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Pulse_Mau_Nhap_So_Du_Phep.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(leaveBalanceImportService.generateTemplate());
    }

    @PostMapping(value = "/leaves/import-balances", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Xem trước/áp dụng file CSV số dư phép (query apply=true để ghi)")
    public ApiResponse<LeaveBalanceImportResultDto> importBalances(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "apply", defaultValue = "false") boolean apply) {
        LeaveBalanceImportResultDto result = apply
                ? leaveBalanceImportService.apply(file)
                : leaveBalanceImportService.preview(file);
        return ApiResponse.ok(result, apply
                ? "Đã nhập số dư phép từ CSV"
                : "Xem trước nhập số dư phép");
    }
}
