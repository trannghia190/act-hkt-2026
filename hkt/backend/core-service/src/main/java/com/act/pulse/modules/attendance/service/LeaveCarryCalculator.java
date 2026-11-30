package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tính phép tồn theo rule {@code leave_carryover} — tách khỏi DB để cron, số dư và
 * nhắc việc dùng chung đúng một công thức, và để test được bằng dữ liệu thuần.
 *
 * <p>Quy tắc: mỗi khoản phép tồn thuộc về <b>năm ghi nhận</b> (năm của dòng GRANT).
 * Trong năm đó:
 * <ul>
 *   <li>trước {@code keep_all_until}: giữ toàn bộ;</li>
 *   <li>từ {@code keep_all_until} đến trước {@code expire_from}: giữ tối đa {@code max_keep_days};</li>
 *   <li>từ {@code expire_from}: cắt về 0.</li>
 * </ul>
 * Chỉ đơn nghỉ <b>trước hạn expire_from</b> mới được trừ vào tồn — đơn sau hạn không thể
 * "hồi sinh" phần tồn đã bị cắt. Khoản tồn của năm cũ cũng không cộng dồn sang năm mới.</p>
 */
public final class LeaveCarryCalculator {

    public static final String DEFAULT_KEEP_ALL_UNTIL = "04-01";
    public static final String DEFAULT_EXPIRE_FROM = "07-01";
    public static final int DEFAULT_MAX_KEEP_DAYS = 5;

    private LeaveCarryCalculator() { }

    public record Rule(String keepAllUntil, String expireFrom, int maxKeepDays, boolean prioritizeCarryover) { }

    /** Trạng thái của một khoản tồn (một năm). */
    public record YearState(int year,
                            BigDecimal granted,
                            BigDecimal usedFromCarry,
                            BigDecimal expiredAlready,
                            BigDecimal available,
                            BigDecimal remaining,
                            BigDecimal toExpire,
                            String status,
                            String policyTag) { }

    /** Kết quả áp quy định bảo lưu lên một khoản tồn đã biết số ban đầu. */
    public record CappedCarry(String status,
                              BigDecimal usedFromCarry,
                              BigDecimal available,
                              BigDecimal remaining,
                              BigDecimal toExpire) { }

    /** Tổng hợp nhiều năm tồn; các field tổng chỉ dùng cho hiển thị. */
    public record Result(List<YearState> years,
                         BigDecimal granted,
                         BigDecimal usedFromCarry,
                         BigDecimal expiredAlready,
                         BigDecimal available,
                         BigDecimal remaining,
                         BigDecimal toExpire,
                         Integer carryYear,
                         LocalDate expiryDate,
                         String status) { }

    // ── Rule ────────────────────────────────────────────────────────────────

    public static Rule ruleFrom(Map<String, Object> raw) {
        Map<String, Object> src = raw == null ? Map.of() : raw;
        String keepAll = text(src.get("keep_all_until"));
        if (keepAll == null) keepAll = text(src.get("max_keep_from"));
        if (keepAll == null) keepAll = DEFAULT_KEEP_ALL_UNTIL;
        String expireFrom = text(src.get("expire_from"));
        if (expireFrom == null) expireFrom = DEFAULT_EXPIRE_FROM;
        int maxKeep = intOr(src.get("max_keep_days"), DEFAULT_MAX_KEEP_DAYS);
        Object prioritize = src.get("prioritize_carryover");
        boolean prioritizeCarryover = prioritize == null || Boolean.parseBoolean(String.valueOf(prioritize));
        return new Rule(keepAll, expireFrom, Math.max(0, maxKeep), prioritizeCarryover);
    }

    // ── Nhận diện dòng sổ ───────────────────────────────────────────────────

