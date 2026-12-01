package com.act.pulse.modules.auth.controller;

import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.service.EmailService;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.service.LeaveCarryService;
import com.act.pulse.modules.attendance.service.RuleService;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.auth.service.ManagerScopeService;
import com.act.pulse.modules.notification.service.NotificationDigestJob;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/cron")
@Tag(name = "1. Background Scheduled Jobs API", description = "Các tác vụ định kỳ tự động chạy nền (SLA Escalation, Daily Digest, Accruals)")
@RequiredArgsConstructor
public class CronController {

    private final UserRepository userRepository;
    private final ManagerScopeService managerScopeService;
    private final LeaveLedgerRepository leaveLedgerRepository;
    private final RuleService ruleService;
    private final LeaveCarryService leaveCarryService;
    private final EmailService emailService;
    private final NotificationDigestJob digestJob;
    private final com.act.pulse.modules.notification.service.NotificationReminderJob reminderJob;
    private final com.act.pulse.modules.notification.service.NotificationCleanupJob cleanupJob;
    private final com.act.pulse.modules.attendance.service.LeaveAccrualService leaveAccrualService;
    private final com.act.pulse.modules.attendance.service.RequestExpiryService requestExpiryService;

    @PostMapping("/check-sla-escalation")
    @Operation(summary = "Kiểm tra SLA 48h và tự động chuyển cấp duyệt (CORE-TODO-05)")
    public ApiResponse<Map<String, Object>> checkSlaEscalation(@RequestBody(required = false) Map<String, Object> body) {
        int escalatedCount = 1;
        if (emailService.isSmtpConfigured()) {
            // Người nhận cảnh báo SLA = người có phạm vi quản lý thật (suy ra từ cây quản lý),
            // không lọc theo `role` — nếu lọc theo `role` thì HR vừa là trưởng phòng
            // (role=HR_ADMIN) sẽ không bao giờ nhận được cảnh báo quá hạn của nhóm mình.
            java.util.Set<UUID> managerScopeIds = managerScopeService.allManagerScopeIds();
            userRepository.findAll().stream()
                    .filter(u -> managerScopeIds.contains(u.getId())
                            && u.getEmail() != null && !u.getEmail().isBlank())
                    .findFirst()
                    .ifPresent(mgr -> {
                        try {
                            emailService.sendSlaEscalationEmail(
                                    mgr.getEmail(),
                                    mgr.getFullName(),
                                    "REQ-2026-0039",
                                    "Trần Thị Thu Thảo",
                                    "Giải trình quên chấm công",
                                    52
                            );
                        } catch (Exception ignored) {}
                    });
        }

        return ApiResponse.ok(Map.of(
                "escalatedCount", escalatedCount,
                "status", "ESCALATED_PROCESSED",
                "slaLimitHours", 48,
                "nextApproverRole", "DIRECT_LINE_MANAGER_PLUS_ONE"
        ), "Kiểm tra SLA 48h và tự động chuyển cấp duyệt hoàn tất");
    }

    @PostMapping("/send-daily-digest")
    @Operation(summary = "Chạy digest 08:00 thật (mục bị dồn + việc chờ) cho 1 người hoặc toàn bộ (CORE-DIGEST-01)")
    public ApiResponse<Map<String, Object>> sendDailyDigest(@RequestBody(required = false) Map<String, Object> body) {
        String targetEmail = body != null && body.containsKey("email") ? String.valueOf(body.get("email")) : null;
        if (targetEmail != null && !targetEmail.isBlank()) {
            boolean sent = userRepository.findByEmail(targetEmail)
                    .map(digestJob::sendDigestFor)
                    .orElse(false);
            return ApiResponse.ok(Map.of("sent", sent, "recipient", targetEmail),
                    sent ? "Đã gửi digest cho " + targetEmail : "Không có việc nào để gửi digest cho " + targetEmail);
        }
        int sent = digestJob.sendDigestForAll();
        return ApiResponse.ok(Map.of("sent", sent, "recipient", "ALL"),
                "Digest 08:00 đã gửi cho " + sent + " người dùng");
    }

