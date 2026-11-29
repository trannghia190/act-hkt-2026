package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Khoá lại các lỗi từng có ở cron cắt tồn: mốc ngày lấy sai field, cắt lặp mỗi năm,
 * cộng dồn tồn năm cũ, và đơn nghỉ sau hạn "hồi sinh" phần tồn đã cắt.
 */
class LeaveCarryCalculatorTest {

    private final LeaveCarryCalculator.Rule rule = new LeaveCarryCalculator.Rule(
            "04-01", "07-01", 5, true);
    private final Set<String> deductCodes = Set.of("AL");

    @Test
    void keepsWholeCarryBeforeCapDate() {
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(rule, deductCodes, List.of(
                carry(3.5, "2026-01-05"),
                used(1, "2026-02-01")
        ), LocalDate.of(2026, 2, 10));

        assertEquals("FULL", r.status());
        assertAmount("2.5", r.remaining());
        assertAmount("0", r.toExpire());
        assertEquals(2026, r.carryYear());
    }

    @Test
    void capCarryKeepsWholeAmountBeforeCapDate() {
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, 2026, LocalDate.of(2026, 2, 10),
                amount("8"), amount("2"), amount("12"), BigDecimal.ZERO);

        assertEquals("FULL", capped.status());
        assertAmount("2", capped.usedFromCarry());
        assertAmount("6", capped.available());
        assertAmount("6", capped.remaining());
        assertAmount("0", capped.toExpire());
    }

    @Test
    void capCarryLimitsToMaxKeepAfterCapDate() {
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, 2026, LocalDate.of(2026, 5, 10),
                amount("8"), amount("2"), amount("12"), BigDecimal.ZERO);

        assertEquals("CAPPED", capped.status());
        assertAmount("6", capped.available());
        assertAmount("5", capped.remaining());
        assertAmount("1", capped.toExpire());
    }

    @Test
    void capCarryDropsEverythingAfterExpiry() {
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, 2026, LocalDate.of(2026, 7, 5),
                amount("8"), BigDecimal.ZERO, amount("12"), BigDecimal.ZERO);

        assertEquals("EXPIRED", capped.status());
        assertAmount("0", capped.remaining());
        assertAmount("8", capped.toExpire());
    }

    @Test
    void capCarryDeductsFromAnnualFirstWhenRuleSaysSo() {
        LeaveCarryCalculator.Rule annualFirst = new LeaveCarryCalculator.Rule("04-01", "07-01", 5, false);
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                annualFirst, 2026, LocalDate.of(2026, 2, 10),
                amount("8"), amount("3"), amount("12"), BigDecimal.ZERO);

        assertAmount("0", capped.usedFromCarry());
        assertAmount("8", capped.available());
    }

    @Test
    void capCarrySubtractsAlreadyExpiredAmount() {
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, 2025, LocalDate.of(2026, 2, 10),
                amount("8"), BigDecimal.ZERO, amount("12"), amount("3"));

        // Năm cũ mà chưa có cron cắt: phần đã ghi EXPIRED vẫn phải trừ khỏi tồn khả dụng.
        assertAmount("5", capped.available());
    }

    @Test
    void usesLeaveDateNotApprovalDateForUsage() {
        LeaveLedgerEntry annual = grant(3, "2026-01-02", "Cấp phép năm 2026");
        LeaveLedgerEntry used = LeaveLedgerEntry.builder().leaveType("AL").action("USED")
                .amount(BigDecimal.ONE).reason("Duyệt đơn nghỉ AL ngày 2026-12-31")
                .effectiveDate(LocalDate.of(2026, 12, 31)).build();
        // Đơn nghỉ 31/12 nhưng duyệt sang 02/01 năm sau: vẫn phải trừ quỹ 2026.
        used.setCreatedAt(LocalDateTime.of(2027, 1, 2, 9, 0));

        assertAmount("2", LeaveCarryCalculator.leftoverOf(rule, deductCodes, List.of(annual, used), 2026));
        assertAmount("0", LeaveCarryCalculator.leftoverOf(rule, deductCodes, List.of(annual, used), 2027));
    }

    @Test
    void capsCarryAtFiveDaysFromApril() {
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(rule, deductCodes, List.of(
                carry(7, "2026-01-01")
        ), LocalDate.of(2026, 5, 1));

        assertEquals("CAPPED", r.status());
        assertAmount("5", r.remaining());
        assertAmount("2", r.toExpire());
    }

    @Test
    void expiresWholeCarryFromJuly() {
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(rule, deductCodes, List.of(
                carry(7, "2026-01-01"),
                used(1, "2026-06-15")
        ), LocalDate.of(2026, 7, 1));

        assertEquals("EXPIRED", r.status());
        assertAmount("0", r.remaining());
        assertAmount("6", r.toExpire());
    }

    @Test
    void usageAfterExpiryCannotReviveCarry() {
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(rule, deductCodes, List.of(
                carry(3, "2026-01-01"),
                used(2, "2026-07-10")
        ), LocalDate.of(2026, 8, 1));

        assertEquals("EXPIRED", r.status());
        assertAmount("3", r.available());
        assertAmount("0", r.remaining());
    }

    @Test
    void doesNotCarryOldYearBalanceIntoCurrentYear() {
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(rule, deductCodes, List.of(
                carry(2, "2025-01-01"),
                used(1, "2025-03-01")
        ), LocalDate.of(2026, 2, 1));

        assertEquals("EXPIRED", r.status());
        assertAmount("0", r.remaining());
        assertAmount("1", r.toExpire());
        assertEquals(2025, r.carryYear());
    }

    @Test
    void policyTagIncludesYearSoCronIsIdempotentPerYear() {
        String tag2026 = LeaveCarryCalculator.policyTag(rule, 2026, "EXPIRED");
        String tag2027 = LeaveCarryCalculator.policyTag(rule, 2027, "EXPIRED");
        assertEquals("Cắt toàn bộ phép tồn còn lại từ 07-01 (năm 2026)", tag2026);
        assertNull(LeaveCarryCalculator.policyTag(rule, 2026, "FULL"));
        org.junit.jupiter.api.Assertions.assertNotEquals(tag2026, tag2027);
    }

    @Test
    void leftoverOfCompletedYearIgnoresCarryGrantsAndCarryCoveredUsage() {
        BigDecimal leftover = LeaveCarryCalculator.leftoverOf(rule, deductCodes, List.of(
                grant(12, "2025-01-01", "Cấp phép năm 2025"),
                grant(1, "2025-01-01", "Phép thâm niên"),
                adjust(-1, "2025-06-01"),
                // Nghỉ sau hạn 07-01: tồn đã bị cắt nên phải trừ vào quỹ năm.
                used(5, "2025-07-01"),
                carry(4, "2025-01-01") // phép tồn không phải quỹ năm, không được kết chuyển lần nữa
        ), 2025);

        assertAmount("7", leftover);
    }

    @Test
    void leftoverOfDoesNotDoubleCountLeaveTakenFromCarry() {
        BigDecimal leftover = LeaveCarryCalculator.leftoverOf(rule, deductCodes, List.of(
                grant(12, "2025-01-01", "Cấp phép năm 2025"),
                carry(4, "2025-01-01"),
                // Nghỉ trước hạn: 4 ngày đầu trừ vào tồn, 1 ngày còn lại mới trừ quỹ năm.
                used(5, "2025-02-01")
        ), 2025);

        assertAmount("11", leftover);
    }

    @Test
    void ruleFromReadsAllConfiguredFields() {
        LeaveCarryCalculator.Rule parsed = LeaveCarryCalculator.ruleFrom(Map.of(
                "keep_all_until", "05-01",
                "expire_from", "08-15",
                "max_keep_days", 8,
                "prioritize_carryover", false
        ));
        assertEquals("05-01", parsed.keepAllUntil());
        assertEquals("08-15", parsed.expireFrom());
        assertEquals(8, parsed.maxKeepDays());
        assertEquals(false, parsed.prioritizeCarryover());
    }

    @Test
    void fallsBackToLegacyKeyAndTreatsAnnualAsAl() {
        LeaveCarryCalculator.Rule legacy = LeaveCarryCalculator.ruleFrom(Map.of("max_keep_from", "03-01"));
        assertEquals("03-01", legacy.keepAllUntil());
        assertEquals("07-01", legacy.expireFrom());

        LeaveLedgerEntry annualGrant = LeaveLedgerEntry.builder().leaveType("ANNUAL").action("GRANT")
                .amount(new BigDecimal("3.5")).reason("Phép tồn năm 2025").build();
        annualGrant.setCreatedAt(at("2026-01-02"));
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(legacy, deductCodes,
                List.of(annualGrant), LocalDate.of(2026, 2, 1));
        assertAmount("3.5", r.remaining());
    }

    @Test
    void expiryWrittenInLaterYearStillClearsTheOlderCarry() {
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(rule, deductCodes, List.of(
                carry(3, "2026-01-01"),
                expired(3, "2027-01-02", "Cắt toàn bộ phép tồn còn lại từ 07-01 (năm 2026)")
        ), LocalDate.of(2027, 2, 1));

        assertEquals("EXPIRED", r.status());
        assertAmount("0", r.remaining());
        assertAmount("3", r.expiredAlready());
    }

    @Test
    void doesNotEatCarryWhenPolicyPrioritizesCurrentYear() {
        LeaveCarryCalculator.Rule currentFirst = new LeaveCarryCalculator.Rule("04-01", "07-01", 5, false);
        LeaveCarryCalculator.Result r = LeaveCarryCalculator.compute(currentFirst, deductCodes, List.of(
                grant(12, "2026-01-01", "Cấp phép năm 2026"),
                carry(8, "2026-01-01"),
                used(10, "2026-03-01")
        ), LocalDate.of(2026, 3, 15));

        assertAmount("0", r.usedFromCarry());
        assertAmount("8", r.remaining());
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    private static LeaveLedgerEntry carry(double amount, String date) {
        LeaveLedgerEntry e = LeaveLedgerEntry.builder().leaveType("AL").action("GRANT")
                .amount(BigDecimal.valueOf(amount)).reason("Bảo lưu phép năm " + date.substring(0, 4)).build();
        e.setCreatedAt(at(date));
        return e;
    }

    private static LeaveLedgerEntry grant(double amount, String date, String reason) {
        LeaveLedgerEntry e = LeaveLedgerEntry.builder().leaveType("AL").action("GRANT")
                .amount(BigDecimal.valueOf(amount)).reason(reason).build();
        e.setCreatedAt(at(date));
        return e;
    }

    private static LeaveLedgerEntry used(double amount, String date) {
        LeaveLedgerEntry e = LeaveLedgerEntry.builder().leaveType("AL").action("USED")
                .amount(BigDecimal.valueOf(amount)).reason("Nghỉ phép").build();
        e.setCreatedAt(at(date));
        return e;
    }

    private static LeaveLedgerEntry expired(double amount, String date, String reason) {
        LeaveLedgerEntry e = LeaveLedgerEntry.builder().leaveType("AL").action("EXPIRED")
                .amount(BigDecimal.valueOf(amount)).reason(reason).build();
        e.setCreatedAt(at(date));
        return e;
    }

    private static LeaveLedgerEntry adjust(double amount, String date) {
        LeaveLedgerEntry e = LeaveLedgerEntry.builder().leaveType("AL").action("ADJUST")
                .amount(BigDecimal.valueOf(amount)).reason("Điều chỉnh").build();
        e.setCreatedAt(at(date));
        return e;
    }

    private static java.time.LocalDateTime at(String date) {
        return LocalDate.parse(date).atStartOfDay();
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }
}