    /** Dòng GRANT phép tồn: action GRANT + lý do chứa "bảo lưu"/"tồn" (không có cột riêng). */
    public static boolean isCarryGrant(LeaveLedgerEntry e) {
        if (e == null || !"GRANT".equalsIgnoreCase(e.getAction())) return false;
        String reason = e.getReason() == null ? "" : e.getReason().toLowerCase(Locale.ROOT);
        return reason.contains("bảo lưu") || reason.contains("tồn");
    }

    /** Có trừ vào quỹ phép năm không — cấu hình leave_types.deducts_annual_leave (AL mặc định). */
    public static boolean isAnnual(LeaveLedgerEntry e, Set<String> deductCodes) {
        String code = normalizeCode(e.getLeaveType());
        return code.isEmpty() || "AL".equals(code) || deductCodes.contains(code);
    }

    private static String normalizeCode(String raw) {
        if (raw == null) return "";
        String code = raw.trim().toUpperCase(Locale.ROOT);
        return "ANNUAL".equals(code) ? "AL" : code;
    }

    // ── Tính toán ───────────────────────────────────────────────────────────

    public static Result compute(Rule rule, Set<String> deductCodes, List<LeaveLedgerEntry> entries, LocalDate today) {
        Map<Integer, List<LeaveLedgerEntry>> byYear = new LinkedHashMap<>();
        // Dòng EXPIRED ghi năm sau vẫn phải trừ đúng vào khoản tồn của năm nó ghi trong lý do,
        // nếu không số dư sẽ mãi báo còn tồn của khoản đã bị cắt.
        Map<Integer, BigDecimal> expiredByTargetYear = new LinkedHashMap<>();
        for (LeaveLedgerEntry e : entries) {
            LocalDate at = effectiveDateOf(e);
            if (at == null) continue;
            byYear.computeIfAbsent(at.getYear(), y -> new ArrayList<>()).add(e);
            if ("EXPIRED".equalsIgnoreCase(e.getAction())) {
                expiredByTargetYear.merge(expiryTargetYear(e), amountOf(e).abs(), BigDecimal::add);
            }
        }

        List<YearState> states = new ArrayList<>();
        for (Map.Entry<Integer, List<LeaveLedgerEntry>> group : byYear.entrySet()) {
            int year = group.getKey();
            BigDecimal granted = BigDecimal.ZERO;
            BigDecimal expiredAlready = expiredByTargetYear.getOrDefault(year, BigDecimal.ZERO);
            BigDecimal usageWindow = BigDecimal.ZERO;
            BigDecimal annualQuota = BigDecimal.ZERO;
            for (LeaveLedgerEntry e : group.getValue()) {
                BigDecimal amount = amountOf(e);
                if (isCarryGrant(e)) {
                    granted = granted.add(amount);
                    continue;
                }
                if ("EXPIRED".equalsIgnoreCase(e.getAction())) continue;
                if (!isAnnual(e, deductCodes)) continue;
                if ("USED".equalsIgnoreCase(e.getAction())
                        && isBeforeExpiry(effectiveDateOf(e), rule.expireFrom())) {
                    usageWindow = usageWindow.add(amount.abs());
                } else if ("GRANT".equalsIgnoreCase(e.getAction()) || "ADJUST".equalsIgnoreCase(e.getAction())) {
                    // Quỹ phép năm của chính năm đó — dùng khi rule không ưu tiên trừ tồn trước.
                    annualQuota = annualQuota.add(amount);
                }
            }
            if (granted.signum() <= 0) continue;

            CappedCarry capped = capCarry(rule, year, today, granted, usageWindow, annualQuota, expiredAlready);
            states.add(new YearState(year, granted, capped.usedFromCarry(), expiredAlready,
                    capped.available(), capped.remaining(), capped.toExpire(),
                    capped.status(), policyTag(rule, year, capped.status())));
        }
        states.sort(Comparator.comparingInt(YearState::year));

        YearState active = activeState(states, today);
        BigDecimal totalRemaining = sum(states, YearState::remaining);
        BigDecimal totalToExpire = sum(states, YearState::toExpire);
        BigDecimal totalAvailable = sum(states, YearState::available);
        BigDecimal usedFromCarryThisYear = states.stream()
                .filter(s -> s.year() == today.getYear())
                .map(YearState::usedFromCarry)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new Result(states,
                active == null ? BigDecimal.ZERO : active.granted(),
                usedFromCarryThisYear,
                active == null ? BigDecimal.ZERO : active.expiredAlready(),
                totalAvailable,
                totalRemaining,
                totalToExpire,
                active == null ? null : active.year(),
                active == null ? null : LocalDate.of(active.year(), month(rule.expireFrom()), day(rule.expireFrom())),
                active == null ? "AVAILABLE" : active.status());
    }