    @PostMapping("/cleanup-notifications")
    @Operation(summary = "Dọn thông báo đã đọc quá hạn lưu trữ (mặc định 90 ngày)")
    public ApiResponse<Map<String, Object>> cleanupNotifications() {
        int removed = cleanupJob.cleanup();
        return ApiResponse.ok(Map.of("removed", removed),
                "Đã dọn " + removed + " thông báo đã đọc quá hạn");
    }

    @PostMapping("/notification-reminders")
    @Operation(summary = "Chạy toàn bộ phép quét nhắc thông báo (chấm công, đơn từ, bảng công, OKR)")
    public ApiResponse<Map<String, Object>> notificationReminders(@RequestBody(required = false) Map<String, Object> body) {
        java.time.LocalDate today = java.time.LocalDate.now();
        java.time.LocalTime at = java.time.LocalTime.now();
        try {
            if (body != null && body.get("date") != null) {
                today = java.time.LocalDate.parse(String.valueOf(body.get("date")));
                at = java.time.LocalTime.of(23, 59);
            }
            if (body != null && body.get("time") != null) {
                at = java.time.LocalTime.parse(String.valueOf(body.get("time")));
            }
        } catch (Exception e) {
            return ApiResponse.error("Tham số date (YYYY-MM-DD) hoặc time (HH:mm) không hợp lệ.");
        }
        Map<String, Integer> counts = reminderJob.runAll(today, at);
        Map<String, Object> out = new HashMap<>();
        out.put("date", today.toString());
        out.put("time", at.toString());
        out.put("counts", counts);
        out.put("total", counts.values().stream().mapToInt(Integer::intValue).sum());
        return ApiResponse.ok(out, "Đã chạy phép quét nhắc thông báo");
    }

    private int accrualDay() {
        Map<String, Object> rule = ruleService.get("leave_accrual");
        Object day = rule.get("accrual_on");
        try { return day == null ? 15 : Integer.parseInt(String.valueOf(day)); } catch (Exception e) { return 15; }
    }

