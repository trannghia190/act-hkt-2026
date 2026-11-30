package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.LeaveBalanceSnapshotRepository;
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
    private final LeaveBalanceSnapshotRepository snapshotRepository;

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

    /**
     * Phép tồn đang áp dụng của năm hiện tại, tính từ số dư đầu kỳ HR nhập nếu có —
     * cron cắt tồn và nhắc hạn phải ra đúng con số màn hình hiển thị.
     * {@code null} khi năm nay không có số dư đầu kỳ; nơi gọi dùng {@link #stateOf}.
     */
    public LeaveCarryCalculator.CappedCarry cappedCarryOf(UUID userId, LocalDate today) {
        if (userId == null) return null;
        int year = today.getYear();
        LeaveBalanceSnapshot baseline = snapshotRepository.findByUserIdAndYear(userId, year).orElse(null);
        if (baseline == null) return null;
        return cappedCarryOf(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId), baseline, today);
    }

    private LeaveCarryCalculator.CappedCarry cappedCarryOf(List<LeaveLedgerEntry> entries,
                                                           LeaveBalanceSnapshot baseline, LocalDate today) {
        int year = today.getYear();
        LeaveCarryCalculator.Rule rule = rule();
        LeaveCarryCalculator.BaselineMovement move = LeaveCarryCalculator.movementsSince(rule, deductCodes(),
                entries, baseline.movementAnchor(), year);
        BigDecimal total = amountOrZero(baseline.getTotalRemainingDays());
        // Cùng cách kẹp với số dư hiển thị: tồn không thể vượt tổng còn.
        BigDecimal carried = amountOrZero(baseline.getCarriedDays()).min(total);
        // Đã cắt ở mốc trước (01/04) thì mốc sau (01/07) chỉ cắt phần còn lại — thiếu số này
        // là khoản tồn bị trừ hai lần trong sổ và audit.
        BigDecimal alreadyExpired = LeaveCarryCalculator.expiredForYear(entries, year, baseline.movementAnchor());
        return LeaveCarryCalculator.capCarry(rule, year, today, carried, move.usageWindow(),
                total.subtract(carried), alreadyExpired);
    }

    // ── Cắt phép tồn ────────────────────────────────────────────────────────

    /** Cắt tồn theo mốc của từng năm; idempotent nhờ tag có năm trong lý do. */
    @Transactional
    public int applyExpiry(LocalDate today) {
        int expiredUsers = 0;
        LeaveCarryCalculator.Rule rule = rule();
        for (User user : userRepository.findAll()) {
            if (!active(user)) continue;
            List<LeaveLedgerEntry> entries = new ArrayList<>(
                    leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId()));
            // Năm đã có số dư đầu kỳ HR nhập thì baseline là nguồn duy nhất của phép tồn:
            // để vòng lặp sổ cắt song song sẽ tranh tag "(năm YYYY)" và cắt theo số của
            // khoản GRANT cũ thay vì số HR nhập.
            LeaveBalanceSnapshot baseline = snapshotRepository
                    .findByUserIdAndYear(user.getId(), today.getYear()).orElse(null);
            LeaveCarryCalculator.Result state = stateOf(entries, today);
            BigDecimal running = totalOf(entries);
            boolean changed = false;
            for (LeaveCarryCalculator.YearState year : state.years()) {
                if (baseline != null && year.year() == today.getYear()) continue;
                BigDecimal toExpire = year.toExpire();
                String tag = year.policyTag();
                if (toExpire.signum() <= 0 || tag == null) continue;
                if (hasTag(entries, tag)) continue;

                running = writeExpiry(user, entries, running, toExpire, tag, year.available());
                changed = true;
            }
            // Phần tồn nằm trong số dư đầu kỳ HR nhập không có dòng GRANT trong sổ nên vòng
            // lặp trên không thấy; vẫn phải cắt + ghi EXPIRED để sổ, audit và số dư khớp nhau.
            LeaveCarryCalculator.CappedCarry baselineCarry = baseline == null ? null
                    : cappedCarryOf(entries, baseline, today);
            if (baselineCarry != null) {
                String tag = LeaveCarryCalculator.policyTag(rule, today.getYear(), baselineCarry.status());
                if (tag != null && baselineCarry.toExpire().signum() > 0 && !hasTag(entries, tag)) {
                    running = writeExpiry(user, entries, running, baselineCarry.toExpire(), tag,
                            baselineCarry.available());
                    changed = true;
                }
            }
            if (changed) expiredUsers++;
        }
        return expiredUsers;
    }

    private boolean hasTag(List<LeaveLedgerEntry> entries, String tag) {
        return entries.stream().anyMatch(e -> e.getReason() != null && e.getReason().contains(tag));
    }

    private BigDecimal writeExpiry(User user, List<LeaveLedgerEntry> entries, BigDecimal running,
                                   BigDecimal toExpire, String tag, BigDecimal available) {
        LeaveLedgerEntry entry = LeaveLedgerEntry.builder()
                .userId(user.getId()).leaveType("AL").action("EXPIRED")
                .amount(toExpire.negate()).balanceAfter(running.subtract(toExpire))
                .reason(tag).performedBySystem(true).build();
        leaveLedgerRepository.save(entry);
        entries.add(entry);

        AuditLog log = AuditLog.builder().action("EXPIRE_LEAVE_CARRY").entityName("LEAVE_LEDGER")
                .entityId(user.getEmployeeCode()).userCode("SYSTEM").userName("Hệ thống")
                .oldValue(available.toPlainString()).newValue(toExpire.negate().toPlainString())
                .reason(tag).build();
        log.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(log);
        return running.subtract(toExpire);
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
        int skippedUsers = 0;
        BigDecimal totalDays = BigDecimal.ZERO;
        List<Map<String, Object>> preview = new ArrayList<>();

        for (User user : userRepository.findAll()) {
            if (!active(user)) continue;
            List<LeaveLedgerEntry> entries = leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
            String tag = ROLLOVER_TAG + completedYear;
            boolean already = entries.stream().anyMatch(e -> LeaveCarryCalculator.isCarryGrant(e)
                    && e.getReason() != null && e.getReason().contains(tag));
            if (already) continue;

            // HR đã nhập số dư cho năm mới (thường là file đã gồm phép tồn) — cộng thêm
            // khoản kết chuyển nữa là trùng ngày.
            if (snapshotRepository.findByUserIdAndYear(user.getId(), today.getYear()).isPresent()) {
                skippedUsers++;
                continue;
            }

            // Số dư đầu kỳ HR nhập từ CSV (migrate hiện trạng) là mốc thật của năm đó;
            // không dùng mốc này thì phần kết chuyển sang năm sau sẽ sai.
            LeaveBalanceSnapshot baseline = snapshotRepository
                    .findByUserIdAndYear(user.getId(), completedYear).orElse(null);
            BigDecimal leftover = baseline == null
                    ? LeaveCarryCalculator.leftoverOf(carryRule, deductCodes, entries, completedYear)
                    : leftoverOfBaseline(carryRule, deductCodes, entries, baseline);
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
        out.put("skippedUsers", skippedUsers);
        out.put("totalDays", totalDays);
        if (dryRun) out.put("preview", preview);
        return out;
    }

    /**
     * Phần phép năm còn lại của một năm đã có số dư đầu kỳ HR nhập: lấy phần năm trong số
     * nhập, rồi cộng/trừ tiếp các bút toán phát sinh sau lần nhập. Phần tồn cũ đã nằm
     * trong sổ năm trước nên không kết chuyển lại.
     */
    private BigDecimal leftoverOfBaseline(LeaveCarryCalculator.Rule rule, Set<String> deductCodes,
                                          List<LeaveLedgerEntry> entries, LeaveBalanceSnapshot baseline) {
        int year = baseline.getYear();
        // Mốc là "hết ngày chốt" (hoặc lúc nhập nếu file không ghi ngày chốt), không phải
        // lúc bấm nhập — file chốt sớm hơn ngày nhập thì các bút toán ở giữa vẫn phải tính.
        LocalDateTime anchor = baseline.movementAnchor();
        BigDecimal totalAtImport = amountOrZero(baseline.getTotalRemainingDays());
        BigDecimal carried = amountOrZero(baseline.getCarriedDays());
        if (carried.compareTo(totalAtImport) > 0) carried = totalAtImport;
        BigDecimal annualAtImport = totalAtImport.subtract(carried);

        BigDecimal postUsed = BigDecimal.ZERO;
        BigDecimal postAdjust = BigDecimal.ZERO;
        BigDecimal postUsageWindow = BigDecimal.ZERO;
        for (LeaveLedgerEntry e : entries) {
            LocalDateTime createdAt = e.getCreatedAt();
            if (createdAt == null || anchor == null || createdAt.isBefore(anchor)) continue;
            LocalDate at = LeaveCarryCalculator.effectiveDateOf(e);
            if (at == null || at.getYear() != year) continue;
            if (LeaveCarryCalculator.isCarryGrant(e)) continue;
            if (!LeaveCarryCalculator.isAnnual(e, deductCodes)) continue;
            BigDecimal amount = amountOrZero(e.getAmount());
            if ("USED".equalsIgnoreCase(e.getAction())) {
                postUsed = postUsed.add(amount.abs());
                if (LeaveCarryCalculator.isBeforeExpiry(at, rule.expireFrom())) {
                    postUsageWindow = postUsageWindow.add(amount.abs());
                }
            } else if ("GRANT".equalsIgnoreCase(e.getAction()) || "ADJUST".equalsIgnoreCase(e.getAction())) {
                postAdjust = postAdjust.add(amount);
            }
        }

        // Chỉ cần phần tồn bị dùng (usedFromCarry): ngày nghỉ sau mốc cắt không nằm trong
        // usageWindow nên đã tự động tính vào quỹ năm, không phụ thuộc số đã cắt.
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, year, LocalDate.now(), carried, postUsageWindow, annualAtImport, BigDecimal.ZERO);
        // usedDays đã là số nhập nên không cộng lại postUsed vào đây — chỉ phần ăn vào tồn
        // được tính riêng để không trừ hai lần.
        return annualAtImport.add(postAdjust)
                .subtract(postUsed.subtract(capped.usedFromCarry()).max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
    }

    private static BigDecimal amountOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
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
                // Dòng "Số dư đầu kỳ" là mốc tuyệt đối, không phải bút toán cộng dồn.
                .filter(e -> !"OPENING".equalsIgnoreCase(e.getAction()))
                .map(e -> e.getAmount() == null ? BigDecimal.ZERO : e.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