    /**
     * Phép năm còn lại của một năm đã kết thúc — đầu vào cho job kết chuyển sang phép tồn.
     * Không kết chuyển phép tồn (đã có cơ chế riêng) và không để số âm.
     *
     * <p>Đơn nghỉ trước hạn được trừ vào phép tồn trước (khi rule ưu tiên tồn), nên phần
     * nghỉ đó không được trừ lần nữa vào quỹ năm — nếu không sẽ kết chuyển thiếu đúng
     * bằng số ngày đã dùng từ tồn.</p>
     */
    public static BigDecimal leftoverOf(Rule rule, Set<String> deductCodes, List<LeaveLedgerEntry> entries, int year) {
        BigDecimal grants = BigDecimal.ZERO;
        BigDecimal adjust = BigDecimal.ZERO;
        BigDecimal used = BigDecimal.ZERO;
        BigDecimal carryGranted = BigDecimal.ZERO;
        BigDecimal usageWindow = BigDecimal.ZERO;
        for (LeaveLedgerEntry e : entries) {
            LocalDate at = effectiveDateOf(e);
            if (at == null || at.getYear() != year) continue;
            BigDecimal amount = amountOf(e);
            if (isCarryGrant(e)) {
                carryGranted = carryGranted.add(amount);
                continue;
            }
            if (!isAnnual(e, deductCodes)) continue;
            if ("USED".equalsIgnoreCase(e.getAction())) {
                used = used.add(amount.abs());
                if (isBeforeExpiry(at, rule.expireFrom())) {
                    usageWindow = usageWindow.add(amount.abs());
                }
            } else if ("GRANT".equalsIgnoreCase(e.getAction())) {
                grants = grants.add(amount);
            } else if ("ADJUST".equalsIgnoreCase(e.getAction())) {
                adjust = adjust.add(amount);
            }
            // EXPIRED là chuyện của phép tồn, không ảnh hưởng quỹ năm
        }
        BigDecimal annualQuota = grants.add(adjust);
        BigDecimal carryUsed;
        if (rule.prioritizeCarryover()) {
            carryUsed = usageWindow.min(carryGranted);
        } else {
            carryUsed = usageWindow.subtract(annualQuota.max(BigDecimal.ZERO))
                    .max(BigDecimal.ZERO).min(carryGranted);
        }
        return annualQuota.subtract(used.subtract(carryUsed)).max(BigDecimal.ZERO);
    }

    /** Bút toán phép năm phát sinh sau mốc đầu kỳ HR nhập số dư. */
    public record BaselineMovement(BigDecimal used, BigDecimal adjust, BigDecimal usageWindow) {}

