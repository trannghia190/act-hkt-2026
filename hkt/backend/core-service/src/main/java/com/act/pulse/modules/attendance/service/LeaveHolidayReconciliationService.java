package com.act.pulse.modules.attendance.service;

import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.notification.service.NotificationDispatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Đối soát sổ phép khi lịch ngày lễ thay đổi.
 * <p>Số ngày phép của một đơn nghỉ phụ thuộc vào các ngày lễ đang cấu hình tại
 * thời điểm duyệt. Nếu HR thêm/sửa/xóa ngày lễ sau đó, bút toán USED đã ghi
 * không còn đúng. Service này tính lại số ngày thực tế và chỉ ghi phần chênh
 * lệch dưới dạng bút toán ADJUST, giữ nguyên lịch sử để kiểm toán.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaveHolidayReconciliationService {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RequestRepository requestRepository;
    private final LeaveLedgerRepository leaveLedgerRepository;
    private final LeaveQuotaService leaveQuotaService;
    private final NotificationDispatcher notificationDispatcher;

    /**
     * Tính lại các đơn nghỉ đã duyệt giao với khoảng ngày lễ vừa thay đổi.
     *
     * @param changedDates các ngày lễ bị ảnh hưởng (kỳ cũ và kỳ mới khi sửa)
     * @param trigger      mô tả thao tác, ví dụ "thêm ngày lễ 27/11/2026"
     * @return số đơn có sổ phép được điều chỉnh
     */
    public int reconcile(Collection<LocalDate> changedDates, String trigger) {
        if (changedDates == null || changedDates.isEmpty()) return 0;
        LocalDate from = changedDates.stream().min(LocalDate::compareTo).orElse(null);
        LocalDate to = changedDates.stream().max(LocalDate::compareTo).orElse(null);
        if (from == null || to == null) return 0;

        int adjusted = 0;
        for (RequestEntity request : requestRepository.findApprovedLeavesOverlapping(from, to)) {
            try {
                // Mọi loại nghỉ đều có bút toán USED để báo cáo, nên đều cần tính lại;
                // quỹ phép năm chỉ đổi với loại có deductsAnnualLeave.
                if (adjustRequest(request, trigger)) adjusted++;
            } catch (Exception e) {
                // Một đơn lỗi không được chặn thao tác lịch ngày lễ của HR.
                log.warn("Không đối soát được sổ phép cho đơn {}: {}", request.getId(), e.getMessage());
            }
        }
        return adjusted;
    }

    private boolean adjustRequest(RequestEntity request, String trigger) {
        if (request.getWorkDate() == null) return false;

        double targetDays = leaveQuotaService.dayCount(
                request.getWorkDate(), request.getEndDate(), request.getPayload());
        BigDecimal target = BigDecimal.valueOf(-targetDays).setScale(2, RoundingMode.HALF_UP);

        List<LeaveLedgerEntry> entries = new ArrayList<>(
                leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(request.getId()));
        if (entries.isEmpty()) {
            List<LeaveLedgerEntry> legacy = legacyEntries(request);
            if (legacy.size() == 1) {
                // Dữ liệu trước V71: gắn bút toán cũ vào đơn nếu xác định duy nhất.
                LeaveLedgerEntry entry = legacy.get(0);
                entry.setRequestId(request.getId());
                leaveLedgerRepository.save(entry);
                entries.add(entry);
            } else if (legacy.size() > 1) {
                log.warn("Bỏ qua đối soát đơn {} vì có {} bút toán USED cũ không rõ ràng",
                        request.getId(), legacy.size());
                return false;
            } else if (hasAmbiguousLegacyUsage(request)) {
                // Có USED cũ cùng user/loại nghỉ nằm trong khoảng nghỉ nhưng không gắn
                // được vào đơn (effective_date lệch). Cộng thêm ADJUST sẽ trừ đúp.
                log.warn("Bỏ qua đối soát đơn {} vì có bút toán USED cũ chưa gắn không xác định",
                        request.getId());
                return false;
            }
            // legacy rỗng + không có USED cũ trong khoảng: đơn được duyệt với 0 ngày
            // (toàn ngày lễ). Nếu nay ngày lễ bị xóa, target > 0 và cần trừ phần thiếu.
        }

        BigDecimal current = entries.stream()
                .map(LeaveLedgerEntry::getAmount)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal delta = target.subtract(current);
        if (delta.signum() == 0) return false;

        BigDecimal prev = leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(request.getUserId()).stream()
                .map(LeaveLedgerEntry::getAmount)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        UUID actor = CurrentUser.userId();
        String leaveType = request.getLeaveType() == null ? "AL" : request.getLeaveType();
        String range = request.getWorkDate().format(DMY)
                + (request.getEndDate() != null && !request.getEndDate().equals(request.getWorkDate())
                    ? " → " + request.getEndDate().format(DMY) : "");
        String direction = delta.signum() > 0 ? "hoàn lại " : "trừ thêm ";
        String amountText = delta.abs().stripTrailingZeros().toPlainString();

        leaveLedgerRepository.save(LeaveLedgerEntry.builder()
                .userId(request.getUserId())
                .requestId(request.getId())
                .leaveType(leaveType)
                .action("ADJUST")
                .amount(delta)
                .effectiveDate(request.getWorkDate())
                .balanceAfter(prev.add(delta))
                .reason("Điều chỉnh sổ phép do " + trigger + ": đơn " + leaveType + " ngày " + range
                        + " — " + direction + amountText + " ngày")
                .performedBy(actor)
                .performedBySystem(actor == null)
                .build());

        notificationDispatcher.dispatch(
                "LEAVE_LEDGER_ADJUSTED",
                request.getUserId(),
                delta.signum() > 0 ? "Ngày phép được hoàn lại" : "Ngày phép bị điều chỉnh",
                "Đơn nghỉ " + leaveType + " ngày " + range + " được điều chỉnh do " + trigger
                        + ": " + direction + amountText + " ngày phép.",
                "REQUEST",
                "MEDIUM",
                "/attendance/requests",
                null);
        return true;
    }

    /**
     * Bút toán USED cũ chưa có request_id. Chỉ nhận khi khớp duy nhất để tránh
     * gắn nhầm giữa các đơn trùng ngày/loại nghỉ.
     */
    private List<LeaveLedgerEntry> legacyEntries(RequestEntity request) {
        String leaveType = (request.getLeaveType() == null ? "AL" : request.getLeaveType())
                .toUpperCase(Locale.ROOT);
        return leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(request.getUserId()).stream()
                .filter(e -> "USED".equals(e.getAction()))
                .filter(e -> e.getRequestId() == null)
                .filter(e -> e.getEffectiveDate() != null && e.getEffectiveDate().equals(request.getWorkDate()))
                .filter(e -> e.getLeaveType() != null && e.getLeaveType().toUpperCase(Locale.ROOT).equals(leaveType))
                .toList();
    }

    /**
     * Còn bút toán USED cũ chưa gắn đơn nào trong khoảng ngày nghỉ hay không.
     * effective_date lệch work_date (dữ liệu trước V70) nên không khớp legacyEntries,
     * nhưng vẫn có thể là bút toán của đơn này — điều chỉnh thêm sẽ trừ đúp.
     */
    private boolean hasAmbiguousLegacyUsage(RequestEntity request) {
        if (request.getWorkDate() == null) return false;
        LocalDate end = request.getEndDate() == null || request.getEndDate().isBefore(request.getWorkDate())
                ? request.getWorkDate() : request.getEndDate();
        String leaveType = (request.getLeaveType() == null ? "AL" : request.getLeaveType())
                .toUpperCase(Locale.ROOT);
        return leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(request.getUserId()).stream()
                .filter(e -> "USED".equals(e.getAction()))
                .filter(e -> e.getRequestId() == null)
                .filter(e -> e.getEffectiveDate() != null)
                .filter(e -> !e.getEffectiveDate().isBefore(request.getWorkDate()) && !e.getEffectiveDate().isAfter(end))
                .anyMatch(e -> e.getLeaveType() != null
                        && e.getLeaveType().toUpperCase(Locale.ROOT).equals(leaveType));
    }
}
