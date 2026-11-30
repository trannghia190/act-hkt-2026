package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.LeaveBalanceSnapshotRepository;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Nguồn duy nhất tính số dư phép năm.
 * <p>Số dư tính theo <b>năm hiện tại</b>: phép năm, phép thâm niên, điều chỉnh và đơn đã
 * dùng đều lọc theo năm của ngày hiệu lực (ngày nghỉ với USED, ngày ghi sổ với phần còn lại);
 * phép tồn do {@link LeaveCarryService} tính theo đúng rule.
 * Nhờ vậy qua năm mới quỹ phép không cộng dồn vô hạn, và mọi màn hình dùng chung một con số.</p>
 */
@Service
@RequiredArgsConstructor
public class LeaveBalanceService {

    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveLedgerRepository leaveLedgerRepository;
    private final RuleService ruleService;
    private final LeaveCarryService leaveCarryService;
    private final LeaveBalanceSnapshotRepository snapshotRepository;
    private final UserRepository userRepository;

    /**
     * Từ khoá nhận diện chức danh quản lý khi rule chưa cấu hình. "lead" cố ý không nằm trong
     * danh sách: "Team Lead" chỉ là nhãn tổ chức, không phải chức danh được hưởng phép quản lý
     * (khớp với "leader" thì vẫn bắt được "Software Development Leader").
     */
    private static final List<String> DEFAULT_MANAGER_TITLE_KEYWORDS = List.of(
            "manager", "leader", "head", "trưởng", "giám đốc", "director", "chief");

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public Map<String, Object> balanceOf(UUID userId) {
        LocalDate today = LocalDate.now();
        int year = today.getYear();
        if (userId == null) {
            return Map.of("granted", 0, "used", 0, "remaining", 0,
                    "annualRemaining", 0, "carriedRemaining", 0, "annualYear", year);
        }

        List<LeaveType> leaveTypes = leaveTypeRepository.findAll();
        // Cấu hình "trừ phép năm" của từng loại là nguồn sự thật duy nhất (AL mặc định).
        Set<String> deductTypes = leaveTypes.stream()
                .filter(lt -> Boolean.TRUE.equals(lt.getDeductsAnnualLeave()))
                .map(lt -> lt.getCode().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());

        List<LeaveLedgerEntry> entries = new ArrayList<>(
                leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId));
        entries.sort(Comparator.comparing(LeaveLedgerEntry::getCreatedAt,
                Comparator.nullsFirst(Comparator.naturalOrder())));

        LeaveCarryCalculator.Result carry = leaveCarryService.stateOf(entries, today);
        LeaveCarryCalculator.Rule carryRule = leaveCarryService.rule();

        BigDecimal annualGrant = BigDecimal.ZERO;
        BigDecimal seniorityGrant = BigDecimal.ZERO;
        BigDecimal adjust = BigDecimal.ZERO;
        BigDecimal used = BigDecimal.ZERO;
        BigDecimal sickUsed = BigDecimal.ZERO;
        Map<String, BigDecimal> usedByType = new HashMap<>();

        for (LeaveLedgerEntry e : entries) {
            LocalDate at = LeaveCarryCalculator.effectiveDateOf(e);
            if (at == null || at.getYear() != year) continue;
            if (LeaveCarryCalculator.isCarryGrant(e)) continue; // phép tồn do CarryService lo
            BigDecimal amount = e.getAmount() == null ? BigDecimal.ZERO : e.getAmount();
            String reason = e.getReason() == null ? "" : e.getReason().toLowerCase(Locale.ROOT);
            boolean affectsAnnual = LeaveCarryCalculator.isAnnual(e, deductTypes);

            String leaveTypeCode = e.getLeaveType() == null ? null : e.getLeaveType().toUpperCase(Locale.ROOT);
            // ADJUST gắn request là bút toán đối soát ngày lễ: dương = hoàn lại,
            // âm = trừ thêm. ADJUST tay không có request_id nên không phải ngày đã nghỉ.
            BigDecimal usedDelta = null;
            if ("USED".equalsIgnoreCase(e.getAction())) usedDelta = amount.abs();
            else if ("ADJUST".equalsIgnoreCase(e.getAction()) && e.getRequestId() != null) usedDelta = amount.negate();
            if (leaveTypeCode != null && usedDelta != null) {
                usedByType.merge(leaveTypeCode, usedDelta, BigDecimal::add);
                if ("S".equalsIgnoreCase(leaveTypeCode)) sickUsed = sickUsed.add(usedDelta);
            }
            if (!affectsAnnual) continue;

            switch (String.valueOf(e.getAction()).toUpperCase(Locale.ROOT)) {
                case "GRANT" -> {
                    if (reason.contains("thâm niên")) seniorityGrant = seniorityGrant.add(amount);
                    else annualGrant = annualGrant.add(amount);
                }
                case "USED" -> used = used.add(amount.abs());
                case "ADJUST" -> adjust = adjust.add(amount);
                default -> { /* EXPIRED thuộc phép tồn; action lạ bỏ qua */ }
            }
        }

