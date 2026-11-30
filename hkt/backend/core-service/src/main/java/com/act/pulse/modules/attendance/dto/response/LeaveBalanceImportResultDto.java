package com.act.pulse.modules.attendance.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Kết quả đọc/áp dụng file CSV số dư phép.
 * <p>{@code applied=false} là bản xem trước: so sánh số hiện tại với số trong file,
 * không ghi gì. {@code rows} chỉ chứa dòng hợp lệ; {@code errors} là dòng bị loại.</p>
 */
public record LeaveBalanceImportResultDto(
        int totalRows,
        int successCount,
        int errorCount,
        boolean applied,
        List<RowResult> rows,
        List<RowError> errors) {

    /** Một dòng hợp lệ: số hiện tại (trước import) và số đích lấy từ file. */
    public record RowResult(
            int rowNumber,
            String employeeCode,
            String fullName,
            String teamName,
            BigDecimal currentUsed,
            BigDecimal currentCarried,
            BigDecimal currentRemaining,
            BigDecimal targetUsed,
            BigDecimal targetCarried,
            BigDecimal targetRemaining,
            BigDecimal targetAnnualRemaining,
            LocalDate cutoffDate,
            boolean nameMatches,
            List<String> warnings) { }

    /** Một dòng bị loại — không import dòng này. */
    public record RowError(
            int rowNumber,
            String employeeCode,
            String fullName,
            String message) { }
}