    /**
     * Các bút toán phép năm phát sinh SAU mốc nhập số dư đầu kỳ — phần phải cộng/trừ tiếp
     * lên baseline. Dùng chung cho số dư, nhắc hạn và kết chuyển năm sau.
     */
    public static BaselineMovement movementsSince(Rule rule, Set<String> deductCodes,
                                                  List<LeaveLedgerEntry> entries,
                                                  java.time.LocalDateTime since, int year) {
        BigDecimal used = BigDecimal.ZERO;
        BigDecimal adjust = BigDecimal.ZERO;
        BigDecimal usageWindow = BigDecimal.ZERO;
        for (LeaveLedgerEntry e : entries) {
            java.time.LocalDateTime createdAt = e.getCreatedAt();
            if (createdAt == null || since == null || createdAt.isBefore(since)) continue;
            LocalDate at = effectiveDateOf(e);
            if (at == null || at.getYear() != year) continue;
            if (isCarryGrant(e)) continue;
            if (!isAnnual(e, deductCodes)) continue;
            BigDecimal amount = amountOf(e);
            if ("USED".equalsIgnoreCase(e.getAction())) {
                used = used.add(amount.abs());
                if (isBeforeExpiry(at, rule.expireFrom())) usageWindow = usageWindow.add(amount.abs());
            } else if ("GRANT".equalsIgnoreCase(e.getAction()) || "ADJUST".equalsIgnoreCase(e.getAction())) {
                adjust = adjust.add(amount);
            }
        }
        return new BaselineMovement(used, adjust, usageWindow);
    }