        BigDecimal usedFromCarry = carry.usedFromCarry();
        BigDecimal annualRemaining = annualGrant.add(seniorityGrant).add(adjust)
                .subtract(used.subtract(usedFromCarry));
        BigDecimal carriedRemaining = carry.remaining();

        Map<String, Object> map = new HashMap<>();
        map.put("granted", annualGrant.add(seniorityGrant).add(carry.granted()));
        map.put("used", used);
        map.put("remaining", annualRemaining.add(carriedRemaining));
        map.put("annualRemaining", annualRemaining);
        map.put("carriedRemaining", carriedRemaining);
        map.put("expiredCarry", carry.toExpire());
        map.put("carryStatus", carry.status());
        map.put("seniority", seniorityGrant);
        map.put("adjust", adjust);
        map.put("sickUsed", sickUsed);
        map.put("annualEntitlement", annualGrant.add(seniorityGrant).add(adjust));
        map.put("annualUsed", used.subtract(usedFromCarry).max(BigDecimal.ZERO));
        map.put("usedFromCarry", usedFromCarry);
        map.put("carriedGrant", carry.granted());

        // Phép chức vụ là một KHOẢN RIÊNG trong tổng phép năm đã cấp (không cộng thêm lần nữa).
        //
        // Cơ sở tính là CHỨC DANH (position_name), không phải cây quản lý và không phải `role`:
        //  - Cây quản lý quyết định QUYỀN duyệt/menu. Ai được giao quản lý tạm thời thì duyệt
        //    đơn, nhưng không vì thế mà tự nhiên được thưởng phép chức vụ.
        //  - `role` là quyền hệ thống (HR vẫn có thể mang chức danh trưởng phòng) nên cũng không
        //    dùng để tính phúc lợi.
        Map<String, Object> positionRule = ruleService.get("leave_position_bonus");
        String positionName = userRepository.findById(userId).map(User::getPositionName).orElse(null);
        boolean managerTitle = hasManagerTitle(positionName, positionRule.get("manager_title_keywords"));
        Object bonusRaw = managerTitle
                ? positionRule.get("manager_bonus_days") : positionRule.get("position_bonus_days");
        BigDecimal positionBonus = parseDecimal(bonusRaw).max(BigDecimal.ZERO)
                .min(annualGrant.max(BigDecimal.ZERO));
        map.put("positionBonus", positionBonus);
        map.put("baseAnnual", annualGrant.subtract(positionBonus));

        // Thông tin hiển thị: hạn bảo lưu lấy từ rule + năm của khoản tồn đang áp dụng.
        Integer carryYear = carry.carryYear();
        LocalDate expiry = carry.expiryDate();
        if (expiry == null) expiry = LocalDate.of(year, month(carryRule.expireFrom()), day(carryRule.expireFrom()));
        int originYear = carryYear == null ? year - 1 : carryYear - 1;
        map.put("annualYear", year);
        map.put("carriedYear", originYear);
        map.put("carriedExpiryDate", expiry.format(DMY));
        map.put("carryMaxKeepDays", carryRule.maxKeepDays());
        map.put("carryCapFrom", formatMonthDay(year, carryRule.keepAllUntil()));
        map.put("carryExpireFrom", formatMonthDay(year, carryRule.expireFrom()));
        map.put("policyNotice", policyNotice(carry, carryRule, year, originYear, expiry));

