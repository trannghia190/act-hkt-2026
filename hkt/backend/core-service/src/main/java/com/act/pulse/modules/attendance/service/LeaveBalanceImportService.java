package com.act.pulse.modules.attendance.service;

import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.attendance.dto.response.LeaveBalanceImportResultDto;
import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.Team;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.LeaveBalanceSnapshotRepository;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Nhập CSV số dư phép (giá trị tuyệt đối) cho nhiều nhân viên — dùng khi hệ thống mới
 * chạy, sổ phép chưa khớp thực tế và HR cần chốt lại số dư đầu kỳ.
 * <p>Xem trước ({@code apply=false}) chỉ so sánh, không ghi. Áp dụng ({@code apply=true})
 * upsert snapshot theo (nhân viên, năm hiện tại) và ghi audit log từng người — nhờ đó
 * {@link LeaveBalanceService} lấy 3 cột HR nhập làm số dư đầu kỳ, còn các bút toán phát
 * sinh sau đó (duyệt đơn, điều chỉnh, cấp phép) vẫn cộng/trừ tiếp bình thường và
 * {@link LeaveCarryService} dùng chính mốc này khi kết chuyển sang năm sau. Phép tồn
 * nhập vẫn chịu quy định bảo lưu nên file vượt quy định sẽ được cảnh báo ở bước xem trước.</p>
 */
@Service
@RequiredArgsConstructor
public class LeaveBalanceImportService {

    private static final BigDecimal MAX_DAYS = BigDecimal.valueOf(366);
    private static final int MAX_SCALE = 2;

    private final UserRepository userRepository;
    private final LeaveBalanceSnapshotRepository snapshotRepository;
    private final LeaveBalanceService leaveBalanceService;
    private final LeaveCarryService leaveCarryService;
    private final AuditLogRepository auditLogRepository;
    private final TeamRepository teamRepository;
    private final LeaveLedgerRepository leaveLedgerRepository;

    public byte[] generateTemplate() {
        // Dựng sẵn một dòng cho mỗi nhân viên còn làm việc để HR chỉ cần điền tham số.
        List<LeaveBalanceCsvParser.TemplateRow> employees = userRepository
                .findActiveEmployeesOrderByCode().stream()
                .map(u -> new LeaveBalanceCsvParser.TemplateRow(u.getEmployeeCode(), u.getFullName()))
                .toList();
        return LeaveBalanceCsvParser.templateBytes(employees);
    }

    @Transactional(readOnly = true)
    public LeaveBalanceImportResultDto preview(MultipartFile file) {
        return importCsv(file, false);
    }

    @Transactional
    public LeaveBalanceImportResultDto apply(MultipartFile file) {
        return importCsv(file, true);
    }