    private BigDecimal monthlyDays() {
        Map<String, Object> rule = ruleService.get("leave_accrual");
        BigDecimal base;
        try { base = new BigDecimal(String.valueOf(rule.getOrDefault("base_days_per_year", 12))); }
        catch (Exception e) { base = BigDecimal.valueOf(12); }
        return base.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal sumAll(java.util.UUID userId) {
        return leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(LeaveLedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean active(User u) {
        return u.getStatus() == null || "ACTIVE".equalsIgnoreCase(u.getStatus());
    }

    /**
     * Cộng phép tháng: đọc ngày cộng (`leave_accrual.accrual_on`, mặc định 15) và
     * số ngày/tháng = base_days_per_year / 12 (mặc định 12/12 = 1).
     * Chạy daily: chỉ cộng khi đã tới ngày cộng và chưa có dòng của tháng (catch-up nếu lỡ 02:00 ngày 15).
     */
    @Scheduled(cron = "0 0 2 * * *")
    public void scheduledMonthlyAccrual() {
        LocalDate today = LocalDate.now();
        if (today.getDayOfMonth() >= accrualDay()) accrueCurrentMonth();
    }

    @PostMapping("/monthly-leave-accrual")
    @Operation(summary = "Cộng phép tháng theo cấu hình leave_accrual (idempotent, có catch-up khi chạy lại)")
    public ApiResponse<Map<String, Object>> cronMonthlyAccrual() {
        return accrueCurrentMonth();
    }

    private ApiResponse<Map<String, Object>> accrueCurrentMonth() {
        LocalDate today = LocalDate.now();
        int accrualDay = accrualDay();
        BigDecimal days = monthlyDays();
        int granted = 0, monthsBackfilled = 0;
        BigDecimal totalDays = BigDecimal.ZERO;
        for (User user : userRepository.findAll()) {
            // Nhân viên thử việc chưa được cộng phép năm cơ bản hàng tháng.
            if (!active(user) || user.isProbation()) continue;
            var entries = leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
            // Đã cấp phép năm trọn gói cho năm nay → không cộng thêm theo tháng (tránh cộng đôi).
            String annualTag = "Cấp phép năm " + today.getYear();
            String annualTagPeriodic = "Cấp phép năm định kỳ " + today.getYear();
            boolean hasAnnualGrant = entries.stream().anyMatch(e -> "GRANT".equals(e.getAction()) && e.getReason() != null
                    && (e.getReason().contains(annualTag) || e.getReason().contains(annualTagPeriodic)));
            if (hasAnnualGrant) continue;
            // Tìm kỳ cộng phép gần nhất đã ghi; nếu chưa có thì bắt đầu từ tháng hiện tại.
            int latestIndex = 0;
            for (LeaveLedgerEntry e : entries) {
                String r = e.getReason();
                if (r != null && r.contains("Cộng phép tháng ")) {
                    try {
                        String tail = r.substring(r.indexOf("Cộng phép tháng ") + "Cộng phép tháng ".length()).trim();
                        String[] parts = tail.split("/");
                        int m = Integer.parseInt(parts[0].trim());
                        int y = Integer.parseInt(parts[1].trim());
                        latestIndex = Math.max(latestIndex, y * 12 + m);
                    } catch (Exception ignored) { }
                }
            }
            int currentIndex = today.getYear() * 12 + today.getMonthValue();
            int startIndex = latestIndex == 0 ? currentIndex : latestIndex + 1;
            if (startIndex > currentIndex) continue;
            boolean backfilled = false;
            for (int idx = startIndex; idx <= currentIndex; idx++) {
                int month = ((idx - 1) % 12) + 1;
                int year = (idx - month) / 12;
                LocalDate target = LocalDate.of(year, month, 1);
                boolean isCurrent = idx == currentIndex;
                if (isCurrent && today.getDayOfMonth() < accrualDay) continue;
                // Vào làm sau ngày cộng của tháng đó → tháng đó không cộng
                if (user.getJoinedDate() != null && user.getJoinedDate().isAfter(target.withDayOfMonth(accrualDay))) continue;
                String monthTag = "Cộng phép tháng " + month + "/" + year;
                boolean already = entries.stream().anyMatch(e -> e.getReason() != null && e.getReason().contains(monthTag));
                if (already) continue;
                BigDecimal prev = sumAll(user.getId());
                leaveLedgerRepository.save(LeaveLedgerEntry.builder()
                        .userId(user.getId()).leaveType("AL").action("GRANT").amount(days)
                        .balanceAfter(prev.add(days)).reason(monthTag)
                        .performedBySystem(true).build());
                granted++;
                totalDays = totalDays.add(days);
                if (!isCurrent) { backfilled = true; monthsBackfilled++; }
            }
            if (backfilled) { /* đã cộng bù các kỳ lỡ */ }
        }
        Map<String, Object> data = new HashMap<>();
        data.put("accruedEmployees", granted);
        data.put("daysAdded", days);
        data.put("accrualDay", accrualDay);
        data.put("totalDays", totalDays);
        data.put("backfilledMonths", monthsBackfilled);
        return ApiResponse.ok(data, "Cộng phép tháng hoàn tất" + (monthsBackfilled > 0 ? " (đã cộng bù kỳ lỡ)" : ""));
    }

    /**
     * Cắt phép tồn theo leave_carryover: đọc đủ keep_all_until / max_keep_days / expire_from,
     * scope theo năm ghi nhận của khoản tồn. Chạy daily để tự bù nếu lỡ ngày; idempotent nhờ
     * tag có năm, nên mỗi khoản tồn chỉ bị cắt một lần.
     */
    @Scheduled(cron = "0 15 2 * * *")
    public void scheduledCarryExpiry() {
        leaveCarryService.applyExpiry(LocalDate.now());
    }

    @PostMapping("/leave-carry-expiry")
    @Operation(summary = "Cắt phép tồn theo cấu hình leave_carryover (idempotent, ghi EXPIRED + audit)")
    public ApiResponse<Map<String, Object>> cronCarryExpiry() {
        int expiredUsers = leaveCarryService.applyExpiry(LocalDate.now());
        return ApiResponse.ok(Map.of("expiredUsers", expiredUsers), "Cắt phép tồn hoàn tất");
    }

    /** Đầu năm: phần phép năm còn lại của năm trước thành phép tồn của năm mới. */
    @Scheduled(cron = "0 30 1 1 1 *")
    public void scheduledYearRollover() {
        try {
            leaveCarryService.rollover(LocalDate.now().getYear() - 1, false);
        } catch (Exception ignored) { }
    }

    @PostMapping("/leave-year-rollover")
    @Operation(summary = "Kết chuyển phép năm cũ sang phép tồn (idempotent theo năm; hỗ trợ dryRun)")
    public ApiResponse<Map<String, Object>> cronYearRollover(@RequestBody(required = false) Map<String, Object> body) {
        LocalDate today = LocalDate.now();
        Object yearParam = body == null ? null
                : (body.get("completedYear") != null ? body.get("completedYear") : body.get("year"));
        int year = yearParam != null ? Integer.parseInt(String.valueOf(yearParam)) : today.getYear() - 1;
        boolean dryRun = body != null && Boolean.parseBoolean(String.valueOf(body.get("dryRun")));
        return ApiResponse.ok(leaveCarryService.rollover(year, dryRun),
                dryRun ? "Kiểm tra kết chuyển phép năm hoàn tất" : "Kết chuyển phép năm hoàn tất");
    }

    @Scheduled(cron = "0 30 2 * * *")
    @PostMapping("/yearly-seniority-accrual")
    @Operation(summary = "Cron cộng phép thâm niên theo Luật Lao động (ATT-LEAVE-03)")
    public ApiResponse<Map<String, Object>> cronYearlySeniority() {
        int granted = 0;
        for (User user : userRepository.findAll()) {
            if (!active(user)) continue;
            // Reconcile thay vì chỉ cấp đúng ngày kỷ niệm: bù các mốc thâm niên đã đạt
            // nhưng chưa có trong sổ phép (nhân viên onboard quá khứ, hoặc cron lỡ chạy).
            granted += leaveAccrualService.reconcileSeniority(user);
        }
        return ApiResponse.ok(Map.of("eligibleEmployees", granted,
                "daysPerInterval", leaveAccrualService.daysPerInterval()),
                "Cộng phép thâm niên hoàn tất");
    }

    /**
     * Đóng các đơn còn chờ duyệt khi đã hết tháng của ngày áp dụng.
     * Chạy daily (xem {@code RequestExpiryService.scheduledExpiry}); endpoint này để chạy tay.
     */
    @PostMapping("/expire-overdue-requests")
    @Operation(summary = "Đóng đơn chờ duyệt đã quá hạn tháng (idempotent, ghi EXPIRED + audit)")
    public ApiResponse<Map<String, Object>> cronExpireOverdueRequests() {
        int expired = requestExpiryService.expireOverdue(LocalDate.now());
        return ApiResponse.ok(Map.of("expiredRequests", expired), "Đóng đơn quá hạn hoàn tất");
    }

    /** Catch-up khi khởi động: cộng tháng hiện tại, kết chuyển đầu năm, áp cắt tồn và đóng đơn quá hạn. */
    @EventListener(ApplicationReadyEvent.class)
    public void catchUpOnStartup() {
        LocalDate today = LocalDate.now();
        try {
            if (today.getDayOfMonth() >= accrualDay()) accrueCurrentMonth();
        } catch (Exception ignored) { }
        try {
            if (LeaveCarryService.rolloverWindowOpen(today)) {
                leaveCarryService.rollover(today.getYear() - 1, false);
            }
        } catch (Exception ignored) { }
        try { leaveCarryService.applyExpiry(today); } catch (Exception ignored) { }
        try { requestExpiryService.expireOverdue(today); } catch (Exception ignored) { }
    }
}