        List<Map<String, Object>> byType = new ArrayList<>();
        for (LeaveType lt : leaveTypes) {
            if (!Boolean.TRUE.equals(lt.getIsActive())) continue;
            Map<String, Object> m = new HashMap<>();
            m.put("code", lt.getCode());
            m.put("name", lt.getName());
            m.put("used", usedByType.getOrDefault(lt.getCode().toUpperCase(Locale.ROOT), BigDecimal.ZERO));
            m.put("defaultDays", lt.getDefaultDays());
            m.put("unit", lt.getUnit());
            byType.add(m);
        }
        map.put("byType", byType);

        // Số dư đầu kỳ HR chốt từ CSV (migrate hiện trạng) thay cho phần sổ cũ, nhưng
        // phép tồn vẫn chịu quy định bảo lưu và bút toán sau lần nhập vẫn được cộng/trừ tiếp.
        applySnapshotOverride(userId, year, today, entries, deductTypes, carryRule, map, byType);
        return map;
    }

    private void applySnapshotOverride(UUID userId, int year, LocalDate today,
                                       List<LeaveLedgerEntry> entries, Set<String> deductTypes,
                                       LeaveCarryCalculator.Rule carryRule,
                                       Map<String, Object> map, List<Map<String, Object>> byType) {
        LeaveBalanceSnapshot snapshot = snapshotRepository.findByUserIdAndYear(userId, year).orElse(null);
        if (snapshot == null) return;

        LeaveCarryCalculator.BaselineMovement move = LeaveCarryCalculator.movementsSince(
                carryRule, deductTypes, entries, snapshot.movementAnchor(), year);
        BigDecimal postUsed = move.used();
        BigDecimal postAdjust = move.adjust();

        BigDecimal usedAtImport = nz(snapshot.getUsedDays());
        BigDecimal carriedGrant = nz(snapshot.getCarriedDays());
        BigDecimal totalAtImport = nz(snapshot.getTotalRemainingDays());
        // Tồn không thể vượt tổng còn — dữ liệu nhập lệch thì kẹp lại để phần năm tại chỗ không âm.
        if (carriedGrant.compareTo(totalAtImport) > 0) carriedGrant = totalAtImport;
        BigDecimal annualAtImport = totalAtImport.subtract(carriedGrant);

        // Đã cắt ở mốc trước (01/04) thì mốc sau (01/07) chỉ còn phần chưa cắt.
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                carryRule, year, today, carriedGrant, move.usageWindow(), annualAtImport,
                LeaveCarryCalculator.expiredForYear(entries, year, snapshot.movementAnchor()));

        BigDecimal used = usedAtImport.add(postUsed);
        BigDecimal annualUsed = used.subtract(capped.usedFromCarry()).max(BigDecimal.ZERO);
        BigDecimal annualRemaining = annualAtImport.add(postAdjust)
                .subtract(postUsed.subtract(capped.usedFromCarry()).max(BigDecimal.ZERO));
        BigDecimal carriedRemaining = capped.remaining();
        BigDecimal annualEntitlement = annualRemaining.add(annualUsed);

        map.put("used", used);
        map.put("annualUsed", annualUsed);
        map.put("annualRemaining", annualRemaining);
        map.put("carriedRemaining", carriedRemaining);
        map.put("remaining", annualRemaining.add(carriedRemaining));
        map.put("annualEntitlement", annualEntitlement);
        // "granted" không gồm adjust (giống nhánh sổ) để UI cộng lại đúng một lần khi
        // hiển thị tổng hưởng = granted + adjust − expiredCarry.
        map.put("granted", annualEntitlement.subtract(postAdjust).add(carriedGrant));
        map.put("carriedGrant", carriedGrant);
        map.put("usedFromCarry", capped.usedFromCarry());
        map.put("expiredCarry", capped.toExpire());
        map.put("carryStatus", capped.status());
        map.put("adjust", postAdjust);
        // Số HR chốt đã là tổng phép năm (gồm chức vụ) nên dải phân bổ phải lấy từ đây,
        // không lấy từ GRANT trong sổ — sổ chỉ còn bút toán sau lần nhập.
        map.put("positionBonus", BigDecimal.ZERO);
        map.put("baseAnnual", annualEntitlement
                .subtract(nz((BigDecimal) map.get("seniority"))).max(BigDecimal.ZERO));
        // Mốc đầu kỳ: sổ phép chỉ còn là nguồn số dư từ sau thời điểm nhập, nên màn hình
        // sổ cần mốc + số dư mở để cột "Số dư sau" không cộng dồn từ số cũ đã bị thay.
        map.put("openingRemaining", totalAtImport);
        map.put("balanceOpenedAt", snapshot.getImportedAt() == null ? null : snapshot.getImportedAt().toString());
        map.put("policyNotice", switch (capped.status()) {
            case "EXPIRED" -> "Phép tồn năm cũ đã hết hạn từ " + carryRule.expireFrom() + " theo quy định.";
            case "CAPPED" -> "Phép tồn năm cũ chỉ giữ tối đa " + carryRule.maxKeepDays()
                    + " ngày từ " + carryRule.keepAllUntil() + " theo quy định.";
            default -> "";
        });
        // Trang phép cá nhân tách "đã dùng" theo loại nghỉ; số đầu kỳ chỉ có tổng nên
        // gán phần đó cho AL để không hiển thị 0 ngày đã dùng.
        for (Map<String, Object> type : byType) {
            if ("AL".equalsIgnoreCase(String.valueOf(type.get("code")))) {
                type.put("used", used);
            }
        }
    }


    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String policyNotice(LeaveCarryCalculator.Result carry,
                                       LeaveCarryCalculator.Rule rule,
                                       int year, int originYear, LocalDate expiry) {
        if (carry.carryYear() == null || carry.granted().signum() <= 0) {
            return "";
        }
        String expiryHuman = expiry.format(DMY);
        return switch (carry.status()) {
            case "EXPIRED" -> "Phép tồn năm " + originYear + " đã hết hiệu lực từ " + expiryHuman;
            case "CAPPED" -> "Từ " + formatMonthDay(year, rule.keepAllUntil())
                    + " chỉ giữ tối đa " + rule.maxKeepDays() + " ngày phép tồn";
            default -> "Phép tồn năm " + originYear + " dùng được đến hết "
                    + expiry.minusDays(1).format(DMY);
        };
    }

    private static String formatMonthDay(int year, String md) {
        return LocalDate.of(year, month(md), day(md)).format(DMY);
    }

    private static int month(String md) {
        int idx = md.indexOf('-');
        return parseInt(idx < 0 ? md : md.substring(0, idx), 7);
    }

    private static int day(String md) {
        int idx = md.indexOf('-');
        return parseInt(idx < 0 ? "1" : md.substring(idx + 1), 1);
    }

    private static int parseInt(Object value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static BigDecimal parseDecimal(Object value) {
        try {
            return value == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(value));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    /**
     * Chức danh có phải cấp quản lý không — so khớp không phân biệt hoa/thường với danh sách
     * từ khoá của rule (HR sửa được ở màn Bộ quy tắc), mặc định dùng
     * {@link #DEFAULT_MANAGER_TITLE_KEYWORDS}.
     */
    private static boolean hasManagerTitle(String positionName, Object keywordsRaw) {
        if (positionName == null || positionName.isBlank()) return false;
        List<String> keywords = DEFAULT_MANAGER_TITLE_KEYWORDS;
        if (keywordsRaw instanceof List<?> configured && !configured.isEmpty()) {
            keywords = configured.stream()
                    .filter(k -> k != null && !String.valueOf(k).isBlank())
                    .map(String::valueOf)
                    .toList();
        }
        String name = positionName.toLowerCase(Locale.ROOT);
        return keywords.stream()
                .map(k -> k.toLowerCase(Locale.ROOT))
                .anyMatch(name::contains);
    }
}