    private LeaveBalanceImportResultDto importCsv(MultipartFile file, boolean apply) {
        String content = readCsv(file);
        LeaveBalanceCsvParser.ParseResult parsed = LeaveBalanceCsvParser.parse(content);

        LocalDate today = LocalDate.now();
        LocalDateTime importedAt = LocalDateTime.now();
        String actorCode = CurrentUser.employeeCode();
        UUID actorId = CurrentUser.userId();
        String actorName = actorId == null ? null
                : userRepository.findById(actorId).map(User::getFullName).orElse(null);

        List<LeaveBalanceImportResultDto.RowResult> rows = new ArrayList<>();
        List<LeaveBalanceImportResultDto.RowError> errors = new ArrayList<>(parsed.errors().stream()
                .map(e -> new LeaveBalanceImportResultDto.RowError(
                        e.rowNumber(), e.employeeCode(), e.fullName(), e.message()))
                .toList());
        Set<String> seenCodes = new HashSet<>();

        for (LeaveBalanceCsvParser.CsvRow row : parsed.rows()) {
            String code = row.employeeCode().trim();
            String normalizedCode = code.toUpperCase(Locale.ROOT);
            if (!seenCodes.add(normalizedCode)) {
                errors.add(error(row, "Mã NV bị trùng trong file"));
                continue;
            }

            Optional<User> found = userRepository.findByEmployeeCodeIgnoreCase(code);
            if (found.isEmpty()) {
                errors.add(error(row, "Không tìm thấy nhân viên với mã " + code));
                continue;
            }
            User user = found.get();
            if ("INACTIVE".equalsIgnoreCase(user.getStatus())) {
                errors.add(error(row, "Nhân viên đã nghỉ việc (INACTIVE)"));
                continue;
            }

            List<String> warnings = new ArrayList<>();
            try {
                BigDecimal used = validateDays(row.used(), "Phép đã sử dụng");
                BigDecimal carried = validateDays(row.carried(), "Phép tồn năm cũ");
                BigDecimal totalRemaining = validateDays(row.totalRemaining(), "Phép còn lại");
                if (carried.compareTo(totalRemaining) > 0) {
                    throw new IllegalArgumentException("Phép tồn năm cũ (" + plain(carried)
                            + ") lớn hơn tổng phép còn lại (" + plain(totalRemaining) + ")");
                }

                // Ngày chốt quyết định số dư "tính đến hết ngày nào": bút toán từ hôm sau mới
                // cộng/trừ tiếp, và năm của số dư lấy theo ngày chốt chứ không phải ngày nhập.
                LocalDate cutoff = row.cutoffDate() == null ? today : row.cutoffDate();
                if (cutoff.isAfter(today)) {
                    throw new IllegalArgumentException("Ngày chốt " + cutoff + " ở tương lai — "
                            + "số dư không thể tính đến ngày chưa tới");
                }
                int year = cutoff.getYear();
                if (cutoff.isBefore(today)) {
                    warnings.add("File chốt ngày " + fmtDate(cutoff) + ": bút toán từ "
                            + fmtDate(cutoff.plusDays(1)) + " trở đi vẫn được cộng/trừ tiếp");
                }
                if (year != today.getYear()) {
                    warnings.add("Số dư nhập cho năm " + year);
                }

                Map<String, Object> current = leaveBalanceService.balanceOf(user.getId());
                BigDecimal currentUsed = decimal(current.get("annualUsed"));
                BigDecimal currentCarried = decimal(current.get("carriedRemaining"));
                BigDecimal currentRemaining = decimal(current.get("remaining"));

                boolean nameMatches = row.fullName().isBlank()
                        || LeaveBalanceCsvParser.normalize(row.fullName())
                        .equals(LeaveBalanceCsvParser.normalize(user.getFullName()));
                if (!nameMatches) {
                    warnings.add("Tên trong file khác hồ sơ (" + user.getFullName() + ")");
                }
                appendCarryWarnings(warnings, carried, totalRemaining.subtract(carried), year);

                rows.add(new LeaveBalanceImportResultDto.RowResult(
                        row.rowNumber(), user.getEmployeeCode(), user.getFullName(),
                        teamName(user),
                        currentUsed, currentCarried, currentRemaining,
                        used, carried, totalRemaining, totalRemaining.subtract(carried),
                        cutoff, nameMatches, warnings));

                if (apply) {
                    upsertSnapshot(user, year, cutoff, used, carried, totalRemaining, actorId, importedAt);
                    // Ghi dòng "Số dư đầu kỳ" vào chính sổ phép: đây là thay đổi lớn nhất đời
                    // số dư của nhân viên, không thể chỉ nằm trong audit log.
                    writeOpeningEntry(user, year, cutoff, totalRemaining, actorId, actorName, importedAt);
                    writeAudit(user, year, cutoff, actorId, actorCode, actorName,
                            currentUsed, currentCarried, currentRemaining,
                            used, carried, totalRemaining);
                }
            } catch (IllegalArgumentException ex) {
                errors.add(error(row, ex.getMessage()));
            }
        }

        return new LeaveBalanceImportResultDto(
                parsed.totalRows(), rows.size(), errors.size(), apply, rows, errors);
    }

