package com.act.pulse.modules.attendance.entity;

import com.act.pulse.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Số dư phép HR nhập tay từ CSV — baseline tuyệt đối cho một nhân viên trong một năm.
 * <p>{@link com.act.pulse.modules.attendance.service.LeaveBalanceService} ưu tiên snapshot
 * rồi cộng/trừ tiếp các bút toán sổ phép phát sinh sau {@link #importedAt}. Nhờ vậy HR có
 * thể ghi đè cả "đã dùng" (thứ vốn chỉ tăng trong sổ append-only) và giữ phép tồn sau mốc
 * cắt 01/07 mà không phải tạo bút toán giả.</p>
 */
@Entity
@Table(name = "leave_balance_snapshot",
        uniqueConstraints = @UniqueConstraint(name = "uq_leave_balance_snapshot_user_year",
                columnNames = {"user_id", "year"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveBalanceSnapshot extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "year", nullable = false)
    private Integer year;

    @Column(name = "used_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal usedDays;

    @Column(name = "carried_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal carriedDays;

    @Column(name = "total_remaining_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal totalRemainingDays;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Column(name = "imported_by")
    private UUID importedBy;

    @Column(name = "imported_at", nullable = false)
    private LocalDateTime importedAt;

    /**
     * Số dư trong file tính đến hết ngày này. NULL = file chốt đúng lúc nhập (mốc cũ).
     */
    @Column(name = "cutoff_date")
    private LocalDate cutoffDate;

    /**
     * Mốc so sánh: bút toán sinh ra từ mốc này trở đi mới được cộng/trừ tiếp vào số dư đầu kỳ.
     * Ngày chốt là "tính đến hết ngày", nên mốc là đầu ngày kế tiếp — file chốt 20/11 mà
     * nhập ngày 29/11 sẽ vẫn cộng các đơn duyệt trong 21–29/11.
     */
    public LocalDateTime movementAnchor() {
        if (cutoffDate == null) return importedAt;
        return cutoffDate.plusDays(1).atStartOfDay();
    }
}
