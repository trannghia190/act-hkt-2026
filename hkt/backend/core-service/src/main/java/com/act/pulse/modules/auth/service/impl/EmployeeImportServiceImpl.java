package com.act.pulse.modules.auth.service.impl;

import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.common.security.Roles;
import com.act.pulse.common.service.EmailService;
import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.Team;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.attendance.service.LeaveAccrualService;
import com.act.pulse.modules.attendance.service.ShiftResolver;
import com.act.pulse.modules.auth.dto.EmployeeImportResultDto;
import com.act.pulse.modules.auth.dto.EmployeeImportResultDto.ImportErrorDetail;
import com.act.pulse.modules.auth.dto.EmployeeImportResultDto.ImportedEmployeeSummary;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.auth.service.EmployeeImportService;
import com.act.pulse.modules.notification.service.NotificationDispatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.dao.DataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeImportServiceImpl implements EmployeeImportService {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final ShiftResolver shiftResolver;
    private final LeaveAccrualService leaveAccrualService;
    private final NotificationDispatcher notificationDispatcher;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogRepository auditLogRepository;

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public byte[] generateTemplate() throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            // Sheet 1: Dữ liệu nhập
            Sheet sheet1 = workbook.createSheet("Danh_Sach_Nhan_Vien");
            sheet1.setDisplayGridlines(true);

            // Font & Styles
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerFont.setFontHeightInPoints((short) 11);

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            CellStyle dataStyle = workbook.createCellStyle();
            dataStyle.setBorderTop(BorderStyle.THIN);
            dataStyle.setBorderBottom(BorderStyle.THIN);
            dataStyle.setBorderLeft(BorderStyle.THIN);
            dataStyle.setBorderRight(BorderStyle.THIN);
            dataStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            CellStyle centerDataStyle = workbook.createCellStyle();
            centerDataStyle.cloneStyleFrom(dataStyle);
            centerDataStyle.setAlignment(HorizontalAlignment.CENTER);

            String[] headers = {
                    "Mã nhân viên (tùy chọn)",
                    "Họ và tên (*)",
                    "Số điện thoại",
                    "Email đăng nhập (*)",
                    "Phòng ban (*)",
                    "Nhóm",
                    "Chức danh / Vị trí (*)",
                    "Quản lý trực tiếp (Mã NV hoặc Email)",
                    "Ngày vào làm (dd/MM/yyyy)",
                    "Vai trò (*)",
                    "Mật khẩu khởi tạo",
                    "Loại nhân viên (Chính thức/Thử việc)"
            };

            Row headerRow = sheet1.createRow(0);
            headerRow.setHeightInPoints(28);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // Dữ liệu mẫu (3 dòng chuẩn phản ánh đúng cấu trúc Hồ sơ cá nhân)
            String[][] sampleData = {
                    {"ASC001", "Nguyễn Văn An", "0912345678", "an.nv@ascendtech.vn", "Khối Kỹ Thuật", "Sirius Core", "Kỹ sư Phần mềm", "05ACT", "15/01/2026", "EMPLOYEE", "", "Chính thức"},
                    {"ASC002", "Trần Thị Bích", "0987654321", "bich.tt@ascendtech.vn", "Khối Nhân Sự", "Tuyển Dụng & Đào Tạo", "Chuyên viên Tuyển dụng", "01HR", "01/02/2026", "HR", "", "Chính thức"},
                    {"ASC003", "Lê Hoàng Long", "0909123456", "long.lh@ascendtech.vn", "Khối Kỹ Thuật", "Sirius Backend", "Trưởng phòng Kỹ thuật", "tung.nguyen@act-corp.internal", "10/02/2026", "MANAGER", "Act@Pass2026", "Thử việc"}
            };

            for (int r = 0; r < sampleData.length; r++) {
                Row row = sheet1.createRow(r + 1);
                row.setHeightInPoints(22);
                for (int c = 0; c < sampleData[r].length; c++) {
                    Cell cell = row.createCell(c);
                    cell.setCellValue(sampleData[r][c]);
                    if (c == 0 || c == 2 || c == 7 || c == 8 || c == 9) {
                        cell.setCellStyle(centerDataStyle);
                    } else {
                        cell.setCellStyle(dataStyle);
                    }
                }
            }

            // Set column width hợp lý
            for (int i = 0; i < headers.length; i++) {
                sheet1.autoSizeColumn(i);
                if (sheet1.getColumnWidth(i) < 18 * 256) {
                    sheet1.setColumnWidth(i, 20 * 256);
                } else {
                    sheet1.setColumnWidth(i, sheet1.getColumnWidth(i) + 4 * 256);
                }
            }

            // Sheet 2: Danh Mục Tham Chiếu & Hướng Dẫn
            Sheet sheet2 = workbook.createSheet("Danh_Muc_Tham_Chieu");
            sheet2.setDisplayGridlines(true);

            Font sectionFont = workbook.createFont();
            sectionFont.setBold(true);
            sectionFont.setColor(IndexedColors.DARK_BLUE.getIndex());
            sectionFont.setFontHeightInPoints((short) 12);

            CellStyle sectionStyle = workbook.createCellStyle();
            sectionStyle.setFont(sectionFont);

            CellStyle subHeaderStyle = workbook.createCellStyle();
            Font subHeaderFont = workbook.createFont();
            subHeaderFont.setBold(true);
            subHeaderFont.setColor(IndexedColors.WHITE.getIndex());
            subHeaderStyle.setFont(subHeaderFont);
            subHeaderStyle.setFillForegroundColor(IndexedColors.GREY_50_PERCENT.getIndex());
            subHeaderStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            subHeaderStyle.setAlignment(HorizontalAlignment.CENTER);

            int rowIdx = 0;

            // 1. Vai trò hợp lệ
            Row titleRoleRow = sheet2.createRow(rowIdx++);
            Cell titleRoleCell = titleRoleRow.createCell(0);
            titleRoleCell.setCellValue("1. DANH MỤC VAI TRÒ (ROLE) HỢP LỆ");
            titleRoleCell.setCellStyle(sectionStyle);

            Row roleHRow = sheet2.createRow(rowIdx++);
            roleHRow.createCell(0).setCellValue("Mã Vai Trò (Điền vào Excel)");
            roleHRow.getCell(0).setCellStyle(subHeaderStyle);
            roleHRow.createCell(1).setCellValue("Tên Vai Trò");
            roleHRow.getCell(1).setCellStyle(subHeaderStyle);
            roleHRow.createCell(2).setCellValue("Ghi chú / Quyền hạn");
            roleHRow.getCell(2).setCellStyle(subHeaderStyle);

            String[][] rolesRef = {
                    {"EMPLOYEE", "Nhân viên", "Tạo đơn, chấm công, nộp mục tiêu OKR, xem bảng công"},
                    {"MANAGER", "Cấp Quản lý", "Duyệt đơn cấp dưới, đánh giá OKR nhóm, quản lý ca. Hưởng phép chức vụ"},
                    {"HR", "Nhân sự", "Quản lý nhân viên, ca/lễ, chốt công, duyệt đơn toàn công ty. KHÔNG hưởng phép chức vụ"},
                    {"HR_MANAGER", "Trưởng/Phó phòng Nhân sự", "Như HR và hưởng phép chức vụ như cấp quản lý"},
                    {"ADMIN", "Quản trị Toàn quyền", "Toàn quyền quản trị kỹ thuật và phân quyền hệ thống. KHÔNG hưởng phép chức vụ"}
            };
            for (String[] rf : rolesRef) {
                Row r = sheet2.createRow(rowIdx++);
                r.createCell(0).setCellValue(rf[0]);
                r.createCell(1).setCellValue(rf[1]);
                r.createCell(2).setCellValue(rf[2]);
            }

            rowIdx++; // Dòng trống

            // 2. Danh mục Phòng ban & Nhóm hiện có
            Row titleTeamRow = sheet2.createRow(rowIdx++);
            Cell titleTeamCell = titleTeamRow.createCell(0);
            titleTeamCell.setCellValue("2. PHÒNG BAN & NHÓM HIỆN CÓ TRÊN HỆ THỐNG");
            titleTeamCell.setCellStyle(sectionStyle);

            Row teamHRow = sheet2.createRow(rowIdx++);
            teamHRow.createCell(0).setCellValue("Phòng ban / Khối");
            teamHRow.getCell(0).setCellStyle(subHeaderStyle);
            teamHRow.createCell(1).setCellValue("Nhóm trực thuộc");
            teamHRow.getCell(1).setCellStyle(subHeaderStyle);
            teamHRow.createCell(2).setCellValue("Ghi chú");
            teamHRow.getCell(2).setCellStyle(subHeaderStyle);

            List<Team> allTeams = teamRepository.findAll();
            Map<UUID, Team> teamIdMap = allTeams.stream().collect(Collectors.toMap(Team::getId, t -> t, (a, b) -> a));
            if (allTeams.isEmpty()) {
                Row r = sheet2.createRow(rowIdx++);
                r.createCell(0).setCellValue("Khối Kỹ Thuật");
                r.createCell(1).setCellValue("Sirius");
                r.createCell(2).setCellValue("Mặc định");
            } else {
                for (Team t : allTeams) {
                    Row r = sheet2.createRow(rowIdx++);
                    if (t.getParentId() != null && teamIdMap.containsKey(t.getParentId())) {
                        r.createCell(0).setCellValue(teamIdMap.get(t.getParentId()).getName());
                        r.createCell(1).setCellValue(t.getName());
                        r.createCell(2).setCellValue("Nhóm trực thuộc phòng ban");
                    } else {
                        r.createCell(0).setCellValue(t.getName());
                        r.createCell(1).setCellValue("— (Trực thuộc phòng)");
                        r.createCell(2).setCellValue("Phòng ban / Khối cấp cao");
                    }
                }
            }

            rowIdx++; // Dòng trống

            // 3. Danh mục Quản lý hiện có
            Row titleMgrRow = sheet2.createRow(rowIdx++);
            Cell titleMgrCell = titleMgrRow.createCell(0);
            titleMgrCell.setCellValue("3. DANH SÁCH QUẢN LÝ (ĐIỀN MÃ NV HOẶC EMAIL VÀO CỘT 'QUẢN LÝ TRỰC TIẾP')");
            titleMgrCell.setCellStyle(sectionStyle);

            Row mgrHRow = sheet2.createRow(rowIdx++);
            mgrHRow.createCell(0).setCellValue("Mã Nhân Viên");
            mgrHRow.getCell(0).setCellStyle(subHeaderStyle);
            mgrHRow.createCell(1).setCellValue("Họ và Tên");
            mgrHRow.getCell(1).setCellStyle(subHeaderStyle);
            mgrHRow.createCell(2).setCellValue("Email");
            mgrHRow.getCell(2).setCellStyle(subHeaderStyle);
            mgrHRow.createCell(3).setCellValue("Vai trò");
            mgrHRow.getCell(3).setCellStyle(subHeaderStyle);

            List<User> managers = userRepository.findAll().stream()
                    .filter(u -> !"INACTIVE".equalsIgnoreCase(u.getStatus()))
                    .filter(u -> "MANAGER".equalsIgnoreCase(u.getRole()) || Roles.isHrLike(u.getRole()))
                    .limit(20)
                    .toList();

            for (User m : managers) {
                Row r = sheet2.createRow(rowIdx++);
                r.createCell(0).setCellValue(m.getEmployeeCode());
                r.createCell(1).setCellValue(m.getFullName());
                r.createCell(2).setCellValue(m.getEmail());
                r.createCell(3).setCellValue(m.getRole());
            }

            for (int i = 0; i < 4; i++) {
                sheet2.autoSizeColumn(i);
                sheet2.setColumnWidth(i, Math.max(sheet2.getColumnWidth(i) + 4 * 256, 22 * 256));
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }

    @Override
    @Transactional
    public EmployeeImportResultDto importEmployees(MultipartFile file, boolean sendActivationEmail) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn file Excel để import");
        }

        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.toLowerCase().endsWith(".xlsx") && !filename.toLowerCase().endsWith(".xls"))) {
            throw new IllegalArgumentException("Định dạng file không hợp lệ. Vui lòng tải file Excel (.xlsx hoặc .xls)");
        }

        List<ImportedEmployeeSummary> successList = new ArrayList<>();
        List<ImportErrorDetail> errorList = new ArrayList<>();

        Set<String> processedCodesInBatch = new HashSet<>();
        Set<String> processedEmailsInBatch = new HashSet<>();

        UUID defaultShiftId = shiftResolver.standardShiftId();

        // Chuẩn bị danh sách Quản lý để tra cứu nhanh
        Map<String, User> userByCode = new HashMap<>();
        Map<String, User> userByEmail = new HashMap<>();
        userRepository.findAll().forEach(u -> {
            if (u.getEmployeeCode() != null) userByCode.put(u.getEmployeeCode().toUpperCase().trim(), u);
            if (u.getEmail() != null) userByEmail.put(u.getEmail().toLowerCase().trim(), u);
        });

        // Chuẩn bị danh sách Team để tra cứu nhanh
        Map<String, Team> teamByName = new HashMap<>();
        Map<UUID, Team> teamById = new HashMap<>();
        teamRepository.findAll().forEach(t -> {
            if (t.getName() != null) teamByName.put(t.getName().toLowerCase().trim(), t);
            teamById.put(t.getId(), t);
        });

        UUID fallbackManagerId = userByCode.containsKey("05ACT") ? userByCode.get("05ACT").getId() : null;

        int totalDataRows = 0;

        try (Workbook workbook = openWorkbook(file)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IllegalArgumentException("File Excel không có dữ liệu (sheet rỗng)");
            }

            int lastRowNum = sheet.getLastRowNum();

            // Nhận diện linh hoạt thứ tự các cột từ header (dòng 0)
            Row headerRow = sheet.getRow(0);
            int[] columns = detectColumnIndexes(headerRow);
            int colCode = columns[0], colName = columns[1], colPhone = columns[2], colEmail = columns[3],
                    colDept = columns[4], colTeam = columns[5], colPos = columns[6], colMgr = columns[7],
                    colDate = columns[8], colRole = columns[9], colPass = columns[10], colEmpType = columns[11];

            // Fallback nếu không có dòng header chuẩn
            if (colName < 0 && colEmail < 0) {
                colCode = 0; colName = 1; colPhone = 2; colEmail = 3; colDept = 4; colTeam = 5; colPos = 6; colMgr = 7; colDate = 8; colRole = 9; colPass = 10; colEmpType = 11;
            }

            for (int r = 1; r <= lastRowNum; r++) {
                Row row = sheet.getRow(r);
                if (row == null || isRowEmpty(row)) {
                    continue;
                }

                totalDataRows++;
                int rowNumber = r + 1; // Số dòng thực tế trên Excel (bắt đầu từ dòng 2)

                String rawCode = colCode >= 0 ? getCellString(row.getCell(colCode)) : "";
                String fullName = colName >= 0 ? getCellString(row.getCell(colName)) : "";
                String phone = colPhone >= 0 ? getCellString(row.getCell(colPhone)) : "";
                String email = colEmail >= 0 ? getCellString(row.getCell(colEmail)) : "";
                String rawDept = colDept >= 0 ? getCellString(row.getCell(colDept)).trim() : "";
                String rawTeam = colTeam >= 0 ? getCellString(row.getCell(colTeam)).trim() : "";
                String positionName = colPos >= 0 ? getCellString(row.getCell(colPos)) : "";
                String managerRaw = colMgr >= 0 ? getCellString(row.getCell(colMgr)) : "";
                LocalDate joinedDate;
                try {
                    joinedDate = colDate >= 0 ? parseJoinedDate(row.getCell(colDate)) : LocalDate.now();
                } catch (IllegalArgumentException ex) {
                    // Ngày sai trước đây bị âm thầm thay bằng hôm nay — nay báo đúng dòng & giá trị để sửa.
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email, ex.getMessage()));
                    continue;
                }
                String roleStr = colRole >= 0 ? getCellString(row.getCell(colRole)) : "";
                String rawPassword = colPass >= 0 ? getCellString(row.getCell(colPass)) : "";
                String rawEmpType = colEmpType >= 0 ? getCellString(row.getCell(colEmpType)) : "";
                String empTypeLower = rawEmpType.toLowerCase().trim();
                boolean probation = empTypeLower.contains("thử") || empTypeLower.contains("thu viec")
                        || empTypeLower.contains("probation") || empTypeLower.contains("intern");

                // 1. Kiểm tra Họ và Tên
                if (fullName.isBlank()) {
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email, "Họ và tên bắt buộc không được để trống"));
                    continue;
                }

                // 2. Kiểm tra Email
                if (email.isBlank()) {
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email, "Email bắt buộc không được để trống"));
                    continue;
                }
                String normalizedEmail = email.toLowerCase().trim();
                if (!EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email, "Định dạng email không hợp lệ: " + email));
                    continue;
                }
                if (processedEmailsInBatch.contains(normalizedEmail)) {
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email, "Email trùng lặp với dòng khác trong file Excel"));
                    continue;
                }
                User existingActiveUserByEmail = userByEmail.get(normalizedEmail);
                if (existingActiveUserByEmail != null && !"INACTIVE".equalsIgnoreCase(existingActiveUserByEmail.getStatus())) {
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email,
                            "Email đã tồn tại cho nhân viên đang hoạt động (" + existingActiveUserByEmail.getFullName()
                                    + " - " + existingActiveUserByEmail.getEmployeeCode() + ")"));
                    continue;
                }

                // 3. Kiểm tra Mã nhân viên
                String finalCode;
                if (!rawCode.isBlank()) {
                    String normCode = rawCode.toUpperCase().trim();
                    if (processedCodesInBatch.contains(normCode)) {
                        errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email, "Mã nhân viên trùng lặp trong file Excel: " + normCode));
                        continue;
                    }
                    if (userByCode.containsKey(normCode)) {
                        User existingByCode = userByCode.get(normCode);
                        errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email,
                                "Mã nhân viên " + normCode + " đã tồn tại trên hệ thống (" + existingByCode.getFullName() + ")"));
                        continue;
                    }
                    finalCode = normCode;
                } else {
                    finalCode = generateUniqueCode(processedCodesInBatch, userByCode);
                }

                // 4. Xác định Phòng ban & Nhóm (tương tự Hồ sơ cá nhân: teamName & departmentName)
                Team resolvedTeam = null;
                String finalDeptName = "";
                String finalTeamName = "";

                if (!rawDept.isBlank() && !rawTeam.isBlank() && !rawDept.equalsIgnoreCase(rawTeam)) {
                    // Cả 2 đều có: rawDept là Department cha, rawTeam là Team con
                    String deptKey = rawDept.toLowerCase();
                    Team parentDept = teamByName.get(deptKey);
                    if (parentDept == null) {
                        try {
                            parentDept = Team.builder()
                                    .name(rawDept)
                                    .parentId(null)
                                    .isSpecialApproval(false)
                                    .build();
                            parentDept = teamRepository.save(parentDept);
                            teamByName.put(deptKey, parentDept);
                            teamById.put(parentDept.getId(), parentDept);
                        } catch (Exception ex) {
                            log.warn("Không tạo được phòng ban {}: {}", rawDept, ex.getMessage());
                        }
                    }
                    finalDeptName = parentDept != null ? parentDept.getName() : rawDept;

                    String teamKey = rawTeam.toLowerCase();
                    Team childTeam = teamByName.get(teamKey);
                    if (childTeam == null) {
                        try {
                            childTeam = Team.builder()
                                    .name(rawTeam)
                                    .parentId(parentDept != null ? parentDept.getId() : null)
                                    .isSpecialApproval(false)
                                    .build();
                            childTeam = teamRepository.save(childTeam);
                            teamByName.put(teamKey, childTeam);
                            teamById.put(childTeam.getId(), childTeam);
                        } catch (Exception ex) {
                            log.warn("Không tạo được nhóm {}: {}", rawTeam, ex.getMessage());
                        }
                    } else if (childTeam.getParentId() == null && parentDept != null && !childTeam.getId().equals(parentDept.getId())) {
                        try {
                            childTeam.setParentId(parentDept.getId());
                            childTeam = teamRepository.save(childTeam);
                            teamByName.put(teamKey, childTeam);
                            teamById.put(childTeam.getId(), childTeam);
                        } catch (Exception ignored) {}
                    }
                    resolvedTeam = childTeam != null ? childTeam : parentDept;
                    finalTeamName = resolvedTeam != null ? resolvedTeam.getName() : rawTeam;

                } else {
                    String singleName = !rawDept.isBlank() ? rawDept : (!rawTeam.isBlank() ? rawTeam : "Sirius");
                    String singleKey = singleName.toLowerCase();
                    Team t = teamByName.get(singleKey);
                    if (t == null) {
                        try {
                            t = Team.builder()
                                    .name(singleName)
                                    .parentId(null)
                                    .isSpecialApproval(false)
                                    .build();
                            t = teamRepository.save(t);
                            teamByName.put(singleKey, t);
                            teamById.put(t.getId(), t);
                        } catch (Exception ex) {
                            log.warn("Không tạo được team/dept {}: {}", singleName, ex.getMessage());
                        }
                    }
                    resolvedTeam = t;
                    finalTeamName = t != null ? t.getName() : singleName;
                    if (t != null && t.getParentId() != null && teamById.containsKey(t.getParentId())) {
                        finalDeptName = teamById.get(t.getParentId()).getName();
                    } else {
                        finalDeptName = finalTeamName;
                    }
                }

                UUID teamId = resolvedTeam != null ? resolvedTeam.getId() : null;

                // 5. Xác định Vai trò (Role). HR_ADMIN trong file cũ quy về HR — HR bật
                // HR_MANAGER tường minh cho trưởng/phó phòng nhân sự.
                String finalRole = normalizeRole(roleStr);
                if (Roles.HR_LEGACY.equals(finalRole)) finalRole = Roles.HR;

                // 6. Xác định Chức danh (Position)
                String finalPosition = positionName.isBlank() ? "Chuyên viên" : positionName.trim();

                // 7. Xác định Quản lý trực tiếp.
                // Sếp ăn theo nhóm: nhóm có trưởng hợp lệ thì trưởng nhóm thắng cột "Quản lý";
                // chỉ khi nhóm chưa có trưởng mới dùng cột Quản lý / fallback 05ACT.
                UUID managerId = fallbackManagerId;
                String managerDisplayName = "Nguyễn Thanh Tùng (05ACT)";
                String managerCodeRecorded = "05ACT";

                User teamLeader = null;
                if (resolvedTeam != null && resolvedTeam.getLeaderId() != null) {
                    teamLeader = userRepository.findById(resolvedTeam.getLeaderId()).orElse(null);
                    if (teamLeader != null && ("INACTIVE".equalsIgnoreCase(teamLeader.getStatus())
                            || "LOCKED".equalsIgnoreCase(teamLeader.getStatus()))) {
                        teamLeader = null;
                    }
                }
                if (teamLeader != null && !finalCode.equalsIgnoreCase(teamLeader.getEmployeeCode())) {
                    managerId = teamLeader.getId();
                    managerCodeRecorded = teamLeader.getEmployeeCode();
                    managerDisplayName = teamLeader.getFullName() + " (" + teamLeader.getEmployeeCode() + ")";
                } else if (!managerRaw.isBlank()) {
                    String normMgr = managerRaw.trim();
                    User specifiedMgr = null;

                    // 1. Tìm theo Mã nhân viên
                    specifiedMgr = userByCode.get(normMgr.toUpperCase());

                    // 2. Tìm theo Email
                    if (specifiedMgr == null) {
                        specifiedMgr = userByEmail.get(normMgr.toLowerCase());
                    }

                    // 3. Tìm theo Họ và tên
                    if (specifiedMgr == null) {
                        specifiedMgr = userByCode.values().stream()
                                .filter(u -> u.getFullName() != null && u.getFullName().equalsIgnoreCase(normMgr))
                                .findFirst()
                                .orElse(null);
                    }

                    // Nhóm chưa có trưởng nên cột "Quản lý" là nguồn duy nhất — sai thì báo dòng,
                    // không âm thầm gán về 05ACT khiến hồ sơ có sai sếp mà không ai biết.
                    if (specifiedMgr == null) {
                        errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email,
                                "Quản lý trực tiếp \"" + normMgr + "\" không tìm thấy — nhập đúng Mã NV hoặc Email của nhân viên"));
                        continue;
                    }
                    if ("INACTIVE".equalsIgnoreCase(specifiedMgr.getStatus())
                            || "LOCKED".equalsIgnoreCase(specifiedMgr.getStatus())) {
                        errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email,
                                "Quản lý trực tiếp \"" + normMgr + "\" đã nghỉ việc hoặc bị khóa ("
                                        + specifiedMgr.getEmployeeCode() + " - " + specifiedMgr.getFullName() + ")"));
                        continue;
                    }
                    if (specifiedMgr.getEmployeeCode().equalsIgnoreCase(finalCode)) {
                        errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email,
                                "Quản lý trực tiếp không thể là chính nhân viên này (\"" + normMgr + "\")"));
                        continue;
                    }
                    managerId = specifiedMgr.getId();
                    managerCodeRecorded = specifiedMgr.getEmployeeCode();
                    managerDisplayName = specifiedMgr.getFullName() + " (" + specifiedMgr.getEmployeeCode() + ")";
                }

                // 8. Mật khẩu khởi tạo
                String finalPassword = (rawPassword != null && rawPassword.trim().length() >= 6)
                        ? rawPassword.trim()
                        : generateSecureRandomPassword();

                // 9. Khởi tạo và Lưu User
                User newUser = User.builder()
                        .employeeCode(finalCode)
                        .fullName(fullName.trim())
                        .email(normalizedEmail)
                        .phone(phone.isBlank() ? null : phone.trim())
                        .passwordHash(passwordEncoder.encode(finalPassword))
                        .role(finalRole)
                        .positionName(finalPosition)
                        .teamId(teamId)
                        .shiftId(defaultShiftId)
                        .managerId(managerId)
                        .status("ACTIVE")
                        .mustChangePassword(true)
                        .faceEnrolled(false)
                        .hireDate(joinedDate)
                        .joinedDate(joinedDate)
                        .employmentType(probation ? "PROBATION" : "OFFICIAL")
                        .officialDate(probation ? null : joinedDate)
                        .build();

                User savedUser;
                try {
                    savedUser = userRepository.save(newUser);
                } catch (DataAccessException ex) {
                    // Lỗi DB (ràng buộc, kết nối) làm hỏng transaction — ném lại để rollback toàn bộ,
                    // tránh ghi nửa vời rồi commit lỗi.
                    throw ex;
                } catch (RuntimeException ex) {
                    // Lỗi bất ngờ ở một dòng chỉ loại dòng đó, không kéo sập cả file import.
                    log.warn("Không lưu được nhân viên dòng {} ({}): {}", rowNumber, finalCode, ex.getMessage(), ex);
                    errorList.add(new ImportErrorDetail(rowNumber, rawCode, fullName, email,
                            "Không lưu được nhân viên: " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage())));
                    continue;
                }

                // Cập nhật bộ nhớ tra cứu nội bộ
                processedCodesInBatch.add(finalCode);
                processedEmailsInBatch.add(normalizedEmail);
                userByCode.put(finalCode, savedUser);
                userByEmail.put(normalizedEmail, savedUser);

                // Cộng bù sổ phép theo thâm niên
                try {
                    leaveAccrualService.backfillForOnboarding(savedUser);
                } catch (Exception ex) {
                    log.warn("Lỗi cộng bù phép cho {}: {}", savedUser.getEmployeeCode(), ex.getMessage());
                }

                // Gửi thông báo chuông in-app SAU KHI transaction import commit.
                // dispatch() chạy REQUIRES_NEW nên nếu gọi ngay trong transaction này, dòng users
                // vừa save CHƯA commit → transaction mới không thấy user → vi phạm FK
                // notification_preferences.user_id (Postgres SQLState 23503). afterCommit bảo đảm
                // user đã bền vững trước khi tạo bản ghi thông báo.
                final UUID notifyUserId = savedUser.getId();
                final String notifyCode = savedUser.getEmployeeCode();
                Runnable sendOnboardingNotice = () -> {
                    try {
                        notificationDispatcher.dispatch(
                                "ONBOARDING",
                                notifyUserId,
                                "Chào mừng thành viên mới đến với Ascend Tech!",
                                "Tài khoản của bạn đã được khởi tạo thành công. Mã nhân viên: "
                                        + notifyCode + ". Vui lòng đổi mật khẩu ở lần đăng nhập đầu tiên.",
                                "ONBOARDING",
                                "LOW",
                                "/login",
                                "onboard:" + notifyUserId
                        );
                    } catch (Exception ex) {
                        log.warn("Không gửi được thông báo onboarding cho {}: {}", notifyCode, ex.getMessage());
                    }
                };
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            sendOnboardingNotice.run();
                        }
                    });
                } else {
                    sendOnboardingNotice.run();
                }

                // Gửi email kích hoạt nếu được yêu cầu
                boolean emailSent = false;
                String emailStatusMessage = "Chưa gửi email (tùy chọn gửi email bị tắt)";
                if (sendActivationEmail) {
                    if (emailService.isMailDeliverable()) {
                        emailSent = true;
                        emailStatusMessage = "Đang gửi tự động qua Gmail";
                        final String sendToEmail = savedUser.getEmail();
                        final String sendToName = savedUser.getFullName();
                        final String sendToCode = savedUser.getEmployeeCode();
                        final String sendToPass = finalPassword;
                        CompletableFuture.runAsync(() -> {
                            try {
                                emailService.sendAccountActivationEmail(sendToEmail, sendToName, sendToCode, sendToPass);
                            } catch (Exception ex) {
                                log.error("Lỗi gửi email kích hoạt cho {}: {}", sendToEmail, ex.getMessage());
                            }
                        });
                    } else {
                        emailStatusMessage = "SMTP chưa cấu hình kết nối Gmail doanh nghiệp";
                    }
                }

                successList.add(ImportedEmployeeSummary.builder()
                        .employeeCode(finalCode)
                        .fullName(savedUser.getFullName())
                        .email(savedUser.getEmail())
                        .phone(savedUser.getPhone())
                        .departmentName(finalDeptName)
                        .teamName(finalTeamName)
                        .positionName(finalPosition)
                        .role(finalRole)
                        .managerCode(managerCodeRecorded)
                        .managerName(managerDisplayName)
                        .joinedDate(joinedDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                        .defaultPassword(finalPassword)
                        .emailSent(emailSent)
                        .emailStatusMessage(emailStatusMessage)
                        .build());
            }
        }

        // Lưu Audit Log
        try {
            AuditLog logEntry = AuditLog.builder()
                    .action("IMPORT_EMPLOYEES_EXCEL")
                    .entityName("USER")
                    .userId(CurrentUser.userId())
                    .reason("Import danh sách nhân viên từ file Excel: " + filename)
                    .newValue("Thành công: " + successList.size() + "/" + totalDataRows + ", Lỗi: " + errorList.size())
                    .build();
            logEntry.setCreatedAt(LocalDateTime.now());
            auditLogRepository.save(logEntry);
        } catch (Exception ex) {
            log.warn("Không lưu được audit log import: {}", ex.getMessage());
        }

        return EmployeeImportResultDto.builder()
                .totalRows(totalDataRows)
                .successCount(successList.size())
                .errorCount(errorList.size())
                .successList(successList)
                .errorList(errorList)
                .build();
    }

    /**
     * Nhận diện thứ tự cột từ dòng header. Trả về mảng 11 phần tử theo thứ tự:
     * [mã NV, họ tên, SĐT, email, phòng ban, nhóm, chức danh, quản lý, ngày vào, vai trò, mật khẩu].
     * Giá trị -1 = không có cột tương ứng.
     * Tách riêng (package-private) để có test hồi quy cho lỗi nhận nhầm cột.
     */
    static int[] detectColumnIndexes(Row headerRow) {
        int colCode = -1, colName = -1, colPhone = -1, colEmail = -1, colDept = -1, colTeam = -1,
                colPos = -1, colMgr = -1, colDate = -1, colRole = -1, colPass = -1, colEmpType = -1;
        if (headerRow != null) {
            for (int c = Math.max(headerRow.getFirstCellNum(), 0); c < headerRow.getLastCellNum(); c++) {
                String h = getCellString(headerRow.getCell(c)).toLowerCase().trim();
                // Kiểm tra cột quản lý TRƯỚC cột mã NV: header "Quản lý trực tiếp (Mã NV hoặc Email)"
                // cũng chứa "mã nv", nếu ngược lại sẽ bị nhận nhầm thành cột Mã nhân viên.
                if (isManagerHeader(h)) colMgr = c;
                else if (isEmployeeCodeHeader(h)) colCode = c;
                else if (h.contains("họ và tên") || h.contains("họ tên") || h.equals("name") || h.equals("fullname")) colName = c;
                else if (h.contains("điện thoại") || h.contains("phone") || h.contains("sđt") || h.contains("sdt")) colPhone = c;
                else if (h.contains("email") || h.contains("thư điện tử")) colEmail = c;
                else if (h.contains("phòng ban") && h.contains("nhóm")) {
                    // File cũ có 1 cột gộp "Phòng ban / Nhóm"
                    if (colDept < 0) colDept = c;
                    if (colTeam < 0) colTeam = c;
                }
                else if (h.contains("phòng ban") || h.contains("department") || h.contains("khối") || h.contains("bộ phận")) colDept = c;
                else if (h.contains("nhóm") || h.contains("team") || h.contains("squad") || h.contains("tổ")) colTeam = c;
                else if (h.contains("chức danh") || h.contains("vị trí") || h.contains("position") || h.contains("title") || h.contains("chức vụ")) colPos = c;
                else if (h.contains("ngày vào") || h.contains("ngày gia nhập") || h.contains("join") || h.contains("hire") || h.contains("bắt đầu")) colDate = c;
                else if (h.contains("vai trò") || h.contains("role") || h.contains("quyền")) colRole = c;
                else if (h.contains("mật khẩu") || h.contains("password") || h.contains("pass")) colPass = c;
                else if (h.contains("loại nhân viên") || h.contains("loại lao động")
                        || h.contains("employment type") || h.contains("employment_type")) colEmpType = c;
            }
        }
        return new int[]{colCode, colName, colPhone, colEmail, colDept, colTeam, colPos, colMgr, colDate, colRole, colPass, colEmpType};
    }

    private static boolean isManagerHeader(String h) {
        return h.contains("quản lý") || h.contains("quan ly") || h.contains("manager")
                || h.contains("leader") || h.contains("trưởng nhóm") || h.contains("trưởng phòng")
                || h.equals("ql") || h.startsWith("ql ") || h.contains("(ql");
    }

    private static boolean isEmployeeCodeHeader(String h) {
        return h.contains("mã nv") || h.contains("mã nhân viên") || h.contains("mã số nhân viên")
                || h.equals("code") || h.equals("employee_code") || h.equals("employee code")
                || h.equals("emp code") || h.equals("manv") || h.equals("mnv");
    }

    private boolean isRowEmpty(Row row) {
        if (row == null) return true;
        for (int c = row.getFirstCellNum(); c < row.getLastCellNum(); c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() != CellType.BLANK && !getCellString(cell).isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static String getCellString(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue().toLocalDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
                } else {
                    double val = cell.getNumericCellValue();
                    if (val == Math.floor(val)) {
                        yield String.valueOf((long) val);
                    }
                    yield String.valueOf(val);
                }
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield cell.getStringCellValue().trim();
                } catch (Exception e) {
                    try {
                        double v = cell.getNumericCellValue();
                        yield (v == Math.floor(v)) ? String.valueOf((long) v) : String.valueOf(v);
                    } catch (Exception ex) {
                        yield "";
                    }
                }
            }
            default -> "";
        };
    }

    private static Workbook openWorkbook(MultipartFile file) {
        try {
            return WorkbookFactory.create(file.getInputStream());
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Không đọc được file Excel — file có thể bị hỏng hoặc không đúng định dạng (.xlsx/.xls). Chi tiết: "
                            + ex.getMessage(), ex);
        }
    }

    /**
     * Đọc ngày vào làm. Để trống thì mặc định hôm nay; có chữ nhưng không đọc được thì ném lỗi kèm
     * giá trị gốc để HR sửa, thay vì âm thầm thay bằng ngày hôm nay.
     */
    private LocalDate parseJoinedDate(Cell cell) {
        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            try {
                return cell.getLocalDateTimeCellValue().toLocalDate();
            } catch (Exception ignored) {}
        }
        String text = getCellString(cell);
        if (text.isBlank()) return LocalDate.now();

        List<DateTimeFormatter> formatters = List.of(
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("d/M/yyyy"),
                DateTimeFormatter.ofPattern("yyyy-MM-dd"),
                DateTimeFormatter.ofPattern("dd-MM-yyyy")
        );
        for (DateTimeFormatter dtf : formatters) {
            try {
                return LocalDate.parse(text, dtf);
            } catch (Exception ignored) {}
        }
        throw new IllegalArgumentException("Ngày vào làm không hợp lệ: \"" + text
                + "\" (định dạng hợp lệ: dd/MM/yyyy hoặc yyyy-MM-dd)");
    }

    /**
     * Chuẩn hóa cột "Vai trò" trong file Excel thành role hệ thống.
     * <p>Nhận diện mã role và tên tiếng Việt tương ứng: {@code EMPLOYEE} / {@code MANAGER} /
     * {@code HR} / {@code HR_MANAGER} / {@code ADMIN}.
     * <p>Role là chức vụ chính thức HR khai báo — quyết định cả quyền/menu lẫn phép chức vụ
     * (xem {@link com.act.pulse.common.security.Roles}), nên chỉ suy ra khi chuỗi nói rõ
     * chức vụ: "Trưởng phòng / Phó phòng / Giám đốc" → {@code MANAGER}, còn "Trưởng nhóm"
     * không phải quản lý. Cột trống → {@code EMPLOYEE}: HR muốn ai hưởng phép chức vụ thì
     * phải ghi rõ MANAGER/HR_MANAGER, không để hệ thống tự đoán.
     */
    static String normalizeRole(String input) {
        if (input == null || input.isBlank()) return Roles.EMPLOYEE;
        String upper = input.toUpperCase().trim();
        // Nhận diện chính xác mã role trước — tránh "HR_MANAGER" bị bắt bởi "MANAGER",
        // "HR_ADMIN" bị bắt bởi "ADMIN".
        switch (upper) {
            case "ADMIN":
            case "QUẢN TRỊ VIÊN":
            case "QUAN TRI VIEN":
                return Roles.ADMIN;
            case "HR_ADMIN": // file mẫu/Excel cũ trước khi tách HR
                return Roles.HR_LEGACY;
            case "HR_MANAGER":
            case "TRƯỞNG PHÒNG NHÂN SỰ":
            case "PHÓ PHÒNG NHÂN SỰ":
            case "TRUONG PHONG NHAN SU":
            case "PHO PHONG NHAN SU":
                return Roles.HR_MANAGER;
            case "HR":
            case "NHÂN SỰ":
            case "NHAN SU":
            case "QUẢN TRỊ NHÂN SỰ":
            case "QUAN TRI NHAN SU":
                return Roles.HR;
            case "MANAGER":
            case "QUẢN LÝ":
            case "QUAN LY":
            case "CẤP QUẢN LÝ":
            case "CAP QUAN LY":
                return Roles.MANAGER;
            case "EMPLOYEE":
            case "NHÂN VIÊN":
            case "NHAN VIEN":
                return Roles.EMPLOYEE;
            default:
                break;
        }
        // Chuỗi tự do — nhận diện theo từ khoá.
        // THỨ TỰ QUAN TRỌNG: kiểm tra "NHÂN SỰ" TRƯỚC "QUẢN TRỊ", vì "Quản trị nhân sự"
        // chứa cả hai — trước đây bị map thành ADMIN (toàn quyền hệ thống) thay vì
        // nhân sự, làm lộ quyền vượt cấp.
        boolean headOfUnit = upper.contains("TRƯỞNG PHÒNG") || upper.contains("TRUONG PHONG")
                || upper.contains("PHÓ PHÒNG") || upper.contains("PHO PHONG")
                || upper.contains("TRƯỞNG BỘ PHẬN") || upper.contains("TRUONG BO PHAN")
                || upper.contains("GIÁM ĐỐC") || upper.contains("GIAM DOC");
        if (upper.contains("HR") || upper.contains("NHÂN SỰ") || upper.contains("NHAN SU")) {
            return headOfUnit ? Roles.HR_MANAGER : Roles.HR;
        }
        if (upper.contains("QUẢN TRỊ") || upper.contains("QUAN TRI")) return Roles.ADMIN;
        if (upper.contains("QUẢN LÝ") || upper.contains("QUAN LY")) return Roles.MANAGER;
        // "Trưởng nhóm" là vị trí trong cây quản lý (quyền duyệt suy ra từ manager_id /
        // teams.leader_id), không phải quản lý con người → không hưởng phép chức vụ.
        if (headOfUnit) return Roles.MANAGER;
        return Roles.EMPLOYEE;
    }

    private String generateUniqueCode(Set<String> batchCodes, Map<String, User> existingUsers) {
        for (int i = 0; i < 1000; i++) {
            String candidate = "ASC" + (1000 + RANDOM.nextInt(9000));
            if (!batchCodes.contains(candidate) && !existingUsers.containsKey(candidate)) {
                return candidate;
            }
        }
        return "ASC" + System.currentTimeMillis() % 100000;
    }

    private String generateSecureRandomPassword() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghjkmnpqrstuvwxyz";
        String digits = "23456789";
        String special = "@#$!%*";
        StringBuilder sb = new StringBuilder();
        sb.append(upper.charAt(RANDOM.nextInt(upper.length())));
        sb.append(lower.charAt(RANDOM.nextInt(lower.length())));
        sb.append(digits.charAt(RANDOM.nextInt(digits.length())));
        sb.append(special.charAt(RANDOM.nextInt(special.length())));
        String allChars = upper + lower + digits + special;
        for (int i = 0; i < 4; i++) {
            sb.append(allChars.charAt(RANDOM.nextInt(allChars.length())));
        }
        return "Act@" + sb.toString();
    }
}