    /**
     * Số tồn HR nhập vẫn chịu quy định bảo lưu hiện hành — cảnh báo trước khi áp dụng để
     * HR biết số thực nhận trên hệ thống có thể thấp hơn số trong file.
     */
    private void appendCarryWarnings(List<String> warnings, BigDecimal carried,
                                     BigDecimal annualAtImport, int year) {
        if (carried.signum() <= 0) return;
        LeaveCarryCalculator.Rule rule = leaveCarryService.rule();
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, year, LocalDate.now(), carried, BigDecimal.ZERO, annualAtImport, BigDecimal.ZERO);
        if ("EXPIRED".equals(capped.status())) {
            warnings.add("Phép tồn " + plain(carried) + " ngày đã quá hạn bảo lưu ngày "
                    + rule.expireFrom() + " nên sẽ bị cắt về 0");
        } else if (capped.remaining().compareTo(carried) < 0) {
            warnings.add("Phép tồn " + plain(carried) + " ngày chỉ giữ tối đa "
                    + rule.maxKeepDays() + " ngày từ " + rule.keepAllUntil() + " theo quy định");
        }
    }

    private void upsertSnapshot(User user, int year, LocalDate cutoff, BigDecimal used, BigDecimal carried,
                                BigDecimal totalRemaining, UUID actorId, LocalDateTime importedAt) {
        LeaveBalanceSnapshot snapshot = snapshotRepository
                .findByUserIdAndYear(user.getId(), year)
                .orElseGet(() -> LeaveBalanceSnapshot.builder()
                        .userId(user.getId()).year(year).build());
        snapshot.setUsedDays(used);
        snapshot.setCarriedDays(carried);
        snapshot.setTotalRemainingDays(totalRemaining);
        snapshot.setCutoffDate(cutoff);
        snapshot.setNote("Nhập từ CSV ngày " + LocalDate.now() + ", số dư chốt đến hết " + cutoff);
        snapshot.setImportedBy(actorId);
        snapshot.setImportedAt(importedAt);
        snapshotRepository.save(snapshot);
    }

    /**
     * Dòng mốc trong sổ phép để nhân viên/HR thấy đúng lúc số dư được chốt lại.
     * Action riêng {@code OPENING} — không phải GRANT/ADJUST/USED nên mọi phép tính
     * cộng dồn (kết chuyển, cắt tồn, quỹ khả dụng) đều bỏ qua; chỉ dùng để neo hiển thị.
     */
    private void writeOpeningEntry(User user, int year, LocalDate cutoff, BigDecimal totalRemaining,
                                   UUID actorId, String actorName, LocalDateTime importedAt) {
        String reason = "Số dư đầu kỳ năm " + year + ", chốt đến hết " + fmtDate(cutoff)
                + (actorName == null ? "" : " — HR: " + actorName);
        LeaveLedgerEntry existing = leaveLedgerRepository
                .findByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .filter(e -> "OPENING".equalsIgnoreCase(e.getAction()))
                .filter(e -> {
                    LocalDate at = LeaveCarryCalculator.effectiveDateOf(e);
                    return at != null && at.getYear() == year;
                })
                .findFirst().orElse(null);
        if (existing == null) {
            existing = LeaveLedgerEntry.builder()
                    .userId(user.getId()).leaveType("AL").action("OPENING")
                    .amount(totalRemaining).balanceAfter(totalRemaining)
                    .reason(reason).performedBy(actorId).performedBySystem(false)
                    .effectiveDate(cutoff).build();
            existing.setCreatedAt(importedAt);
        } else {
            // Nhập lại trong cùng năm: cập nhật đúng dòng mốc thay vì chồng thêm một mốc nữa.
            existing.setAmount(totalRemaining);
            existing.setBalanceAfter(totalRemaining);
            existing.setEffectiveDate(cutoff);
            existing.setReason(reason);
            existing.setPerformedBy(actorId);
            // Mốc mở sổ phải trùng lúc nhập lần mới, nếu không sổ sẽ coi dòng mốc là
            // bút toán cũ (trước mốc) và mất số dư mở để cộng dồn.
            existing.setCreatedAt(importedAt);
        }
        leaveLedgerRepository.save(existing);
    }

    private void writeAudit(User user, int year, LocalDate cutoff, UUID actorId, String actorCode,
                            String actorName,
                            BigDecimal oldUsed, BigDecimal oldCarried, BigDecimal oldRemaining,
                            BigDecimal used, BigDecimal carried, BigDecimal totalRemaining) {
        AuditLog log = AuditLog.builder()
                .action("IMPORT_LEAVE_BALANCE")
                .entityName("LEAVE_BALANCE_SNAPSHOT")
                .entityId(user.getEmployeeCode())
                .userId(actorId)
                .userCode(actorCode)
                .userName(actorName)
                .oldValue("dùng=" + plain(oldUsed) + "; tồn=" + plain(oldCarried)
                        + "; còn=" + plain(oldRemaining))
                .newValue("dùng=" + plain(used) + "; tồn=" + plain(carried)
                        + "; còn=" + plain(totalRemaining))
                .reason("Nhập CSV số dư phép năm " + year + ", chốt đến hết " + fmtDate(cutoff))
                .build();
        log.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(log);
    }

    private String teamName(User user) {
        if (user.getTeamId() == null) return null;
        return teamRepository.findById(user.getTeamId()).map(Team::getName).orElse(null);
    }

    private static BigDecimal validateDays(BigDecimal value, String label) {
        if (value.signum() < 0) {
            throw new IllegalArgumentException(label + " không được âm (nhận được " + value.toPlainString() + ")");
        }
        if (value.compareTo(MAX_DAYS) > 0) {
            throw new IllegalArgumentException(label + " quá lớn (tối đa " + MAX_DAYS + " ngày, nhận được "
                    + value.toPlainString() + ")");
        }
        if (value.stripTrailingZeros().scale() > MAX_SCALE) {
            throw new IllegalArgumentException(label + " chỉ nhận tối đa " + MAX_SCALE
                    + " chữ số thập phân (nhận được " + value.toPlainString() + ")");
        }
        return value.setScale(MAX_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(Object value) {
        if (value instanceof BigDecimal bd) return bd;
        if (value == null) return BigDecimal.ZERO;
        return new BigDecimal(String.valueOf(value));
    }

    private static String plain(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static String fmtDate(LocalDate date) {
        return date == null ? "" : date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    private static LeaveBalanceImportResultDto.RowError error(LeaveBalanceCsvParser.CsvRow row, String message) {
        return new LeaveBalanceImportResultDto.RowError(
                row.rowNumber(), row.employeeCode(), row.fullName(), message);
    }

    private static String readCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn file CSV để nhập");
        }
        String filename = file.getOriginalFilename();
        if (filename != null && !filename.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new IllegalArgumentException("Định dạng file không hợp lệ. Vui lòng chọn file .csv");
        }
        try {
            return new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Không đọc được file CSV");
        }
    }
}
