package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Một nguồn duy nhất cho phép tồn: cron cắt tồn, số dư hiển thị và nhắc việc đều đi qua đây.
 * <p>Logic tính nằm ở {@link LeaveCarryCalculator} (thuần, test được); service này lo
 * đọc rule, đọc sổ và ghi bút toán EXPIRED / kết chuyển phép năm.</p>
 */
@Service
@RequiredArgsConstructor
public class LeaveCarryService {

    public static final String ROLLOVER_TAG = "Bảo lưu phép năm ";

    private final LeaveLedgerRepository leaveLedgerRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final RuleService ruleService;

    // ── Đọc rule / trạng thái ───────────────────────────────────────────────

    public LeaveCarryCalculator.Rule rule() {
        return LeaveCarryCalculator.ruleFrom(ruleService.get("leave_carryover"));
    }

    public Set<String> deductCodes() {
        return leaveTypeRepository.findAll().stream()
                .filter(lt -> Boolean.TRUE.equals(lt.getDeductsAnnualLeave()))
                .map(lt -> lt.getCode().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    public LeaveCarryCalculator.Result stateOf(UUID userId, LocalDate today) {
        if (userId == null) return LeaveCarryCalculator.compute(rule(), deductCodes(), List.of(), today);
        return stateOf(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId), today);
    }

    public LeaveCarryCalculator.Result stateOf(List<LeaveLedgerEntry> entries, LocalDate today) {
        return LeaveCarryCalculator.compute(rule(), deductCodes(), entries, today);
    }

    // ── Cắt phép tồn ────────────────────────────────────────────────────────

    /** Cắt tồn theo mốc của từng năm; idempotent nhờ tag có năm trong lý do. */
    @Transactional
    public int applyExpiry(LocalDate today) {
        int expiredUsers = 0;
        for (User user : userRepository.findAll()) {
            if (!active(user)) continue;
            List<LeaveLedgerEntry> entries = new ArrayList<>(
                    leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId()));
            LeaveCarryCalculator.Result state = stateOf(entries, today);
            BigDecimal running = totalOf(entries);
            boolean changed = false;
            for (LeaveCarryCalculator.YearState year : state.years()) {
                BigDecimal toExpire = year.toExpire();
                String tag = year.policyTag();
                if (toExpire.signum() <= 0 || tag == null) continue;
                boolean already = entries.stream().anyMatch(e -> e.getReason() != null && e.getReason().contains(tag));
                if (already) continue;

                running = running.subtract(toExpire);
                LeaveLedgerEntry entry = LeaveLedgerEntry.builder()
                        .userId(user.getId()).leaveType("AL").action("EXPIRED")
                        .amount(toExpire.negate()).balanceAfter(running)
                        .reason(tag).performedBySystem(true).build();
                leaveLedgerRepository.save(entry);
                entries.add(entry);

                AuditLog log = AuditLog.builder().action("EXPIRE_LEAVE_CARRY").entityName("LEAVE_LEDGER")
                        .entityId(user.getEmployeeCode()).userCode("SYSTEM").userName("Hệ thống")
                        .oldValue(year.available().toPlainString()).newValue(toExpire.negate().toPlainString())
                        .reason(tag).build();
                log.setCreatedAt(LocalDateTime.now());
                auditLogRepository.save(log);
                changed = true;
            }
            if (changed) expiredUsers++;
        }
        return expiredUsers;
    }

    // ── Kết chuyển phép năm cũ → phép tồn ───────────────────────────────────

    /**
     * Đầu năm: phần phép năm còn lại của năm trước được ghi thành một dòng GRANT tồn
     * của năm mới. Vì số dư tính theo năm, không cần bút toán trung gian.
     * Idempotent theo tag {@code "Bảo lưu phép năm <năm>"}.
     */
    @Transactional
    public Map<String, Object> rollover(int completedYear, boolean dryRun) {
        LocalDate today = LocalDate.now();
        if (completedYear >= today.getYear()) {
            throw new IllegalArgumentException("Chỉ kết chuyển năm đã kết thúc (yêu cầu < " + today.getYear() + ")");
        }
        // Chạy muộn sau quý I sẽ tạo khoản tồn còn hạn tới tháng 6 năm sau — hồi sinh
        // những ngày lẽ ra đã hết hạn. Dry-run vẫn cho phép để kiểm tra dữ liệu.
        if (!dryRun && !rolloverWindowOpen(today)) {
            throw new IllegalArgumentException("Kết chuyển phép chỉ chạy trong quý I; "
                    + "ngoài cửa sổ này hãy dùng dryRun để kiểm tra.");
        }
        Set<String> deductCodes = deductCodes();
        LeaveCarryCalculator.Rule carryRule = rule();
        int grantedUsers = 0;
        BigDecimal totalDays = BigDecimal.ZERO;
        List<Map<String, Object>> preview = new ArrayList<>();

        for (User user : userRepository.findAll()) {
            if (!active(user)) continue;
            List<LeaveLedgerEntry> entries = leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
            String tag = ROLLOVER_TAG + completedYear;
            boolean already = entries.stream().anyMatch(e -> LeaveCarryCalculator.isCarryGrant(e)
                    && e.getReason() != null && e.getReason().contains(tag));
            if (already) continue;

            BigDecimal leftover = LeaveCarryCalculator.leftoverOf(carryRule, deductCodes, entries, completedYear);
            if (leftover.signum() <= 0) continue;

            Map<String, Object> row = new HashMap<>();
            row.put("employeeCode", user.getEmployeeCode());
            row.put("fullName", user.getFullName());
            row.put("days", leftover);
            preview.add(row);

            if (!dryRun) {
                BigDecimal prev = totalOf(entries);
                BigDecimal plain = leftover.stripTrailingZeros();
                LeaveLedgerEntry entry = LeaveLedgerEntry.builder()
                        .userId(user.getId()).leaveType("AL").action("GRANT")
                        .amount(leftover).balanceAfter(prev.add(leftover))
                        .reason(tag + " (" + plain.toPlainString() + " ngày)")
                        .performedBySystem(true).build();
                leaveLedgerRepository.save(entry);

                AuditLog log = AuditLog.builder().action("CARRY_FORWARD_LEAVE").entityName("LEAVE_LEDGER")
                        .entityId(user.getEmployeeCode()).userCode("SYSTEM").userName("Hệ thống")
                        .oldValue("0").newValue(leftover.toPlainString())
                        .reason(tag).build();
                log.setCreatedAt(LocalDateTime.now());
                auditLogRepository.save(log);
            }
            grantedUsers++;
            totalDays = totalDays.add(leftover);
        }

        Map<String, Object> out = new HashMap<>();
        out.put("completedYear", completedYear);
        out.put("dryRun", dryRun);
        out.put("grantedUsers", grantedUsers);
        out.put("totalDays", totalDays);
        if (dryRun) out.put("preview", preview);
        return out;
    }

    /** Catch-up kết chuyển chỉ chạy trong quý I — chạy muộn hơn sẽ hồi sinh tồn đã hết hạn. */
    public static boolean rolloverWindowOpen(LocalDate today) {
        return today.getMonthValue() <= 3;
    }

    private static boolean active(User user) {
        return user.getStatus() == null || "ACTIVE".equalsIgnoreCase(user.getStatus());
    }

    private static BigDecimal totalOf(List<LeaveLedgerEntry> entries) {
        return entries.stream()
                .map(e -> e.getAmount() == null ? BigDecimal.ZERO : e.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