    /** Ngày phép tồn hết hiệu lực trong năm theo rule (mốc lưu dạng MM-dd). */
    public static LocalDate expiryDate(Rule rule, int year) {
        String[] parts = rule.expireFrom().split("-");
        return LocalDate.of(year, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
    }

    /** Tag chống cắt trùng — phải có năm, nếu không user sẽ chỉ bị cắt đúng một lần trong đời. */
    public static String policyTag(Rule rule, int year, String status) {
        return switch (status) {
            case "EXPIRED" -> "Cắt toàn bộ phép tồn còn lại từ " + rule.expireFrom() + " (năm " + year + ")";
            case "CAPPED" -> "Cắt phép tồn vượt " + rule.maxKeepDays() + " ngày từ "
                    + rule.keepAllUntil() + " (năm " + year + ")";
            default -> null;
        };
    }

    private static String statusFor(Rule rule, int year, LocalDate today) {
        if (today.getYear() < year) return "FUTURE";
        if (today.getYear() > year) return "EXPIRED";
        String md = monthDay(today);
        if (md.compareTo(rule.expireFrom()) >= 0) return "EXPIRED";
        if (md.compareTo(rule.keepAllUntil()) >= 0) return "CAPPED";
        return "FULL";
    }

    /**
     * Áp quy định bảo lưu cho một khoản tồn đã biết số ban đầu: tính phần ngày nghỉ ăn vào tồn,
     * giới hạn {@code maxKeepDays} từ mốc keep-all và cắt về 0 từ mốc expire.
     * Dùng chung cho số dư hiện tại, số dư đầu kỳ HR nhập tay và kết chuyển năm sau.
     */
    public static CappedCarry capCarry(Rule rule, int year, LocalDate today, BigDecimal granted,
                                       BigDecimal usageWindow, BigDecimal annualQuota,
                                       BigDecimal expiredAlready) {
        BigDecimal grantedSafe = granted == null ? BigDecimal.ZERO : granted;
        BigDecimal usage = usageWindow == null ? BigDecimal.ZERO : usageWindow;
        BigDecimal quota = annualQuota == null ? BigDecimal.ZERO : annualQuota;
        BigDecimal expired = expiredAlready == null ? BigDecimal.ZERO : expiredAlready.max(BigDecimal.ZERO);

        BigDecimal usedFromCarry;
        if (rule.prioritizeCarryover()) {
            usedFromCarry = usage.min(grantedSafe);
        } else {
            // Trừ phép năm hiện hành trước; chỉ phần vượt quỹ mới ăn vào tồn.
            usedFromCarry = usage.subtract(quota.max(BigDecimal.ZERO))
                    .max(BigDecimal.ZERO).min(grantedSafe);
        }
        BigDecimal available = grantedSafe.subtract(usedFromCarry).subtract(expired).max(BigDecimal.ZERO);
        String status = statusFor(rule, year, today);
        BigDecimal remaining = switch (status) {
            case "EXPIRED" -> BigDecimal.ZERO;
            case "CAPPED" -> available.min(BigDecimal.valueOf(rule.maxKeepDays()));
            default -> available; // FULL / FUTURE
        };
        return new CappedCarry(status, usedFromCarry, available, remaining,
                available.subtract(remaining).max(BigDecimal.ZERO));
    }

    /**
     * Khoản tồn đang áp dụng: ưu tiên năm hiện tại, nếu không có thì khoản gần nhất
     * không ở tương lai; cuối cùng mới lấy khoản tương lai (dữ liệu bất thường).
     */
    private static YearState activeState(List<YearState> states, LocalDate today) {
        YearState best = null;
        for (YearState s : states) {
            if (s.year() > today.getYear()) continue;
            if (best == null || s.year() >= best.year()) best = s;
        }
        if (best != null) return best;
        return states.isEmpty() ? null : states.get(states.size() - 1);
    }

    /**
     * Tổng ngày tồn đã bị cắt (EXPIRED) quy về một năm — phải trừ tiếp vào phần còn lại,
     * nếu không mốc cắt sau (01/07) sẽ cắt lại cả phần vừa cắt ở mốc trước (01/04).
     * {@code since} khác null thì chỉ tính các dòng ghi từ mốc đó: với số dư HR nhập, phần
     * đã cắt trước ngày chốt nằm sẵn trong con số nhập, tính lại là trừ hai lần.
     */
    public static BigDecimal expiredForYear(List<LeaveLedgerEntry> entries, int year,
                                            java.time.LocalDateTime since) {
        BigDecimal total = BigDecimal.ZERO;
        for (LeaveLedgerEntry e : entries) {
            if (!"EXPIRED".equalsIgnoreCase(e.getAction())) continue;
            if (expiryTargetYear(e) != year) continue;
            if (since != null && (e.getCreatedAt() == null || e.getCreatedAt().isBefore(since))) continue;
            total = total.add(amountOf(e).abs());
        }
        return total;
    }

    /** Năm mà dòng EXPIRED tác động tới — đọc "(năm YYYY)" trong lý do, không có thì theo ngày ghi. */
    private static int expiryTargetYear(LeaveLedgerEntry e) {
        String reason = e.getReason() == null ? "" : e.getReason();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\(năm (\\d{4})\\)").matcher(reason);
        if (m.find()) return Integer.parseInt(m.group(1));
        LocalDate at = effectiveDateOf(e);
        return at == null ? 0 : at.getYear();
    }

    /**
     * Ngày quyết định dòng sổ thuộc năm nào: ngày nghỉ với USED, ngày ghi sổ với
     * GRANT/ADJUST/EXPIRED. Đơn 31/12 duyệt sang 02/01 vẫn trừ đúng quỹ năm cũ.
     */
    public static LocalDate effectiveDateOf(LeaveLedgerEntry e) {
        if (e.getEffectiveDate() != null) return e.getEffectiveDate();
        return e.getCreatedAt() == null ? null : e.getCreatedAt().toLocalDate();
    }

    /** Ngày nghỉ có rơi trước mốc cắt tồn — chỉ phần này mới được trừ vào phép tồn. */
    public static boolean isBeforeExpiry(LocalDate at, String expireFrom) {
        return at != null && monthDay(at).compareTo(expireFrom) < 0;
    }

    private static String monthDay(LocalDate date) {
        return String.format("%02d-%02d", date.getMonthValue(), date.getDayOfMonth());
    }

    private static BigDecimal amountOf(LeaveLedgerEntry e) {
        return e.getAmount() == null ? BigDecimal.ZERO : e.getAmount();
    }

    private static BigDecimal sum(List<YearState> states, java.util.function.Function<YearState, BigDecimal> getter) {
        return states.stream().map(getter).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static int month(String md) {
        int idx = md.indexOf('-');
        return intOr(idx < 0 ? md : md.substring(0, idx), 7);
    }

    private static int day(String md) {
        int idx = md.indexOf('-');
        return intOr(idx < 0 ? "1" : md.substring(idx + 1), 1);
    }

    private static int intOr(Object value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String text(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }
}
