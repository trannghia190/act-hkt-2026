package com.act.pulse.modules.auth.controller;

import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.common.security.Roles;
import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.Holiday;
import com.act.pulse.modules.attendance.entity.Notification;
import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.entity.Rule;
import com.act.pulse.modules.attendance.entity.Shift;
import com.act.pulse.modules.attendance.entity.Team;
import com.act.pulse.modules.attendance.repository.AttendanceLogRepository;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.HolidayRepository;
import com.act.pulse.modules.attendance.repository.NotificationRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.attendance.repository.RuleRepository;
import com.act.pulse.modules.attendance.repository.ShiftRepository;
import com.act.pulse.modules.attendance.service.LeaveAccrualService;
import com.act.pulse.modules.attendance.service.LeaveHolidayReconciliationService;
import com.act.pulse.modules.attendance.service.ShiftResolver;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.auth.service.ManagerScopeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.text.Collator;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@Tag(name = "1. Organization Structure & Administration API", description = "Quản lý cơ cấu nhóm lồng nhau, cây tổ chức, nhân viên, phân quyền RBAC và Audit Trail")
public class OrgStructureController {

    @Autowired
    private ShiftRepository shiftRepository;

    @Autowired
    private ShiftResolver shiftResolver;

    @Autowired
    private AttendanceLogRepository attendanceLogRepository;

    @Autowired
    private HolidayRepository holidayRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ManagerScopeService managerScopeService;

    @Autowired
    private LeaveAccrualService leaveAccrualService;

    @Autowired
    private LeaveHolidayReconciliationService leaveHolidayReconciliationService;

    @Autowired
    private RequestRepository requestRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private RuleRepository ruleRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private com.act.pulse.modules.notification.service.NotificationDispatcher notificationDispatcher;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private com.act.pulse.common.service.EmailService emailService;

    @Autowired
    private com.act.pulse.modules.auth.service.AuthService authService;

    @Autowired
    private com.act.pulse.modules.auth.service.UserPurgeService userPurgeService;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TeamNode {
        private String id;
        private String name;
        private String leaderName;
        private int memberCount;
        private boolean isSpecialApproval;
        private List<String> members;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TeamGroupNode {
        private String id;
        private String code;
        private String name;
        private String managerName;
        private int memberCount;
        private List<TeamNode> teams;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EmployeeDto {
        private String id;
        private String employeeCode;
        private String fullName;
        private String email;
        private String phone;
        private String team;
        private String teamId;
        private String positionName;
        private String role;
        private String status; // ACTIVE, LOCKED, PENDING_ACTIVATION, INACTIVE
        private String managerId;
        private String managerCode;
        private String managerName;
        private String approvalChain; // e.g. "Nguyễn Thanh Tùng (05ACT) → Quản Trị Viên (Admin)"
        private String hireDate;
        private String joinDate;
        /** Thời điểm hồ sơ được thêm vào hệ thống (ISO-8601) — cột "Thời gian thêm". */
        private String createdAt;
        private String employmentType; // OFFICIAL | PROBATION
        private String officialDate;
        private Integer seniorityYears;
        private Integer seniorityMonths;
        private String seniorityDays;
        private String totalAnnualDays;
        private boolean mustChangePassword;
        private boolean faceEnrolled;
        private String defaultPassword;
        private boolean emailSent;
        private String emailStatusMessage;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateEmployeeRequest {
        private String employeeCode;
        private String fullName;
        private String email;
        private String phone;
        private String team;
        private String department;
        private String positionName;
        private String role;
        private String password;
        private boolean generateRandomPassword;
        /** Ngày onboard — căn cứ tính thâm niên & cộng phép năm/thâm niên. Null = hôm nay. */
        private LocalDate joinedDate;
        /** OFFICIAL (mặc định) hoặc PROBATION. */
        private String employmentType;
        /** Ngày chính thức (tuỳ chọn) khi tạo nhân viên chính thức. */
        private LocalDate officialDate;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConvertOfficialRequest {
        /** Ngày chính thức; null = hôm nay. */
        private LocalDate officialDate;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChangeTeamRequest {
        private String teamId;
        private String teamName;
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TeamOptionDto {
        private String id;
        private String name;
        private String parentName;
        private String leaderName;
        private int memberCount;
    }

    @GetMapping(value = { "/admin/teams", "/admin/departments", "/teams" })
    @Operation(summary = "Danh sách nhóm làm việc — nguồn duy nhất cho các dropdown chọn nhóm (S40)")
    public ApiResponse<List<TeamOptionDto>> listTeams() {
        Map<UUID, String> teamNames = new HashMap<>();
        for (Team t : teamRepository.findAll()) teamNames.put(t.getId(), t.getName());
        Map<UUID, String> userNames = new HashMap<>();
        for (User u : userRepository.findAll()) userNames.put(u.getId(), u.getFullName());
        Map<UUID, Integer> memberCount = new HashMap<>();
        for (User u : userRepository.findAll()) {
            if (u.getTeamId() != null) memberCount.merge(u.getTeamId(), 1, Integer::sum);
        }
        List<TeamOptionDto> out = new ArrayList<>();
        for (Team t : teamRepository.findAll()) {
            out.add(TeamOptionDto.builder()
                    .id(t.getId().toString())
                    .name(t.getName())
                    .parentName(t.getParentId() == null ? null : teamNames.get(t.getParentId()))
                    .leaderName(t.getLeaderId() == null ? null : userNames.get(t.getLeaderId()))
                    .memberCount(memberCount.getOrDefault(t.getId(), 0))
                    .build());
        }
        out.sort(Comparator.comparing(TeamOptionDto::getName,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return ApiResponse.ok(out, "Danh sách nhóm làm việc");
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrgTreeNodeDto {
        private String id;
        private String code;
        private String name;
        private String parentId;
        private String parentName;
        private String leaderId;
        private String leaderCode;
        private String leaderName;
        private String managerName;
        private boolean hasLeader;
        private int memberCount;
        private int totalMemberCount;
        private int pendingRequestsCount;
        private int totalPendingRequestsCount;
        private boolean isSpecialApproval;
        private List<EmployeeDto> members;
        private List<OrgTreeNodeDto> children;
        private List<OrgTreeNodeDto> teams;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AuditLogDto {
        private String id;
        private String timestamp;
        private String actorCode;
        private String actorName;
        private String action; // CREATE, UPDATE, DELETE, APPROVE, LOCK, UPDATE_RULE, UPDATE_TIMESHEET
        private String entity; // TIMESHEET, USER, RULE, OKR, TEAM, REQUEST
        private String entityId;
        private String oldValue;
        private String newValue;
        private String reason;
        private String details;
        private String ipAddress;
        private String affectedUser;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TimesheetOverrideRequest {
        private String employeeCode;
        private String employeeName;
        private String workDate;
        private String fieldName;
        private String oldValue;
        private String newValue;
        private String reason;
    }

    private EmployeeDto toEmployeeDto(User u) {
        String teamName = "Chưa có nhóm";
        if (u.getTeamId() != null) {
            teamName = teamRepository.findById(u.getTeamId()).map(Team::getName).orElse("Chưa có nhóm");
        }
        String posName = u.getPositionName() != null ? u.getPositionName()
                : (u.getRole() != null ? u.getRole() : "Chuyên viên");
        String managerName = "Chưa có";
        String managerCode = "";
        String managerIdStr = "";
        String approvalChain = "⚠ Chưa có quản lý trực tiếp";

        if (u.getManagerId() != null) {
            Optional<User> mgrOpt = userRepository.findById(u.getManagerId());
            if (mgrOpt.isPresent()) {
                User mgr1 = mgrOpt.get();
                boolean isMgrActive = !"INACTIVE".equalsIgnoreCase(mgr1.getStatus()) && !"LOCKED".equalsIgnoreCase(mgr1.getStatus());
                if (isMgrActive) {
                    managerName = mgr1.getFullName();
                    managerCode = mgr1.getEmployeeCode();
                    managerIdStr = mgr1.getId().toString();
                    if (mgr1.getManagerId() != null) {
                        Optional<User> mgr2Opt = userRepository.findById(mgr1.getManagerId());
                        if (mgr2Opt.isPresent()) {
                            User mgr2 = mgr2Opt.get();
                            approvalChain = mgr1.getFullName() + " (" + mgr1.getEmployeeCode() + ") → " + mgr2.getFullName()
                                    + " (" + mgr2.getEmployeeCode() + ")";
                        } else {
                            approvalChain = mgr1.getFullName() + " (" + mgr1.getEmployeeCode() + ") → Ban Quản Trị";
                        }
                    } else {
                        approvalChain = mgr1.getFullName() + " (" + mgr1.getEmployeeCode() + ") → Ban Quản Trị";
                    }
                } else {
                    managerName = mgr1.getFullName() + " (Đã nghỉ / Tạm khóa)";
                    managerCode = mgr1.getEmployeeCode();
                    managerIdStr = "";
                    approvalChain = "⚠ Quản lý trực tiếp đã ngừng hoạt động (Cần gán lại)";
                }
            }
        } else if ("ADMIN".equalsIgnoreCase(u.getRole())) {
            approvalChain = "Ban Quản Trị Hệ Thống (Cấp cao nhất)";
            managerName = "Ban Quản Trị";
        }

        // Thâm niên & quỹ phép suy ra từ ngày onboard — cùng nguồn tính với lúc tạo nhân viên.
        Map<String, Object> leave = leaveAccrualService.preview(
                u.getHireDate() != null ? u.getHireDate() : u.getJoinedDate(), u.getRole(), u.isProbation());

        return EmployeeDto.builder()
                .id(u.getId().toString())
                .employeeCode(u.getEmployeeCode())
                .fullName(u.getFullName())
                .email(u.getEmail())
                .phone("090" + Math.abs(u.getEmployeeCode().hashCode() % 10000000))
                .team(teamName)
                .teamId(u.getTeamId() != null ? u.getTeamId().toString() : null)
                .positionName(posName)
                .role(u.getRole())
                .status(u.getStatus() != null ? u.getStatus() : "ACTIVE")
                .managerId(managerIdStr)
                .managerCode(managerCode)
                .managerName(managerName)
                .approvalChain(approvalChain)
                .hireDate(u.getHireDate() != null ? u.getHireDate().toString()
                        : (u.getJoinedDate() != null ? u.getJoinedDate().toString() : "2023-01-01"))
                .joinDate(u.getJoinedDate() != null ? u.getJoinedDate().toString() : "2023-01-01")
                .createdAt(u.getCreatedAt() != null ? u.getCreatedAt().toString() : null)
                .employmentType(u.getEmploymentType() != null ? u.getEmploymentType() : "OFFICIAL")
                .officialDate(u.getOfficialDate() != null ? u.getOfficialDate().toString() : null)
                .seniorityYears((Integer) leave.get("seniorityYears"))
                .seniorityMonths((Integer) leave.get("seniorityMonths"))
                .seniorityDays(fmtDays(leave.get("seniorityDays")))
                .totalAnnualDays(fmtDays(leave.get("totalAnnualDays")))
                .mustChangePassword(Boolean.TRUE.equals(u.getMustChangePassword()))
                .faceEnrolled(Boolean.TRUE.equals(u.getFaceEnrolled()))
                .build();
    }

    /** Hiển thị số ngày gọn: 12.00 → "12", 1.50 → "1.5". */
    private String fmtDays(Object value) {
        if (value == null) return "0";
        try {
            return new java.math.BigDecimal(String.valueOf(value))
                    .stripTrailingZeros().toPlainString();
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private void saveAudit(String action, String entity, String details) {
        AuditLog log = AuditLog.builder()
                .action(action)
                .entityName(entity)
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode())
                .userName(resolveActorName())
                .reason(details)
                .ipAddress("127.0.0.1")
                .build();
        log.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(log);
    }

    @GetMapping(value = { "/org/tree", "/admin/teams/tree", "/admin/departments/tree", "/admin/org-tree" })
    @Operation(summary = "Lấy cây sơ đồ tổ chức công ty — nhóm lồng nhau KHÔNG giới hạn số tầng (S41 / CORE-ORG-01)")
    public ApiResponse<List<OrgTreeNodeDto>> getFullOrgTree() {
        // 1. Lấy tất cả teams từ DB
        List<Team> allTeams = teamRepository.findAll();
        // 2. Lấy tất cả users từ DB
        List<User> allUsers = userRepository.findAll();
        Map<UUID, User> userMap = new HashMap<>();
        for (User u : allUsers)
            userMap.put(u.getId(), u);

        // 3. Lấy tất cả pending requests
        List<RequestEntity> pendingRequests = requestRepository.findAll().stream()
                .filter(r -> "PENDING_APPROVAL".equalsIgnoreCase(r.getStatus()))
                .toList();
        Map<UUID, Integer> userPendingMap = new HashMap<>();
        for (RequestEntity r : pendingRequests) {
            if (r.getUserId() != null) {
                userPendingMap.put(r.getUserId(), userPendingMap.getOrDefault(r.getUserId(), 0) + 1);
            }
        }

        // 4. Group users theo teamId
        Map<UUID, List<User>> teamUsersMap = new HashMap<>();
        for (User u : allUsers) {
            if (u.getTeamId() != null) {
                teamUsersMap.computeIfAbsent(u.getTeamId(), k -> new ArrayList<>()).add(u);
            }
        }

        // 5. Tạo OrgTreeNodeDto cho từng team
        Map<UUID, OrgTreeNodeDto> nodeMap = new HashMap<>();
        for (Team t : allTeams) {
            // Chỉ lấy các thành viên đang hoạt động (không lấy INACTIVE)
            List<User> members = teamUsersMap.getOrDefault(t.getId(), Collections.emptyList()).stream()
                    .filter(u -> !"INACTIVE".equalsIgnoreCase(u.getStatus()))
                    .toList();
            int pCount = 0;
            List<EmployeeDto> memberDtos = new ArrayList<>();
            for (User u : members) {
                pCount += userPendingMap.getOrDefault(u.getId(), 0);
                boolean hasMgr = false;
                String mgrName = "Chưa có";
                String mgrCode = "";
                if (u.getManagerId() != null && userMap.containsKey(u.getManagerId())) {
                    User mgr = userMap.get(u.getManagerId());
                    if (!"INACTIVE".equalsIgnoreCase(mgr.getStatus()) && !"LOCKED".equalsIgnoreCase(mgr.getStatus())) {
                        hasMgr = true;
                        mgrName = mgr.getFullName();
                        mgrCode = mgr.getEmployeeCode();
                    } else {
                        mgrName = "Quản lý đã nghỉ / Tạm khóa";
                        mgrCode = mgr.getEmployeeCode();
                    }
                }
                String approvalChain = hasMgr
                        ? mgrName + " (" + mgrCode + ")"
                        : (u.getManagerId() != null ? "⚠ Quản lý trực tiếp đã ngừng hoạt động (Cần gán lại)" : "⚠ Chưa có quản lý trực tiếp");

                memberDtos.add(EmployeeDto.builder()
                        .id(u.getId().toString())
                        .employeeCode(u.getEmployeeCode())
                        .fullName(u.getFullName())
                        .email(u.getEmail())
                        .phone(u.getPhone() != null && !u.getPhone().isBlank() ? u.getPhone() : "—")
                        .role(u.getRole())
                        .positionName(u.getPositionName())
                        .status(u.getStatus())
                        .team(t.getName())
                        .teamId(t.getId().toString())
                        .managerId(hasMgr ? u.getManagerId().toString() : null)
                        .managerName(mgrName)
                        .managerCode(mgrCode)
                        .approvalChain(approvalChain)
                        .mustChangePassword(Boolean.TRUE.equals(u.getMustChangePassword()))
                        .faceEnrolled(Boolean.TRUE.equals(u.getFaceEnrolled()))
                        .build());
            }

            String leaderName = null;
            String leaderCode = null;
            boolean hasValidLeader = false;
            if (t.getLeaderId() != null && userMap.containsKey(t.getLeaderId())) {
                User leader = userMap.get(t.getLeaderId());
                if (!"INACTIVE".equalsIgnoreCase(leader.getStatus()) && !"LOCKED".equalsIgnoreCase(leader.getStatus())) {
                    leaderName = leader.getFullName();
                    leaderCode = leader.getEmployeeCode();
                    hasValidLeader = true;
                }
            }

            String derivedCode = t.getName().replaceAll("[^a-zA-Z0-9]", "").toUpperCase();
            if (derivedCode.length() > 10)
                derivedCode = derivedCode.substring(0, 10);
            if (derivedCode.isBlank())
                derivedCode = "TEAM";

            OrgTreeNodeDto dto = OrgTreeNodeDto.builder()
                    .id(t.getId().toString())
                    .name(t.getName())
                    .code(derivedCode)
                    .parentId(t.getParentId() != null ? t.getParentId().toString() : null)
                    .leaderId(hasValidLeader && t.getLeaderId() != null ? t.getLeaderId().toString() : null)
                    .leaderName(leaderName)
                    .leaderCode(leaderCode)
                    .managerName(hasValidLeader ? leaderName : "Chưa có trưởng nhóm hợp lệ")
                    .hasLeader(hasValidLeader)
                    .memberCount(members.size())
                    .totalMemberCount(members.size())
                    .pendingRequestsCount(pCount)
                    .totalPendingRequestsCount(pCount)
                    .isSpecialApproval(Boolean.TRUE.equals(t.getIsSpecialApproval()))
                    .members(memberDtos)
                    .children(new ArrayList<>())
                    .teams(new ArrayList<>())
                    .build();
            nodeMap.put(t.getId(), dto);
        }

        // 6. Ghép cây đa tầng đệ quy
        List<OrgTreeNodeDto> rootNodes = new ArrayList<>();
        for (Team t : allTeams) {
            OrgTreeNodeDto node = nodeMap.get(t.getId());
            if (t.getParentId() != null && nodeMap.containsKey(t.getParentId())) {
                OrgTreeNodeDto parentNode = nodeMap.get(t.getParentId());
                node.setParentName(parentNode.getName());
                parentNode.getChildren().add(node);
                parentNode.getTeams().add(node);
            } else {
                rootNodes.add(node);
            }
        }

        // 7. Tính tổng đệ quy
        for (OrgTreeNodeDto root : rootNodes) {
            computeSubtreeTotals(root);
        }

        return ApiResponse.ok(rootNodes, "Lấy sơ đồ tổ chức thành công");
    }

    private void computeSubtreeTotals(OrgTreeNodeDto node) {
        int totalMembers = node.getMemberCount();
        int totalPending = node.getPendingRequestsCount();
        for (OrgTreeNodeDto child : node.getChildren()) {
            computeSubtreeTotals(child);
            totalMembers += child.getTotalMemberCount();
            totalPending += child.getTotalPendingRequestsCount();
        }
        node.setTotalMemberCount(totalMembers);
        node.setTotalPendingRequestsCount(totalPending);
    }

    @GetMapping("/admin/users")
    @Operation(summary = "Danh sách nhân viên toàn công ty & bộ lọc (S40)")
    public ApiResponse<Map<String, Object>> getEmployees(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String team,
            @RequestParam(required = false) String position,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String role,
            @RequestParam(required = false, defaultValue = "false") Boolean activeOnly,
            @RequestParam(required = false, defaultValue = "createdAt") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String sortDir) {
        // 1. Load all teams into map
        Map<UUID, String> teamMap = new HashMap<>();
        teamRepository.findAll().forEach(t -> teamMap.put(t.getId(), t.getName()));

        // 2. Load all users from DB
        List<User> dbUsers = userRepository.findAll();
        Map<UUID, User> userMap = new HashMap<>();
        dbUsers.forEach(u -> userMap.put(u.getId(), u));

        List<EmployeeDto> resultList = new ArrayList<>();

        for (User u : dbUsers) {
            String teamName = u.getTeamId() != null ? teamMap.getOrDefault(u.getTeamId(), "Chưa có nhóm")
                    : "Chưa có nhóm";
            String posName = u.getPositionName() != null ? u.getPositionName()
                    : (u.getRole() != null ? u.getRole() : "Chuyên viên");

            // Build approval chain (chuỗi cấp trên: ai duyệt cho ai)
            String approvalChain;
            String managerName = "Chưa có";
            String managerCode = "";
            String managerIdStr = "";

            if (u.getManagerId() != null && userMap.containsKey(u.getManagerId())) {
                User mgr1 = userMap.get(u.getManagerId());
                managerName = mgr1.getFullName();
                managerCode = mgr1.getEmployeeCode();
                managerIdStr = mgr1.getId().toString();

                if (mgr1.getManagerId() != null && userMap.containsKey(mgr1.getManagerId())) {
                    User mgr2 = userMap.get(mgr1.getManagerId());
                    approvalChain = mgr1.getFullName() + " (" + mgr1.getEmployeeCode() + ") → " + mgr2.getFullName()
                            + " (" + mgr2.getEmployeeCode() + ")";
                } else {
                    approvalChain = mgr1.getFullName() + " (" + mgr1.getEmployeeCode() + ") → Ban Quản Trị";
                }
            } else if ("ADMIN".equalsIgnoreCase(u.getRole())) {
                approvalChain = "Ban Quản Trị Hệ Thống (Cấp cao nhất)";
                managerName = "Ban Quản Trị";
            } else {
                approvalChain = "⚠ Chưa có quản lý trực tiếp";
            }

            Map<String, Object> leave = leaveAccrualService.preview(
                    u.getHireDate() != null ? u.getHireDate() : u.getJoinedDate(), u.getRole(), u.isProbation());
            EmployeeDto dto = EmployeeDto.builder()
                    .id(u.getId().toString())
                    .employeeCode(u.getEmployeeCode())
                    .fullName(u.getFullName())
                    .email(u.getEmail())
                    .phone("090" + Math.abs(u.getEmployeeCode().hashCode() % 10000000))
                    .team(teamName)
                    .teamId(u.getTeamId() != null ? u.getTeamId().toString() : null)
                    .positionName(posName)
                    .role(u.getRole())
                    .status(u.getStatus() != null ? u.getStatus() : "ACTIVE")
                    .managerId(managerIdStr)
                    .managerCode(managerCode)
                    .managerName(managerName)
                    .approvalChain(approvalChain)
                    .hireDate(u.getHireDate() != null ? u.getHireDate().toString()
                            : (u.getJoinedDate() != null ? u.getJoinedDate().toString() : "2023-01-01"))
                    .joinDate(u.getJoinedDate() != null ? u.getJoinedDate().toString() : "2023-01-01")
                    .createdAt(u.getCreatedAt() != null ? u.getCreatedAt().toString() : null)
                    .employmentType(u.getEmploymentType() != null ? u.getEmploymentType() : "OFFICIAL")
                    .officialDate(u.getOfficialDate() != null ? u.getOfficialDate().toString() : null)
                    .seniorityYears((Integer) leave.get("seniorityYears"))
                    .seniorityMonths((Integer) leave.get("seniorityMonths"))
                    .seniorityDays(fmtDays(leave.get("seniorityDays")))
                    .totalAnnualDays(fmtDays(leave.get("totalAnnualDays")))
                    .mustChangePassword(Boolean.TRUE.equals(u.getMustChangePassword()))
                    .faceEnrolled(Boolean.TRUE.equals(u.getFaceEnrolled()))
                    .build();

            // Filter logic
            boolean matchKeyword = keyword == null || keyword.isBlank() ||
                    dto.getFullName().toLowerCase().contains(keyword.toLowerCase().trim()) ||
                    dto.getEmployeeCode().toLowerCase().contains(keyword.toLowerCase().trim()) ||
                    dto.getEmail().toLowerCase().contains(keyword.toLowerCase().trim());

            boolean matchTeam = true;
            if (team != null && !team.isBlank() && !"ALL".equalsIgnoreCase(team)) {
                if ("NO_TEAM".equalsIgnoreCase(team) || "Chưa có nhóm".equalsIgnoreCase(team)) {
                    matchTeam = dto.getTeamId() == null || "Chưa có nhóm".equals(dto.getTeam());
                } else {
                    matchTeam = dto.getTeam().toLowerCase().contains(team.toLowerCase().trim()) ||
                            (dto.getTeamId() != null && dto.getTeamId().equalsIgnoreCase(team.trim()));
                }
            }

            boolean matchPosition = true;
            if (position != null && !position.isBlank() && !"ALL".equalsIgnoreCase(position)) {
                matchPosition = (dto.getPositionName() != null
                        && dto.getPositionName().toLowerCase().contains(position.toLowerCase().trim())) ||
                        (dto.getRole() != null && dto.getRole().equalsIgnoreCase(position.trim()));
            }

            boolean matchStatus = true;
            if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
                matchStatus = dto.getStatus().equalsIgnoreCase(status.trim());
            }
            if (Boolean.TRUE.equals(activeOnly)) {
                matchStatus = matchStatus && "ACTIVE".equalsIgnoreCase(dto.getStatus());
            }

            boolean matchRole = true;
            if (role != null && !role.isBlank() && !"ALL".equalsIgnoreCase(role)) {
                matchRole = dto.getRole().equalsIgnoreCase(role.trim());
            }

            if (matchKeyword && matchTeam && matchPosition && matchStatus && matchRole) {
                resultList.add(dto);
            }
        }

        // Sắp xếp sau khi lọc và TRƯỚC khi phân trang — đảm bảo mọi trang cùng một thứ tự.
        sortEmployees(resultList, sortBy, sortDir);

        int total = resultList.size();
        int from = Math.min(page * Math.max(size, 1), total);
        int to = Math.min(from + Math.max(size, 1), total);

        Map<String, Object> res = new HashMap<>();
        res.put("content", resultList.subList(from, to));
        res.put("totalElements", total);
        res.put("totalPages", size <= 0 ? 1 : (int) Math.ceil((double) total / size));
        res.put("currentPage", page);

        return ApiResponse.ok(res, "Lấy danh sách nhân viên thành công");
    }

    /**
     * Sắp xếp danh sách nhân viên theo cột HR chọn:
     * {@code fullName} (collation tiếng Việt), {@code joinDate} (ngày hiển thị ở cột
     * "Ngày gia nhập") hoặc {@code createdAt} (thời điểm thêm hồ sơ). Ngày/giờ đều là chuỗi
     * ISO-8601 nên so sánh chuỗi cho đúng thứ tự thời gian. Giá trị null luôn xuống cuối
     * bất kể chiều sắp xếp; mã nhân viên là khoá phụ để kết quả ổn định.
     */
    static void sortEmployees(List<EmployeeDto> list, String sortBy, String sortDir) {
        String key = sortBy == null ? "" : sortBy.trim();
        boolean desc = "desc".equalsIgnoreCase(sortDir == null ? "" : sortDir.trim());

        java.util.function.Function<EmployeeDto, String> extractor = switch (key) {
            case "fullName" -> EmployeeDto::getFullName;
            case "joinDate" -> dto -> dto.getHireDate() != null ? dto.getHireDate() : dto.getJoinDate();
            case "createdAt" -> EmployeeDto::getCreatedAt;
            default -> EmployeeDto::getCreatedAt;
        };

        // Tên tiếng Việt: collation để "Á" xếp gần "A" thay vì sau "Z" theo code point.
        Collator collator = "fullName".equals(key)
                ? Collator.getInstance(Locale.forLanguageTag("vi-VN"))
                : null;

        Comparator<EmployeeDto> byField = (a, b) -> {
            String va = extractor.apply(a);
            String vb = extractor.apply(b);
            if (va == null && vb == null) return 0;
            if (va == null) return 1;   // null xuống cuối
            if (vb == null) return -1;
            int cmp = collator != null ? collator.compare(va, vb) : va.compareTo(vb);
            return desc ? -cmp : cmp;
        };

        list.sort(byField.thenComparing(
                dto -> dto.getEmployeeCode() == null ? "" : dto.getEmployeeCode(),
                String.CASE_INSENSITIVE_ORDER));
    }

    @GetMapping("/admin/users/active")
    @Operation(summary = "Lấy danh sách nhân viên đang hoạt động (ACTIVE) cho dropdown chọn quản lý / trưởng nhóm")
    public ApiResponse<List<Map<String, Object>>> getActiveUsers() {
        Map<UUID, String> teamMap = new HashMap<>();
        teamRepository.findAll().forEach(t -> teamMap.put(t.getId(), t.getName()));

        List<User> activeUsers = userRepository.findAll().stream()
                .filter(u -> "ACTIVE".equalsIgnoreCase(u.getStatus()))
                .sorted(Comparator.comparing(User::getFullName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<Map<String, Object>> result = activeUsers.stream().map(u -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", u.getId().toString());
            m.put("employeeCode", u.getEmployeeCode());
            m.put("fullName", u.getFullName());
            m.put("email", u.getEmail());
            m.put("role", u.getRole());
            m.put("positionName", u.getPositionName() != null ? u.getPositionName() : u.getRole());
            m.put("teamName", u.getTeamId() != null ? teamMap.getOrDefault(u.getTeamId(), "Chưa có nhóm") : "Chưa có nhóm");
            m.put("teamId", u.getTeamId() != null ? u.getTeamId().toString() : null);
            return m;
        }).toList();

        return ApiResponse.ok(result, "Lấy danh sách nhân viên đang hoạt động thành công");
    }

    @GetMapping("/admin/users/onboard-preview")
    @Operation(summary = "Xem trước thâm niên, phép thâm niên & tổng phép năm theo ngày onboard (S40)")
    public ApiResponse<Map<String, Object>> onboardPreview(
            @RequestParam(required = false) String joinedDate,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String employmentType) {
        LocalDate joined;
        try {
            joined = joinedDate == null || joinedDate.isBlank() ? LocalDate.now() : LocalDate.parse(joinedDate);
        } catch (Exception e) {
            throw new RuntimeException("Ngày vào làm không hợp lệ (định dạng yyyy-MM-dd): " + joinedDate);
        }
        if (joined.isBefore(LocalDate.of(1950, 1, 1))) {
            throw new RuntimeException("Ngày vào làm không hợp lệ: " + joined);
        }
        return ApiResponse.ok(leaveAccrualService.preview(joined, role,
                        "PROBATION".equalsIgnoreCase(employmentType)),
                "Xem trước phép theo ngày onboard");
    }

    @PostMapping("/admin/users")
    @Operation(summary = "Tạo mới nhân viên đơn lẻ & Gửi email kích hoạt Gmail (S40)")
    public ApiResponse<EmployeeDto> createEmployee(@RequestBody(required = false) CreateEmployeeRequest req) {
        if (req == null)
            req = new CreateEmployeeRequest();
        String code = req.getEmployeeCode() != null && !req.getEmployeeCode().isBlank() ? req.getEmployeeCode().trim()
                : "ACT" + (1000 + (int) (Math.random() * 9000));
        String fullName = req.getFullName() != null && !req.getFullName().isBlank() ? req.getFullName().trim()
                : "Nhân viên " + code;

        // Tự gán nhóm mặc định theo bộ gán ca nếu chưa chọn nhóm
        UUID defaultTeamId = null;
        String teamName = req.getTeam() != null && !req.getTeam().isBlank() ? req.getTeam() : req.getDepartment();
        if (teamName != null && !teamName.isBlank()) {
            for (Team t : teamRepository.findAll()) {
                if (t.getName().equalsIgnoreCase(teamName.trim())
                        || teamName.toLowerCase().contains(t.getName().toLowerCase())) {
                    defaultTeamId = t.getId();
                    teamName = t.getName();
                    break;
                }
            }
        }
        if (defaultTeamId == null) {
            List<Team> allTeams = teamRepository.findAll();
            if (!allTeams.isEmpty()) {
                defaultTeamId = allTeams.get(0).getId();
                teamName = allTeams.get(0).getName();
            } else {
                teamName = "Sirius";
            }
        }

        // Ca mặc định: ca chuẩn toàn công ty (SHIFT_STANDARD) — nhân sự mới không có ca ngoại lệ.
        UUID defaultShiftId = shiftResolver.standardShiftId();

        // Sếp mặc định: ưu tiên trưởng nhóm của nhóm mặc định (sếp ăn theo nhóm);
        // chỉ fallback 05ACT khi nhóm chưa có trưởng hợp lệ.
        UUID defaultManagerId = null;
        if (defaultTeamId != null) {
            Team defaultTeam = teamRepository.findById(defaultTeamId).orElse(null);
            if (defaultTeam != null && defaultTeam.getLeaderId() != null) {
                User defaultLeader = userRepository.findById(defaultTeam.getLeaderId()).orElse(null);
                if (defaultLeader != null && !"INACTIVE".equalsIgnoreCase(defaultLeader.getStatus())
                        && !"LOCKED".equalsIgnoreCase(defaultLeader.getStatus())) {
                    defaultManagerId = defaultLeader.getId();
                }
            }
        }
        if (defaultManagerId == null) {
            Optional<User> mgrOpt = userRepository.findByEmployeeCodeIgnoreCase("05ACT");
            if (mgrOpt.isPresent()) {
                defaultManagerId = mgrOpt.get().getId();
            }
        }

        // Trùng mã/email → báo lỗi & CHẶN, không ghi đè hồ sơ nhân viên đang có.
        // Ngoại lệ: email của nhân VIÊN ĐÃ NGHỈ (INACTIVE) được tái sử dụng — nhân viên mới có thể
        // dùng lại email cũ; còn MÃ NHÂN VIÊN thì luôn phải duy nhất (kể cả người đã nghỉ).
        if (req.getEmployeeCode() != null && !req.getEmployeeCode().isBlank()) {
            Optional<User> byCode = userRepository.findByEmployeeCodeIgnoreCase(req.getEmployeeCode().trim());
            if (byCode.isPresent()) {
                throw new RuntimeException("Mã nhân viên " + req.getEmployeeCode().trim()
                        + " đã tồn tại (đang dùng bởi " + byCode.get().getFullName() + ") — vui lòng chọn mã khác");
            }
        }
        if (req.getEmail() != null && !req.getEmail().isBlank()) {
            Optional<User> byEmail = userRepository
                    .findFirstByEmailIgnoreCaseAndStatusNot(req.getEmail().trim(), "INACTIVE");
            if (byEmail.isPresent()) {
                throw new RuntimeException("Email " + req.getEmail().trim()
                        + " đã được dùng bởi nhân viên đang hoạt động (" + byEmail.get().getFullName()
                        + " — mã " + byEmail.get().getEmployeeCode() + ") — vui lòng dùng email khác");
            }
        }
        // Ngày onboard là căn cứ xác định thâm niên, phép thâm niên và tổng phép năm.
        // Bắt buộc có ý nghĩa nghiệp vụ; nếu client cũ không gửi thì mặc định hôm nay.
        LocalDate onboard = req.getJoinedDate() != null ? req.getJoinedDate() : LocalDate.now();
        if (onboard.isBefore(LocalDate.of(1950, 1, 1))) {
            throw new RuntimeException("Ngày vào làm không hợp lệ: " + onboard);
        }
        boolean probation = "PROBATION".equalsIgnoreCase(req.getEmploymentType());
        LocalDate officialDate = req.getOfficialDate() != null ? req.getOfficialDate()
                : (probation ? null : onboard);
        if (officialDate != null && officialDate.isBefore(onboard)) {
            throw new RuntimeException("Ngày chính thức không được trước ngày vào làm: " + officialDate);
        }

        User userToSave;
        String rawPassword = req.getPassword() != null && !req.getPassword().isBlank()
                ? req.getPassword().trim()
                : generateSecureRandomPassword();

        String newRole = req.getRole() != null && !req.getRole().isBlank()
                ? Roles.normalize(req.getRole()) : Roles.EMPLOYEE;
        if (Roles.HR_LEGACY.equals(newRole)) newRole = Roles.HR;
        if (!Roles.ASSIGNABLE.contains(newRole)) {
            throw new RuntimeException("Vai trò không hợp lệ: " + newRole);
        }
        userToSave = User.builder()
                .employeeCode(code)
                .fullName(fullName)
                .email(req.getEmail() != null && !req.getEmail().isBlank() ? req.getEmail().trim()
                        : code.toLowerCase() + "@act.vn")
                .phone(req.getPhone() != null && !req.getPhone().isBlank() ? req.getPhone().trim() : null)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .role(newRole)
                .positionName(req.getPositionName() != null && !req.getPositionName().isBlank()
                        ? req.getPositionName().trim()
                        : "Chuyên viên")
                .teamId(defaultTeamId)
                .shiftId(defaultShiftId)
                .managerId(defaultManagerId)
                .status("ACTIVE")
                .mustChangePassword(true)
                .faceEnrolled(false)
                .hireDate(onboard)
                .joinedDate(onboard)
                .employmentType(probation ? "PROBATION" : "OFFICIAL")
                .officialDate(officialDate)
                .build();

        userRepository.save(userToSave);

        // Cộng bù sổ phép theo ngày onboard (phép năm đã tích lũy + mốc thâm niên đã đạt).
        // Lỗi cộng phép không được chặn việc tạo tài khoản — HR vẫn có thể điều chỉnh sau.
        try {
            leaveAccrualService.backfillForOnboarding(userToSave);
        } catch (Exception ex) {
            System.err.println("[createEmployee] Không cộng bù được phép cho "
                    + userToSave.getEmployeeCode() + ": " + ex.getMessage());
        }

        // Gửi email thông báo khởi tạo tài khoản & kích hoạt lần đầu qua Gmail SMTP không đồng bộ (Async)
        // để phản hồi tức thì cho HR, loại bỏ hoàn toàn tình trạng request bị treo 1-2 phút do mạng/SMTP handshake.
        boolean emailSent = false;
        String emailStatusMessage = "";
        try {
            if (userToSave.getEmail() != null && !userToSave.getEmail().isBlank()) {
                if (emailService.isMailDeliverable()) {
                    emailSent = true;
                    emailStatusMessage = "Email thông báo kích hoạt & mật khẩu mặc định đang được gửi tự động qua Gmail tới "
                            + userToSave.getEmail();
                    java.util.concurrent.CompletableFuture.runAsync(() -> {
                        try {
                            emailService.sendAccountActivationEmail(userToSave.getEmail(), userToSave.getFullName(),
                                    userToSave.getEmployeeCode(), rawPassword);
                        } catch (Exception ex) {
                            System.err.println("[createEmployee] Lỗi gửi email async cho " + userToSave.getEmail() + ": " + ex.getMessage());
                        }
                    });
                } else {
                    emailStatusMessage = "Đã phát lệnh gửi thông báo tài khoản tới " + userToSave.getEmail()
                            + " (SMTP đang chờ kết nối tài khoản Google Doanh Nghiệp)";
                }
            } else {
                emailStatusMessage = "Nhân viên chưa có địa chỉ email";
            }
        } catch (Exception e) {
            emailStatusMessage = "Lỗi khi gửi email: " + e.getMessage();
        }

        // Tạo thông báo nội bộ trong hệ thống (Notification bell G3) cho tài khoản vừa tạo.
        try {
            notificationDispatcher.dispatch(
                    "ONBOARDING",
                    userToSave.getId(),
                    "Chào mừng thành viên mới đến với Ascend Tech!",
                    "Tài khoản của bạn đã được khởi tạo thành công. Mã nhân viên: "
                            + userToSave.getEmployeeCode() + ". Vui lòng đổi mật khẩu ở lần đăng nhập đầu tiên.",
                    "ONBOARDING",
                    "HIGH",
                    "/account/profile",
                    "onboarding:" + userToSave.getId());
        } catch (Exception ignored) {
        }

        // Audit log
        AuditLog audit = AuditLog.builder()
                .action("CREATE_USER")
                .entityName("USER")
                .entityId(userToSave.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .newValue("Tạo nhân viên " + userToSave.getFullName()
                        + " (" + userToSave.getEmployeeCode() + ") - Nhóm: " + teamName)
                .reason("Tuyển dụng / cập nhật nhân sự")
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        Map<String, Object> createdLeave = leaveAccrualService.preview(onboard, userToSave.getRole(), probation);
        EmployeeDto dto = EmployeeDto.builder()
                .id(userToSave.getId().toString())
                .employeeCode(userToSave.getEmployeeCode())
                .fullName(userToSave.getFullName())
                .email(userToSave.getEmail())
                .phone(userToSave.getPhone())
                .team(teamName)
                .teamId(defaultTeamId != null ? defaultTeamId.toString() : null)
                .positionName(userToSave.getPositionName())
                .role(userToSave.getRole())
                .status(userToSave.getStatus())
                .managerId(userToSave.getManagerId() != null ? userToSave.getManagerId().toString() : null)
                .managerCode("05ACT")
                .managerName("Nguyễn Thanh Tùng")
                .approvalChain(defaultManagerId != null ? "Nguyễn Thanh Tùng (05ACT) → Quản Trị Viên (Admin)"
                        : "⚠ Chưa có quản lý trực tiếp")
                .mustChangePassword(true)
                .faceEnrolled(false)
                .defaultPassword(rawPassword)
                .emailSent(emailSent)
                .emailStatusMessage(emailStatusMessage)
                .joinDate(onboard.toString())
                .hireDate(onboard.toString())
                .employmentType(userToSave.getEmploymentType())
                .officialDate(officialDate != null ? officialDate.toString() : null)
                .seniorityYears((Integer) createdLeave.get("seniorityYears"))
                .seniorityMonths((Integer) createdLeave.get("seniorityMonths"))
                .seniorityDays(fmtDays(createdLeave.get("seniorityDays")))
                .totalAnnualDays(fmtDays(createdLeave.get("totalAnnualDays")))
                .build();

        return ApiResponse.ok(dto, "Đã tạo nhân viên " + userToSave.getFullName() + " thành công! Mật khẩu mặc định: "
                + rawPassword + ". " + emailStatusMessage);
    }

    /**
     * Đồng bộ sếp trực tiếp của nhân viên theo trưởng nhóm (leader) của nhóm.
     * Bất biến: manager_id = teams.leader_id (trừ khi chính nhân viên là trưởng nhóm).
     * Nhóm chưa có trưởng / trưởng đã nghỉ hoặc bị khóa -> manager_id = null
     * (luồng duyệt tự fallback sang HR theo resolveActiveApprover).
     * Khi sếp thay đổi, các đơn đang chờ được bàn giao sang sếp mới.
     *
     * @return số đơn chờ đã bàn giao
     */
    private int applyTeamLeaderAsManager(User u, UUID teamId) {
        Team team = teamId == null ? null : teamRepository.findById(teamId).orElse(null);
        UUID newMgrId = null;
        if (team != null && team.getLeaderId() != null) {
            if (team.getLeaderId().equals(u.getId())) {
                // Chính là trưởng nhóm của nhóm -> không tự gán mình làm sếp.
                return 0;
            }
            User leader = userRepository.findById(team.getLeaderId()).orElse(null);
            if (leader != null && !"INACTIVE".equalsIgnoreCase(leader.getStatus())
                    && !"LOCKED".equalsIgnoreCase(leader.getStatus())) {
                newMgrId = team.getLeaderId();
            }
        }

        if (Objects.equals(u.getManagerId(), newMgrId)) {
            return 0;
        }
        u.setManagerId(newMgrId);

        int transferred = 0;
        List<RequestEntity> pending = requestRepository.findByUserIdAndStatus(u.getId(), "PENDING_APPROVAL");
        for (RequestEntity r : pending) {
            r.setDecidedBy(newMgrId);
            requestRepository.save(r);
            transferred++;
        }
        return transferred;
    }

    @RequestMapping(value = { "/admin/users/{id}/change-team", "/admin/users/{id}/team" }, method = {
            RequestMethod.POST, RequestMethod.PUT })
    @Operation(summary = "Đổi nhóm của nhân viên — ghi audit log")
    public ApiResponse<Map<String, Object>> changeTeam(
            @PathVariable String id,
            @RequestBody ChangeTeamRequest req) {
        User user = findUserByIdOrCode(id);
        UUID targetTeamId = null;
        String targetTeamName = req.getTeamName();

        if (req.getTeamId() != null && !req.getTeamId().isBlank()) {
            try {
                targetTeamId = UUID.fromString(req.getTeamId().trim());
            } catch (Exception ignored) {
            }
        }
        if (targetTeamId == null && targetTeamName != null) {
            for (Team t : teamRepository.findAll()) {
                if (t.getName().equalsIgnoreCase(targetTeamName.trim())) {
                    targetTeamId = t.getId();
                    break;
                }
            }
        }

        Team targetTeam = targetTeamId != null ? teamRepository.findById(targetTeamId).orElse(null) : null;
        String resolvedTeamName = targetTeam != null ? targetTeam.getName()
                : (targetTeamName != null && !targetTeamName.isBlank() ? targetTeamName.trim() : "Chưa có nhóm");

        user.setTeamId(targetTeamId);
        // Sếp trực tiếp tự ăn theo trưởng nhóm của nhóm đích (bỏ tính năng đổi sếp riêng).
        int transferredCount = applyTeamLeaderAsManager(user, targetTeamId);
        userRepository.save(user);
        String newManagerName = user.getManagerId() != null
                ? userRepository.findById(user.getManagerId()).map(User::getFullName).orElse(null) : null;

        // Audit log
        AuditLog audit = AuditLog.builder()
                .action("CHANGE_TEAM")
                .entityName("USER")
                .entityId(user.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .newValue("Chuyển sang nhóm: " + resolvedTeamName
                        + (newManagerName != null ? " — sếp mới: " + newManagerName : " — nhóm chưa có trưởng, chuyển HR duyệt"))
                .reason(req.getReason() != null ? req.getReason().trim() : "Điều chuyển nhân sự")
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        Map<String, Object> respData = new HashMap<>();
        respData.put("userId", user.getId().toString());
        respData.put("employeeCode", user.getEmployeeCode());
        respData.put("teamId", targetTeamId != null ? targetTeamId.toString() : null);
        respData.put("teamName", resolvedTeamName);
        respData.put("managerId", user.getManagerId() != null ? user.getManagerId().toString() : null);
        respData.put("managerName", newManagerName);
        respData.put("transferredRequestsCount", transferredCount);

        return ApiResponse.ok(respData,
                "Đổi nhóm thành công" + (newManagerName != null ? " — quản lý trực tiếp: " + newManagerName : ""));
    }

    private String resolveActorName() {
        if (CurrentUser.userId() != null) {
            return userRepository.findById(CurrentUser.userId())
                    .map(User::getFullName)
                    .orElse(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM");
        }
        return CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "HR_ADMIN";
    }

    private String resolveClientIp(jakarta.servlet.http.HttpServletRequest request) {
        if (request == null)
            return "127.0.0.1";
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        String remote = request.getRemoteAddr();
        return (remote != null && !remote.isBlank()) ? remote : "127.0.0.1";
    }

    private User findUserByIdOrCode(String idOrCode) {
        try {
            UUID uid = UUID.fromString(idOrCode.trim());
            return userRepository.findById(uid)
                    .orElseGet(() -> userRepository.findByEmployeeCodeIgnoreCase(idOrCode.trim())
                            .orElseThrow(() -> new RuntimeException("Không tìm thấy nhân viên: " + idOrCode)));
        } catch (IllegalArgumentException e) {
            return userRepository.findByEmployeeCodeIgnoreCase(idOrCode.trim())
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy nhân viên: " + idOrCode));
        }
    }

    private String generateSecureRandomPassword() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghjkmnpqrstuvwxyz";
        String digits = "23456789";
        String special = "@#$!%*";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder();
        sb.append(upper.charAt(random.nextInt(upper.length())));
        sb.append(lower.charAt(random.nextInt(lower.length())));
        sb.append(digits.charAt(random.nextInt(digits.length())));
        sb.append(special.charAt(random.nextInt(special.length())));
        String allChars = upper + lower + digits + special;
        for (int i = 0; i < 4; i++) {
            sb.append(allChars.charAt(random.nextInt(allChars.length())));
        }
        return "Act@" + sb.toString();
    }

    @PostMapping("/admin/users/{id}/reset-password")
    @Operation(summary = "Admin cấp lại mật khẩu & Mở khóa Brute-Force (S40-C)")
    public ApiResponse<String> adminResetPassword(@PathVariable String id) {
        User user = findUserByIdOrCode(id);
        if ("INACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Nhân viên đã nghỉ việc — không thể cấp lại mật khẩu. Hãy kích hoạt lại tài khoản trước.");
        }
        String tempPass = generateSecureRandomPassword();
        user.setMustChangePassword(true);
        user.setStatus("ACTIVE");
        user.setPasswordHash(passwordEncoder.encode(tempPass));
        userRepository.save(user);

        // Thu hồi toàn bộ phiên đăng nhập cũ
        authService.revokeAllSessions(user.getId(), "ADMIN_RESET_PASSWORD");

        // Gửi email thông báo cấp lại mật khẩu tạm thời qua Gmail SMTP không đồng bộ (Async)
        boolean emailSent = false;
        try {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                if (emailService.isMailDeliverable()) {
                    emailSent = true;
                    java.util.concurrent.CompletableFuture.runAsync(() -> {
                        try {
                            emailService.sendAccountActivationEmail(user.getEmail(), user.getFullName(),
                                    user.getEmployeeCode(), tempPass);
                        } catch (Exception ex) {
                            System.err.println("[adminResetPassword] Lỗi gửi email async cho " + user.getEmail() + ": " + ex.getMessage());
                        }
                    });
                }
            }
        } catch (Exception ignored) {
        }

        // Bắn thông báo bảo mật trong hệ thống
        try {
            notificationDispatcher.dispatch(
                    "SECURITY_ALERT",
                    user.getId(),
                    "Mật khẩu tài khoản đã được cấp lại bởi Quản trị viên",
                    "Quản trị viên đã cấp lại mật khẩu tạm thời cho tài khoản của bạn. Mọi phiên đăng nhập cũ đã bị thu hồi. Vui lòng đăng nhập bằng mật khẩu mới và đổi mật khẩu ngay.",
                    "SECURITY",
                    "HIGH",
                    "/account/profile",
                    "admin-reset-pw:" + user.getId() + ":" + System.currentTimeMillis()
            );
        } catch (Exception ignored) {}

        AuditLog audit = AuditLog.builder()
                .action("ADMIN_RESET_PASSWORD")
                .entityName("USER")
                .entityId(user.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .oldValue("Mật khẩu cũ (đã mã hóa)")
                .newValue("Cấp lại mật khẩu mới: " + tempPass)
                .reason("Admin reset mật khẩu theo yêu cầu hỗ trợ")
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        String msg = "Mật khẩu tạm thời (" + tempPass + ") đã được cấp lại thành công! " +
                (emailSent ? "Đã gửi email thông báo qua Gmail tới " + user.getEmail()
                        : "Hệ thống đã phát lệnh gửi tới Gmail " + user.getEmail());
        return ApiResponse.ok(tempPass, msg);
    }

    private int cleanupDeactivatedUser(User u, String replacementManagerIdStr, String reason) {
        int transferredRequests = 0;

        // 1. Thu hồi toàn bộ phiên đăng nhập cũ
        try {
            authService.revokeAllSessions(u.getId(), "USER_DEACTIVATED");
        } catch (Exception ignored) {}

        // 2. Nếu user đang làm Trưởng nhóm (leaderId) của các nhóm -> Gỡ leaderId
        List<Team> teamsLedByU = teamRepository.findAll().stream()
                .filter(t -> u.getId().equals(t.getLeaderId()))
                .toList();
        for (Team t : teamsLedByU) {
            t.setLeaderId(null);
            t.setUpdatedAt(LocalDateTime.now());
            teamRepository.save(t);
        }

        // 3. Tìm cấp quản lý thay thế cho các nhân viên cấp dưới trực tiếp của user
        List<User> subordinates = userRepository.findAll().stream()
                .filter(sub -> u.getId().equals(sub.getManagerId()))
                .toList();

        if (!subordinates.isEmpty()) {
            User replacementManager = null;
            if (replacementManagerIdStr != null && !replacementManagerIdStr.isBlank()) {
                try {
                    User candidate = findUserByIdOrCode(replacementManagerIdStr);
                    if (!"INACTIVE".equalsIgnoreCase(candidate.getStatus()) && !"LOCKED".equalsIgnoreCase(candidate.getStatus()) && !candidate.getId().equals(u.getId())) {
                        replacementManager = candidate;
                    }
                } catch (Exception ignored) {}
            }

            // Fallback 1: Cấp quản lý của chính u (nếu hợp lệ)
            if (replacementManager == null && u.getManagerId() != null) {
                User uMgr = userRepository.findById(u.getManagerId()).orElse(null);
                if (uMgr != null && !"INACTIVE".equalsIgnoreCase(uMgr.getStatus()) && !"LOCKED".equalsIgnoreCase(uMgr.getStatus())) {
                    replacementManager = uMgr;
                }
            }
            // Fallback 2: Quản lý mặc định (05ACT)
            if (replacementManager == null) {
                replacementManager = userRepository.findByEmployeeCodeIgnoreCase("05ACT")
                        .filter(a -> !"INACTIVE".equalsIgnoreCase(a.getStatus()) && !"LOCKED".equalsIgnoreCase(a.getStatus()))
                        .orElse(null);
            }
            // Fallback 3: Bất kỳ HR_ADMIN hoặc ADMIN nào đang hoạt động
            if (replacementManager == null) {
                replacementManager = userRepository.findAll().stream()
                        .filter(a -> (Roles.isHrLike(a.getRole()))
                                && !"INACTIVE".equalsIgnoreCase(a.getStatus()) && !"LOCKED".equalsIgnoreCase(a.getStatus()) && !a.getId().equals(u.getId()))
                        .findFirst().orElse(null);
            }

            UUID newMgrId = replacementManager != null ? replacementManager.getId() : null;

            for (User sub : subordinates) {
                sub.setManagerId(newMgrId);
                userRepository.save(sub);

                // Chuyển giao các đơn PENDING_APPROVAL của nhân viên cấp dưới
                List<RequestEntity> pendingList = requestRepository.findByUserIdAndStatus(sub.getId(), "PENDING_APPROVAL");
                for (RequestEntity req : pendingList) {
                    if (u.getId().equals(req.getDecidedBy()) || req.getDecidedBy() == null) {
                        req.setDecidedBy(newMgrId);
                        requestRepository.save(req);
                        transferredRequests++;
                    }
                }

                // Thông báo cho nhân viên cấp dưới
                if (replacementManager != null) {
                    try {
                        notificationDispatcher.dispatch(
                                "MANAGER_REASSIGNED",
                                sub.getId(),
                                "Thay đổi Người quản lý trực tiếp",
                                "Do người quản lý cũ (" + u.getFullName() + ") ngừng hoạt động, người quản lý phê duyệt trực tiếp của bạn đã được chuyển giao sang: "
                                        + replacementManager.getFullName() + " (" + replacementManager.getEmployeeCode() + ").",
                                "SYSTEM",
                                "HIGH",
                                "/attendance/requests",
                                "mgr-cleanup:" + sub.getId() + ":" + System.currentTimeMillis()
                        );
                    } catch (Exception ignored) {}
                }
            }

            // Thông báo cho người quản lý tiếp quản
            if (replacementManager != null && !subordinates.isEmpty()) {
                try {
                    notificationDispatcher.dispatch(
                            "MANAGER_REASSIGNED",
                            replacementManager.getId(),
                            "Tiếp nhận nhân sự từ người tiền nhiệm",
                            "Bạn đã được phân công tiếp nhận " + subordinates.size() + " nhân viên trực tiếp và "
                                    + transferredRequests + " đơn chờ duyệt do " + u.getFullName() + " (" + u.getEmployeeCode() + ") ngừng hoạt động.",
                            "SYSTEM",
                            "HIGH",
                            "/attendance/approvals",
                            "mgr-takeover:" + replacementManager.getId() + ":" + System.currentTimeMillis()
                    );
                } catch (Exception ignored) {}
            }
        }

        return transferredRequests;
    }

    @GetMapping("/admin/users/{id}")
    @Operation(summary = "Xem chi tiết hồ sơ nhân viên (S40 / A3)")
    public ApiResponse<EmployeeDto> getEmployeeDetail(@PathVariable String id) {
        User u = findUserByIdOrCode(id);
        return ApiResponse.ok(toEmployeeDto(u), "Lấy thông tin chi tiết nhân viên thành công");
    }

    @PostMapping("/admin/users/{id}/convert-to-official")
    @Operation(summary = "Chuyển nhân viên thử việc sang chính thức và cộng bù sổ phép")
    public ApiResponse<EmployeeDto> convertToOfficial(@PathVariable String id,
                                                      @RequestBody(required = false) ConvertOfficialRequest req) {
        User u = findUserByIdOrCode(id);
        if (!u.isProbation()) {
            throw new RuntimeException("Nhân viên " + u.getEmployeeCode() + " đã ở trạng thái chính thức");
        }
        LocalDate hire = u.getHireDate() != null ? u.getHireDate() : u.getJoinedDate();
        LocalDate officialDate = req != null && req.getOfficialDate() != null ? req.getOfficialDate() : LocalDate.now();
        if (hire != null && officialDate.isBefore(hire)) {
            throw new RuntimeException("Ngày chính thức không được trước ngày vào làm: " + officialDate);
        }
        u.setEmploymentType("OFFICIAL");
        u.setOfficialDate(officialDate);
        userRepository.save(u);

        // Cộng bù các tháng phép năm kể từ ngày vào làm — gồm cả thời gian thử việc vốn
        // bị "khóa" (docs/02: phép thử việc chỉ được cộng khi chính thức hóa).
        int created = 0;
        try {
            created = leaveAccrualService.backfillForOnboarding(u);
        } catch (Exception ex) {
            System.err.println("[convertToOfficial] Không cộng bù được phép cho "
                    + u.getEmployeeCode() + ": " + ex.getMessage());
        }

        try {
            String notifBody = created > 0
                    ? "Phép năm của thời gian thử việc đã được cộng bù (" + created + " dòng). Từ "
                            + officialDate + ", bạn được tạo đơn nghỉ phép và tham gia đánh giá OKR."
                    : "Từ " + officialDate + ", bạn được tạo đơn nghỉ phép và tham gia đánh giá OKR.";
            notificationDispatcher.dispatch(
                    "ACCOUNT",
                    u.getId(),
                    "Chúc mừng bạn đã trở thành nhân viên chính thức!",
                    notifBody,
                    "PROFILE",
                    "HIGH",
                    "/account/profile",
                    "convert-official:" + u.getId());
        } catch (Exception ignored) {
        }

        return ApiResponse.ok(toEmployeeDto(u),
                "Đã chuyển " + u.getFullName() + " sang chính thức; cộng bù " + created + " dòng phép.");
    }

    @PostMapping("/admin/users/{id}/resign")
    @Operation(summary = "Đánh dấu nhân viên đã nghỉ việc (INACTIVE) — rời khỏi tổ chức nhưng giữ lịch sử")
    public ApiResponse<EmployeeDto> resignEmployee(@PathVariable String id,
                                                 @RequestBody(required = false) Map<String, Object> req) {
        User u = findUserByIdOrCode(id);
        if ("INACTIVE".equalsIgnoreCase(u.getStatus())) {
            throw new RuntimeException("Nhân viên " + u.getEmployeeCode() + " đã ở trạng thái nghỉ việc");
        }
        String reason = req != null && req.get("reason") != null && !String.valueOf(req.get("reason")).isBlank()
                ? String.valueOf(req.get("reason")).trim()
                : "Đánh dấu nghỉ việc từ trang quản lý nhân sự";
        String replacementMgr = req != null && req.get("replacementManagerId") != null
                ? String.valueOf(req.get("replacementManagerId")).trim() : null;

        String oldStatus = u.getStatus();
        u.setStatus("INACTIVE");
        // Rời khỏi tổ chức: bỏ nhóm/đơn vị trực tiếp nhưng GIỮ ca & quản lý để lịch sử chấm công còn tra cứu được.
        u.setTeamId(null);
        u.setManagerId(null);
        userRepository.save(u);

        int transferred = cleanupDeactivatedUser(u, replacementMgr, reason);

        AuditLog audit = AuditLog.builder()
                .action("RESIGN_EMPLOYEE")
                .entityName("USER")
                .entityId(u.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .oldValue("Trạng thái: " + oldStatus)
                .newValue("Trạng thái: INACTIVE")
                .reason(reason)
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        return ApiResponse.ok(toEmployeeDto(u),
                "Đã đánh dấu " + u.getFullName() + " (" + u.getEmployeeCode() + ") đã nghỉ việc. "
                        + "Đã chuyển " + transferred + " đơn chờ duyệt sang cấp quản lý kế tiếp.");
    }

    @PostMapping("/admin/users/{id}/lock")
    @Operation(summary = "Tạm khóa tài khoản (LOCKED) — chặn đăng nhập & thu hồi phiên, GIỮ NGUYÊN vị trí tổ chức")
    public ApiResponse<EmployeeDto> lockEmployee(@PathVariable String id,
                                                 @RequestBody(required = false) Map<String, Object> req) {
        User u = findUserByIdOrCode(id);
        if (CurrentUser.userId() != null && CurrentUser.userId().equals(u.getId())) {
            throw new RuntimeException("Không thể tự tạm khóa tài khoản của chính mình");
        }
        if ("INACTIVE".equalsIgnoreCase(u.getStatus())) {
            throw new RuntimeException("Nhân viên " + u.getEmployeeCode() + " đã nghỉ việc — không thể tạm khóa");
        }
        if ("LOCKED".equalsIgnoreCase(u.getStatus())) {
            return ApiResponse.ok(toEmployeeDto(u), "Tài khoản " + u.getEmployeeCode() + " đã ở trạng thái tạm khóa");
        }
        String reason = req != null && req.get("reason") != null && !String.valueOf(req.get("reason")).isBlank()
                ? String.valueOf(req.get("reason")).trim()
                : "Tạm khóa tài khoản từ trang quản lý nhân sự";
        String oldStatus = u.getStatus();
        u.setStatus("LOCKED");
        userRepository.save(u);
        // Khác "Đã nghỉ": tạm khóa KHÔNG chuyển cấp dưới/đơn chờ; chỉ chặn phiên hiện tại.
        authService.revokeAllSessions(u.getId(), "TẠM KHÓA: " + reason);

        auditLogRepository.save(AuditLog.builder()
                .action("LOCK_USER")
                .entityName("USER")
                .entityId(u.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .oldValue("Trạng thái: " + oldStatus)
                .newValue("Trạng thái: LOCKED")
                .reason(reason)
                .ipAddress("127.0.0.1")
                .build());

        return ApiResponse.ok(toEmployeeDto(u),
                "Đã tạm khóa " + u.getFullName() + " (" + u.getEmployeeCode() + "). Toàn bộ phiên đăng nhập đã bị thu hồi.");
    }

    @PostMapping("/admin/users/{id}/unlock")
    @Operation(summary = "Mở khóa tài khoản đang tạm khóa (LOCKED) → ACTIVE")
    public ApiResponse<EmployeeDto> unlockEmployee(@PathVariable String id,
                                                   @RequestBody(required = false) Map<String, Object> req) {
        User u = findUserByIdOrCode(id);
        if (!"LOCKED".equalsIgnoreCase(u.getStatus())) {
            throw new RuntimeException("Tài khoản " + u.getEmployeeCode() + " không ở trạng thái tạm khóa");
        }
        String reason = req != null && req.get("reason") != null && !String.valueOf(req.get("reason")).isBlank()
                ? String.valueOf(req.get("reason")).trim()
                : "Mở khóa tài khoản từ trang quản lý nhân sự";
        u.setStatus("ACTIVE");
        userRepository.save(u);

        auditLogRepository.save(AuditLog.builder()
                .action("UNLOCK_USER")
                .entityName("USER")
                .entityId(u.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .oldValue("Trạng thái: LOCKED")
                .newValue("Trạng thái: ACTIVE")
                .reason(reason)
                .ipAddress("127.0.0.1")
                .build());

        return ApiResponse.ok(toEmployeeDto(u),
                "Đã mở khóa tài khoản " + u.getFullName() + " (" + u.getEmployeeCode() + ").");
    }

    @DeleteMapping("/admin/users/{id}")
    @Operation(summary = "Xóa VĨNH VIỄN nhân sự cùng toàn bộ dữ liệu liên quan (không khôi phục được)")
    public ApiResponse<Map<String, Object>> deleteEmployee(
            @PathVariable String id,
            @RequestParam(required = false) String replacementManagerId,
            @RequestParam(required = false, defaultValue = "Xóa vĩnh viễn nhân sự khỏi hệ thống") String reason) {
        User u = findUserByIdOrCode(id);

        // Không cho HR tự xóa chính mình — tránh mất phiên quản trị đang dùng.
        UUID actorId = CurrentUser.userId();
        if (actorId != null && actorId.equals(u.getId())) {
            throw new RuntimeException("Không thể xóa chính tài khoản đang đăng nhập.");
        }

        // Chụp lại thông tin cần cho audit/response TRƯỚC khi xóa bản ghi.
        String oldStatus = u.getStatus();
        String employeeCode = u.getEmployeeCode();
        String fullName = u.getFullName();
        String userIdStr = u.getId().toString();

        // 1) Chuyển cấp dưới & đơn chờ sang quản lý kế tiếp + thu hồi phiên (tổ chức không mồ côi).
        int transferred = cleanupDeactivatedUser(u, replacementManagerId, reason);

        // 2) Ghi audit TRƯỚC khi xóa — audit_logs không FK tới user bị xóa.
        AuditLog audit = AuditLog.builder()
                .action("HARD_DELETE_USER")
                .entityName("USER")
                .entityId(userIdStr)
                .userId(actorId)
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .oldValue("Trạng thái: " + oldStatus + ", Mã: " + employeeCode + ", Tên: " + fullName)
                .newValue("XÓA VĨNH VIỄN khỏi hệ thống")
                .reason(reason)
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);
        auditLogRepository.flush();

        // 3) Xóa CỨNG: user + toàn bộ dữ liệu liên quan, NULL hóa tham chiếu chéo.
        long deletedRecords = userPurgeService.purge(u);

        Map<String, Object> resp = new HashMap<>();
        resp.put("userId", userIdStr);
        resp.put("employeeCode", employeeCode);
        resp.put("transferredRequestsCount", transferred);
        resp.put("deletedRecords", deletedRecords);
        return ApiResponse.ok(resp, "Đã xóa vĩnh viễn " + fullName + " (" + employeeCode + ") cùng " + deletedRecords + " bản ghi liên quan. Đã chuyển " + transferred + " đơn chờ duyệt.");
    }

    @PostMapping("/admin/users/bulk-assign-team")
    @Operation(summary = "Điều chuyển phòng ban / nhóm hàng loạt cho nhiều nhân viên")
    public ApiResponse<Map<String, Object>> bulkAssignTeam(@RequestBody Map<String, Object> req) {
        Object userIdsObj = req.get("userIds");
        String teamIdStr = (String) req.get("teamId");
        String reason = req.get("reason") != null ? String.valueOf(req.get("reason")).trim() : "Điều chuyển nhóm hàng loạt";

        UUID teamId = null;
        String teamName = "Chưa có nhóm";
        if (teamIdStr != null && !teamIdStr.isBlank() && !"null".equalsIgnoreCase(teamIdStr)) {
            try {
                teamId = UUID.fromString(teamIdStr.trim());
                teamName = teamRepository.findById(teamId).map(Team::getName).orElse("Nhóm");
            } catch (Exception ignored) {}
        }

        List<String> userIds = new ArrayList<>();
        if (userIdsObj instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) userIds.add(String.valueOf(item).trim());
            }
        }

        int updatedCount = 0;
        int transferredRequestsTotal = 0;
        for (String uid : userIds) {
            try {
                User u = findUserByIdOrCode(uid);
                u.setTeamId(teamId);
                // Sếp trực tiếp tự ăn theo trưởng nhóm của nhóm đích.
                transferredRequestsTotal += applyTeamLeaderAsManager(u, teamId);
                userRepository.save(u);
                updatedCount++;
            } catch (Exception ignored) {}
        }

        AuditLog audit = AuditLog.builder()
                .action("BULK_ASSIGN_TEAM")
                .entityName("USER")
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .newValue("Điều chuyển " + updatedCount + " nhân viên sang nhóm: " + teamName)
                .reason(reason)
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        Map<String, Object> result = new HashMap<>();
        result.put("updatedCount", updatedCount);
        result.put("teamName", teamName);
        result.put("transferredRequestsCount", transferredRequestsTotal);

        return ApiResponse.ok(result, "Đã điều chuyển " + updatedCount + " nhân viên sang nhóm " + teamName + " thành công.");
    }

    @PutMapping("/admin/users/{id}")
    @Operation(summary = "Chỉnh sửa hồ sơ nhân viên & ghi nhật ký kiểm toán (S40 / A3 / A5)")
    public ApiResponse<EmployeeDto> updateEmployee(@PathVariable String id, @RequestBody Map<String, Object> req) {
        User u = findUserByIdOrCode(id);
        String oldSnapshot = String.format("Tên: %s, Email: %s, Chức danh: %s, Nhóm: %s, Role: %s, Trạng thái: %s, Manager: %s",
                u.getFullName(), u.getEmail(), u.getPositionName(), u.getTeamId(), u.getRole(), u.getStatus(), u.getManagerId());

        if (req.containsKey("fullName") && req.get("fullName") != null) {
            u.setFullName(String.valueOf(req.get("fullName")).trim());
        }
        if (req.containsKey("email") && req.get("email") != null) {
            u.setEmail(String.valueOf(req.get("email")).trim());
        }
        if (req.containsKey("positionName") && req.get("positionName") != null) {
            u.setPositionName(String.valueOf(req.get("positionName")).trim());
        }
        if (req.containsKey("role") && req.get("role") != null) {
            String newRole = Roles.normalize(String.valueOf(req.get("role")));
            // Giá trị cũ trước khi tách HR: quy về nhân sự nghiệp vụ; HR bật
            // HR_MANAGER một cách tường minh cho trưởng/phó phòng nhân sự.
            if (Roles.HR_LEGACY.equals(newRole)) newRole = Roles.HR;
            if (!Roles.ASSIGNABLE.contains(newRole)) {
                throw new RuntimeException("Vai trò không hợp lệ: " + newRole);
            }
            // Chỉ ADMIN được đổi vai trò của tài khoản khác.
            if (!newRole.equals(u.getRole()) && !"ADMIN".equalsIgnoreCase(CurrentUser.role())) {
                throw new RuntimeException("Chỉ ADMIN được phép thay đổi vai trò tài khoản");
            }
            u.setRole(newRole);
        }
        if (req.containsKey("status") && req.get("status") != null) {
            String newStatus = String.valueOf(req.get("status")).toUpperCase().trim();
            if (!java.util.Set.of("ACTIVE", "PENDING_ACTIVATION", "LOCKED", "INACTIVE").contains(newStatus)) {
                throw new RuntimeException("Trạng thái không hợp lệ: " + newStatus);
            }
            if (!newStatus.equals(u.getStatus())) {
                u.setStatus(newStatus);
                if ("INACTIVE".equalsIgnoreCase(newStatus)) {
                    String replacementMgr = req.containsKey("replacementManagerId")
                            ? String.valueOf(req.get("replacementManagerId")).trim() : null;
                    cleanupDeactivatedUser(u, replacementMgr, "Cập nhật trạng thái người dùng thành " + newStatus);
                } else if ("LOCKED".equalsIgnoreCase(newStatus)) {
                    // Tạm khóa: chỉ chặn đăng nhập & thu hồi phiên, không chuyển cấp dưới/đơn chờ.
                    authService.revokeAllSessions(u.getId(), "Cập nhật trạng thái người dùng thành LOCKED");
                }
            }
        }
        if (req.containsKey("teamId")) {
            String teamIdStr = String.valueOf(req.get("teamId"));
            UUID oldTeamId = u.getTeamId();
            UUID newTeamId = null;
            if (teamIdStr != null && !teamIdStr.isBlank() && !"null".equalsIgnoreCase(teamIdStr)) {
                try {
                    newTeamId = UUID.fromString(teamIdStr.trim());
                } catch (Exception ignored) {}
            }
            u.setTeamId(newTeamId);
            // Sếp trực tiếp tự ăn theo trưởng nhóm; chỉ đồng bộ khi nhóm thực sự thay đổi
            // (tránh sửa hồ sơ không liên quan làm reset sếp của nhóm chưa có trưởng).
            if (!Objects.equals(oldTeamId, newTeamId)) {
                applyTeamLeaderAsManager(u, newTeamId);
            }
        }

        userRepository.save(u);

        String reason = req.get("reason") != null && !String.valueOf(req.get("reason")).isBlank()
                ? String.valueOf(req.get("reason")).trim()
                : "Cập nhật hồ sơ nhân sự từ trang quản lý S40";

        String newSnapshot = String.format("Tên: %s, Email: %s, Chức danh: %s, Nhóm: %s, Role: %s, Trạng thái: %s, Manager: %s",
                u.getFullName(), u.getEmail(), u.getPositionName(), u.getTeamId(), u.getRole(), u.getStatus(), u.getManagerId());

        // Ghi Audit Log (A5)
        AuditLog audit = AuditLog.builder()
                .action("UPDATE_USER_PROFILE")
                .entityName("USER")
                .entityId(u.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "SYSTEM")
                .userName(resolveActorName())
                .oldValue(oldSnapshot)
                .newValue(newSnapshot)
                .reason(reason)
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        return ApiResponse.ok(toEmployeeDto(u), "Cập nhật thông tin nhân viên thành công!");
    }

    @GetMapping("/admin/roles/matrix")
    @Operation(summary = "Ma trận phân quyền RBAC 5 vai trò (S15)")
    public ApiResponse<Map<String, Object>> getRolesMatrix() {
        // HR và HR_MANAGER ngang quyền nhau ở mọi nghiệp vụ; khác nhau duy nhất ở
        // phép chức vụ (hrManager=true). Không dựng cột riêng để tránh 2 cột y hệt.
        Map<String, Object> matrix = Map.of(
                "roles", List.of("EMPLOYEE", "MANAGER", "HR", "HR_MANAGER", "ADMIN"),
                "permissions", List.of(
                        Map.of("resource", "ATTENDANCE_CHECKIN", "EMPLOYEE", true, "MANAGER", true, "HR", true,
                                "HR_MANAGER", true, "ADMIN", true),
                        Map.of("resource", "ATTENDANCE_APPROVALS", "EMPLOYEE", false, "MANAGER", true, "HR", true,
                                "HR_MANAGER", true, "ADMIN", true),
                        Map.of("resource", "TIMESHEET_EDIT_CELL", "EMPLOYEE", false, "MANAGER", false, "HR", true,
                                "HR_MANAGER", true, "ADMIN", true),
                        Map.of("resource", "RULE_ENGINE_MANAGE", "EMPLOYEE", false, "MANAGER", false, "HR", false,
                                "HR_MANAGER", false, "ADMIN", true),
                        Map.of("resource", "USER_LIFECYCLE_MANAGE", "EMPLOYEE", false, "MANAGER", false, "HR", true,
                                "HR_MANAGER", true, "ADMIN", true),
                        Map.of("resource", "LEAVE_POSITION_BONUS", "EMPLOYEE", false, "MANAGER", true, "HR", false,
                                "HR_MANAGER", true, "ADMIN", false)));
        return ApiResponse.ok(matrix, "Lấy ma trận phân quyền RBAC thành công");
    }

    @GetMapping("/admin/audit-logs")
    @Operation(summary = "Nhật ký kiểm toán tập trung Centralized Audit Trail — append-only (S35 / S45 / CORE-AUDIT-01)")
    public ApiResponse<List<AuditLogDto>> getAuditLogs(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String userCode,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String affectedUser,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        List<AuditLogDto> results = new ArrayList<>();

        // 1. Lấy toàn bộ từ DB
        List<AuditLog> dbLogs = auditLogRepository.findAllByOrderByCreatedAtDesc();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        for (AuditLog a : dbLogs) {
            String ts = a.getCreatedAt() != null ? a.getCreatedAt().format(fmt) : LocalDateTime.now().format(fmt);
            String diff = "";
            if (a.getOldValue() != null && a.getNewValue() != null) {
                diff = a.getOldValue() + " → " + a.getNewValue();
            } else if (a.getNewValue() != null) {
                diff = a.getNewValue();
            } else {
                diff = a.getAction() != null ? a.getAction() : "";
            }

            AuditLogDto dto = AuditLogDto.builder()
                    .id(a.getId() != null ? a.getId().toString() : "aud-" + System.currentTimeMillis())
                    .timestamp(ts)
                    .actorCode(a.getUserCode() != null ? a.getUserCode() : "Admin")
                    .actorName(a.getUserName() != null ? a.getUserName() : "Quản Trị Viên")
                    .action(a.getAction())
                    .entity(a.getEntityName())
                    .entityId(a.getEntityId())
                    .oldValue(a.getOldValue())
                    .newValue(a.getNewValue())
                    .reason(a.getReason() != null ? a.getReason() : "Thao tác hệ thống")
                    .details(diff + (a.getReason() != null ? " [Lý do: " + a.getReason() + "]" : ""))
                    .ipAddress(a.getIpAddress() != null && !a.getIpAddress().isBlank() ? a.getIpAddress() : "127.0.0.1")
                    .affectedUser(a.getEntityId())
                    .build();
            results.add(dto);
        }

        // 2. Filter
        List<AuditLogDto> filtered = results.stream().filter(l -> {
            if (keyword != null && !keyword.isBlank()) {
                String kw = keyword.toLowerCase().trim();
                boolean m = (l.getActorName() != null && l.getActorName().toLowerCase().contains(kw))
                        || (l.getActorCode() != null && l.getActorCode().toLowerCase().contains(kw))
                        || (l.getAction() != null && l.getAction().toLowerCase().contains(kw))
                        || (l.getEntity() != null && l.getEntity().toLowerCase().contains(kw))
                        || (l.getDetails() != null && l.getDetails().toLowerCase().contains(kw))
                        || (l.getReason() != null && l.getReason().toLowerCase().contains(kw))
                        || (l.getOldValue() != null && l.getOldValue().toLowerCase().contains(kw))
                        || (l.getNewValue() != null && l.getNewValue().toLowerCase().contains(kw))
                        || (l.getEntityId() != null && l.getEntityId().toLowerCase().contains(kw));
                if (!m)
                    return false;
            }
            if (actor != null && !actor.isBlank()) {
                String ac = actor.toLowerCase().trim();
                if (l.getActorCode() == null || !l.getActorCode().toLowerCase().contains(ac))
                    return false;
            }
            if (userCode != null && !userCode.isBlank()) {
                if (l.getActorCode() == null || !l.getActorCode().equalsIgnoreCase(userCode.trim()))
                    return false;
            }
            if (action != null && !action.isBlank()) {
                if (l.getAction() == null || !l.getAction().equalsIgnoreCase(action.trim()))
                    return false;
            }
            if (entityName != null && !entityName.isBlank()) {
                if (l.getEntity() == null || !l.getEntity().equalsIgnoreCase(entityName.trim()))
                    return false;
            }
            if (category != null && !category.isBlank() && !"ALL".equalsIgnoreCase(category)) {
                if (l.getEntity() == null || !l.getEntity().equalsIgnoreCase(category.trim()))
                    return false;
            }
            if (affectedUser != null && !affectedUser.isBlank()) {
                String aff = affectedUser.toLowerCase().trim();
                boolean affMatch = (l.getEntityId() != null && l.getEntityId().toLowerCase().contains(aff))
                        || (l.getDetails() != null && l.getDetails().toLowerCase().contains(aff))
                        || (l.getOldValue() != null && l.getOldValue().toLowerCase().contains(aff))
                        || (l.getNewValue() != null && l.getNewValue().toLowerCase().contains(aff))
                        || (l.getReason() != null && l.getReason().toLowerCase().contains(aff));
                if (!affMatch)
                    return false;
            }
            return true;
        }).collect(Collectors.toList());

        return ApiResponse.ok(filtered, "Lấy nhật ký kiểm toán thành công");
    }

    @RequestMapping(value = { "/admin/audit-logs/**", "/audit-logs/**" }, method = { RequestMethod.PUT,
            RequestMethod.DELETE, RequestMethod.PATCH })
    @Operation(summary = "Chặn sửa/xóa nhật ký kiểm toán — bảo vệ tính toàn vẹn append-only (S35)")
    public ResponseEntity<ApiResponse<Void>> blockAuditLogMutation() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResponse.error(
                        "Nhật ký kiểm toán là bất biến (append-only), nghiêm cấm mọi hành vi chỉnh sửa hoặc xóa dữ liệu!"));
    }

    @PostMapping(value = { "/attendance/timesheet/override", "/admin/timesheet/override" })
    @Operation(summary = "Sửa 1 ô bảng công thủ công — bắt buộc lý do & ghi audit log (S15/S35)")
    public ApiResponse<Map<String, Object>> overrideTimesheetCell(@RequestBody TimesheetOverrideRequest req,
            jakarta.servlet.http.HttpServletRequest httpRequest) {
        if (req.getReason() == null || req.getReason().trim().isBlank()) {
            throw new RuntimeException("Lý do sửa bảng công là bắt buộc");
        }

        String empCode = req.getEmployeeCode() != null ? req.getEmployeeCode().trim() : "136ACT";
        String empName = req.getEmployeeName() != null ? req.getEmployeeName().trim() : "Vũ Văn Luận";
        String field = req.getFieldName() != null ? req.getFieldName().trim() : "công thực tế";
        String oldV = req.getOldValue() != null ? req.getOldValue().trim() : "21.5";
        String newV = req.getNewValue() != null ? req.getNewValue().trim() : "22.0";

        // Kỳ ghi trên nhật ký phải suy từ workDate của chính lần sửa — trước đây viết cứng "11/2026"
        // nên mọi thao tác ở kỳ khác đều bị ghi nhầm kỳ.
        String periodLabel;
        try {
            java.time.LocalDate workDate = java.time.LocalDate.parse(req.getWorkDate().trim());
            periodLabel = workDate.getMonthValue() + "/" + workDate.getYear();
        } catch (Exception ignored) {
            java.time.YearMonth now = java.time.YearMonth.now();
            periodLabel = now.getMonthValue() + "/" + now.getYear();
        }

        // Ghi Audit Log bắt buộc
        AuditLog audit = AuditLog.builder()
                .action("UPDATE_TIMESHEET")
                .entityName("TIMESHEET")
                .entityId("Bảng công " + periodLabel + " - " + empName + " (" + empCode + ")")
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "01HR")
                .userName(resolveActorName())
                .oldValue(field + ": " + oldV)
                .newValue(field + ": " + newV)
                .reason(req.getReason().trim())
                .ipAddress(resolveClientIp(httpRequest))
                .build();
        auditLogRepository.save(audit);

        Map<String, Object> resp = new HashMap<>();
        resp.put("employeeCode", empCode);
        resp.put("employeeName", empName);
        resp.put("fieldName", field);
        resp.put("oldValue", oldV);
        resp.put("newValue", newV);
        resp.put("reason", req.getReason().trim());
        resp.put("auditId", audit.getId().toString());

        return ApiResponse.ok(resp, "Đã cập nhật ô bảng công và ghi nhận nhật ký kiểm toán!");
    }

    @GetMapping("/admin/holidays")
    @Operation(summary = "Lịch ngày nghỉ lễ (S26)")
    public ApiResponse<List<Holiday>> getHolidays() {
        return ApiResponse.ok(holidayRepository.findAllByOrderByHolidayDateAsc(), "Lấy lịch nghỉ lễ thành công");
    }

    @PostMapping("/admin/delegations")
    @Operation(summary = "Thiết lập ủy quyền phê duyệt khi Quản lý đi vắng (S36)")
    public ApiResponse<Map<String, Object>> createDelegation(@RequestBody Map<String, Object> req) {
        Map<String, Object> del = new HashMap<>(req);
        del.put("id", "DEL-" + System.currentTimeMillis());
        del.put("status", "ACTIVE");
        del.put("createdAt", LocalDateTime.now().toString());
        return ApiResponse.ok(del, "Thiết lập ủy quyền phê duyệt thành công!");
    }

    private void validateHoliday(Holiday holiday) {
        if (holiday.getHolidayDate() == null) {
            throw new RuntimeException("Chọn ngày bắt đầu nghỉ lễ");
        }
        // Ngày lễ có thể kéo dài nhiều ngày: holiday_date = bắt đầu, end_date = kết thúc (bao gồm).
        if (holiday.getEndDate() != null && holiday.getEndDate().isBefore(holiday.getHolidayDate())) {
            throw new RuntimeException("Ngày kết thúc phải sau hoặc bằng ngày bắt đầu");
        }
    }

    @PostMapping("/admin/holidays")
    @Operation(summary = "Thêm ngày nghỉ lễ — không cần sửa code")
    public ApiResponse<Holiday> addHoliday(@RequestBody(required = false) Holiday holiday) {
        if (holiday == null)
            holiday = new Holiday();
        if (holiday.getHolidayDate() == null) {
            holiday.setHolidayDate(LocalDate.of(2026, 12, 25));
        }
        if (holiday.getName() == null) {
            holiday.setName("Ngày nghỉ lễ Giáng Sinh 2026");
        }
        validateHoliday(holiday);
        if (holidayRepository.existsByHolidayDate(holiday.getHolidayDate())) {
            return ApiResponse.ok(holiday, "Ngày lễ đã tồn tại");
        }
        holiday.setId(null);
        java.util.UUID creatorId = CurrentUser.userId();
        holiday.setCreatedBy(creatorId);
        if (creatorId != null) {
            User creator = userRepository.findById(creatorId).orElse(null);
            if (creator != null) holiday.setCreatedByName(creator.getFullName());
        }
        Holiday saved = holidayRepository.save(holiday);
        int adjusted = leaveHolidayReconciliationService.reconcile(saved.dates(),
                "thêm ngày lễ \"" + saved.getName() + "\"");
        return ApiResponse.ok(saved, "Thêm ngày lễ thành công"
                + (adjusted > 0 ? " — đã điều chỉnh " + adjusted + " đơn nghỉ đã duyệt" : ""));
    }

    @PutMapping("/admin/holidays/{id}")
    @Operation(summary = "Sửa ngày nghỉ lễ — nhỡ nhập nhầm")
    public ApiResponse<Holiday> updateHoliday(@PathVariable java.util.UUID id, @RequestBody Holiday req) {
        Holiday h = holidayRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy ngày lễ"));
        Set<LocalDate> changedDates = new LinkedHashSet<>(h.dates());
        if (req.getName() != null) {
            if (req.getName().isBlank()) throw new RuntimeException("Nhập tên ngày nghỉ lễ");
            h.setName(req.getName().trim());
        }
        if (req.getHolidayDate() != null) h.setHolidayDate(req.getHolidayDate());
        h.setEndDate(req.getEndDate());
        if (req.getIsPaid() != null) h.setIsPaid(req.getIsPaid());
        validateHoliday(h);
        holidayRepository.findByHolidayDate(h.getHolidayDate())
                .filter(other -> !other.getId().equals(h.getId()))
                .ifPresent(other -> {
                    throw new RuntimeException("Đã có ngày lễ khác bắt đầu ngày " + h.getHolidayDate());
                });
        Holiday saved = holidayRepository.save(h);
        changedDates.addAll(saved.dates());
        int adjusted = leaveHolidayReconciliationService.reconcile(changedDates,
                "cập nhật ngày lễ \"" + saved.getName() + "\"");
        return ApiResponse.ok(saved, "Cập nhật ngày lễ thành công"
                + (adjusted > 0 ? " — đã điều chỉnh " + adjusted + " đơn nghỉ đã duyệt" : ""));
    }

    @DeleteMapping("/admin/holidays/{id}")
    @Operation(summary = "Xóa ngày nghỉ lễ — thêm nhầm")
    public ApiResponse<String> deleteHoliday(@PathVariable java.util.UUID id) {
        Holiday h = holidayRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy ngày lễ"));
        List<LocalDate> removedDates = h.dates();
        String name = h.getName();
        holidayRepository.delete(h);
        holidayRepository.flush();
        int adjusted = leaveHolidayReconciliationService.reconcile(removedDates,
                "xóa ngày lễ \"" + name + "\"");
        return ApiResponse.ok("Đã xóa ngày lễ " + name, "Xóa ngày lễ thành công"
                + (adjusted > 0 ? " — đã điều chỉnh " + adjusted + " đơn nghỉ đã duyệt" : ""));
    }

    @PostMapping(value = { "/admin/teams", "/admin/departments" })
    @Operation(summary = "Thêm mới nhóm / phòng ban (S41 / CORE-ORG-02)")
    public ApiResponse<OrgTreeNodeDto> createTeam(@RequestBody Map<String, Object> payload) {
        String name = payload.get("name") != null ? String.valueOf(payload.get("name")).trim() : null;
        if (name == null || name.isBlank()) {
            name = payload.get("departmentName") != null ? String.valueOf(payload.get("departmentName")).trim()
                    : "Nhóm mới";
        }

        UUID parentId = null;
        if (payload.get("parentId") != null && !String.valueOf(payload.get("parentId")).isBlank()) {
            try {
                parentId = UUID.fromString(String.valueOf(payload.get("parentId")).trim());
            } catch (Exception ignored) {
            }
        }

        UUID leaderId = null;
        String leaderInput = (String) (payload.get("leaderId") != null ? payload.get("leaderId")
                : payload.get("managerId"));
        if (leaderInput != null && !leaderInput.isBlank()) {
            User leader = findUserByIdOrCode(leaderInput);
            if ("INACTIVE".equalsIgnoreCase(leader.getStatus()) || "LOCKED".equalsIgnoreCase(leader.getStatus())) {
                throw new RuntimeException("Người được chọn làm trưởng nhóm (" + leader.getFullName() + ") đang không hoạt động hoặc bị khóa!");
            }
            leaderId = leader.getId();
        }

        boolean specialApproval = Boolean
                .parseBoolean(String.valueOf(payload.getOrDefault("isSpecialApproval", "false")));

        Team team = Team.builder()
                .name(name)
                .parentId(parentId)
                .leaderId(leaderId)
                .isSpecialApproval(specialApproval)
                .build();
        team.setCreatedAt(LocalDateTime.now());
        team.setUpdatedAt(LocalDateTime.now());
        team = teamRepository.save(team);

        // Ghi Audit Log
        AuditLog audit = AuditLog.builder()
                .action("CREATE_TEAM")
                .entityName("TEAM")
                .entityId(team.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "Admin")
                .userName(resolveActorName())
                .newValue("Tạo nhóm mới: " + team.getName()
                        + (parentId != null ? " (Nhóm cha: " + parentId + ")" : " (Nhóm gốc)"))
                .reason(payload.get("reason") != null ? String.valueOf(payload.get("reason")).trim()
                        : "Thiết lập cơ cấu phòng ban")
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        String leaderName = null;
        String leaderCode = null;
        if (leaderId != null) {
            User l = userRepository.findById(leaderId).orElse(null);
            if (l != null) {
                leaderName = l.getFullName();
                leaderCode = l.getEmployeeCode();
            }
        }

        String derivedCode = team.getName().replaceAll("[^a-zA-Z0-9]", "").toUpperCase();
        if (derivedCode.length() > 10)
            derivedCode = derivedCode.substring(0, 10);
        if (derivedCode.isBlank())
            derivedCode = "TEAM";

        OrgTreeNodeDto dto = OrgTreeNodeDto.builder()
                .id(team.getId().toString())
                .name(team.getName())
                .code(derivedCode)
                .parentId(parentId != null ? parentId.toString() : null)
                .leaderId(leaderId != null ? leaderId.toString() : null)
                .leaderName(leaderName)
                .leaderCode(leaderCode)
                .managerName(leaderName != null ? leaderName : "Chưa có trưởng nhóm")
                .hasLeader(leaderId != null)
                .memberCount(0)
                .totalMemberCount(0)
                .pendingRequestsCount(0)
                .totalPendingRequestsCount(0)
                .isSpecialApproval(specialApproval)
                .members(new ArrayList<>())
                .children(new ArrayList<>())
                .teams(new ArrayList<>())
                .build();

        return ApiResponse.ok(dto, "Tạo nhóm mới thành công");
    }

    @PutMapping(value = { "/admin/teams/{id}", "/admin/departments/{id}" })
    @Operation(summary = "Cập nhật thông tin nhóm / phòng ban (CORE-ORG-02)")
    public ApiResponse<OrgTreeNodeDto> updateTeam(@PathVariable String id, @RequestBody Map<String, Object> payload) {
        UUID teamId;
        try {
            teamId = UUID.fromString(id.trim());
        } catch (IllegalArgumentException e) {
            Team existing = teamRepository.findByName(id.trim())
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy nhóm: " + id));
            teamId = existing.getId();
        }

        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy nhóm: " + id));

        String oldName = team.getName();
        UUID oldLeaderId = team.getLeaderId();

        if (payload.get("name") != null && !String.valueOf(payload.get("name")).isBlank()) {
            team.setName(String.valueOf(payload.get("name")).trim());
        }
        if (payload.containsKey("parentId")) {
            String pStr = (String) payload.get("parentId");
            team.setParentId(pStr != null && !pStr.isBlank() ? UUID.fromString(pStr.trim()) : null);
        }

        int transferredCount = 0;
        if (payload.containsKey("leaderId") || payload.containsKey("managerId")) {
            String lInput = (String) (payload.get("leaderId") != null ? payload.get("leaderId")
                    : payload.get("managerId"));
            if (lInput != null && !lInput.isBlank()) {
                User newLeader = findUserByIdOrCode(lInput);
                if ("INACTIVE".equalsIgnoreCase(newLeader.getStatus()) || "LOCKED".equalsIgnoreCase(newLeader.getStatus())) {
                    throw new RuntimeException("Người được chọn làm trưởng nhóm (" + newLeader.getFullName() + ") đang không hoạt động hoặc bị khóa!");
                }
                team.setLeaderId(newLeader.getId());

                // Chuyển quản lý trực tiếp và các đơn chờ duyệt cho các thành viên trong nhóm
                List<User> members = userRepository.findByTeamId(team.getId());
                for (User m : members) {
                    if (m.getId().equals(newLeader.getId())) continue;
                    m.setManagerId(newLeader.getId());
                    userRepository.save(m);

                    List<RequestEntity> pending = requestRepository.findByUserIdAndStatus(m.getId(),
                            "PENDING_APPROVAL");
                    for (RequestEntity r : pending) {
                        r.setDecidedBy(newLeader.getId());
                        requestRepository.save(r);
                        transferredCount++;
                    }
                }
            } else {
                team.setLeaderId(null);
            }
        }

        team.setUpdatedAt(LocalDateTime.now());
        team = teamRepository.save(team);

        // Audit Log
        AuditLog audit = AuditLog.builder()
                .action("UPDATE_TEAM")
                .entityName("TEAM")
                .entityId(team.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "Admin")
                .userName(resolveActorName())
                .oldValue("Nhóm cũ: " + oldName + " (Leader: " + oldLeaderId + ")")
                .newValue("Nhóm mới: " + team.getName() + " (Leader: " + team.getLeaderId() + ")")
                .reason(payload.get("reason") != null ? String.valueOf(payload.get("reason")).trim() : "Cập nhật nhóm")
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        String leaderName = null;
        String leaderCode = null;
        if (team.getLeaderId() != null) {
            User l = userRepository.findById(team.getLeaderId()).orElse(null);
            if (l != null) {
                leaderName = l.getFullName();
                leaderCode = l.getEmployeeCode();
            }
        }

        OrgTreeNodeDto dto = OrgTreeNodeDto.builder()
                .id(team.getId().toString())
                .name(team.getName())
                .code(team.getName().replaceAll("[^a-zA-Z0-9]", "").toUpperCase())
                .parentId(team.getParentId() != null ? team.getParentId().toString() : null)
                .leaderId(team.getLeaderId() != null ? team.getLeaderId().toString() : null)
                .leaderName(leaderName)
                .leaderCode(leaderCode)
                .managerName(leaderName != null ? leaderName : "Chưa có trưởng nhóm")
                .hasLeader(team.getLeaderId() != null)
                .memberCount(userRepository.findByTeamId(team.getId()).size())
                .isSpecialApproval(Boolean.TRUE.equals(team.getIsSpecialApproval()))
                .build();

        return ApiResponse.ok(dto,
                "Cập nhật nhóm thành công. Đã chuyển " + transferredCount + " đơn chờ sang trưởng nhóm mới.");
    }

    @PostMapping(value = { "/admin/teams/{id}/change-leader", "/admin/teams/{id}/leader" })
    @Operation(summary = "Đổi trưởng nhóm — bắt buộc lý do, chuyển giao toàn bộ đơn chờ duyệt")
    public ApiResponse<Map<String, Object>> changeTeamLeader(
            @PathVariable String id,
            @RequestBody Map<String, String> body) {
        String reason = body.get("reason");
        if (reason == null || reason.trim().isBlank()) {
            throw new RuntimeException("Lý do đổi trưởng nhóm là bắt buộc");
        }
        String newLeaderIdStr = body.get("newLeaderId");
        if (newLeaderIdStr == null || newLeaderIdStr.trim().isBlank()) {
            throw new RuntimeException("Vui lòng chọn trưởng nhóm mới");
        }

        UUID teamId;
        try {
            teamId = UUID.fromString(id.trim());
        } catch (IllegalArgumentException e) {
            Team existing = teamRepository.findByName(id.trim())
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy nhóm: " + id));
            teamId = existing.getId();
        }

        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy nhóm: " + id));

        User newLeader = findUserByIdOrCode(newLeaderIdStr);
        if ("INACTIVE".equalsIgnoreCase(newLeader.getStatus()) || "LOCKED".equalsIgnoreCase(newLeader.getStatus())) {
            throw new RuntimeException("Người được chọn làm trưởng nhóm (" + newLeader.getFullName() + ") đang không hoạt động hoặc bị khóa!");
        }

        String oldLeaderName = "Chưa có";
        if (team.getLeaderId() != null) {
            User oldL = userRepository.findById(team.getLeaderId()).orElse(null);
            if (oldL != null)
                oldLeaderName = oldL.getFullName() + " (" + oldL.getEmployeeCode() + ")";
        }

        team.setLeaderId(newLeader.getId());
        team.setUpdatedAt(LocalDateTime.now());
        teamRepository.save(team);

        // Chuyển đơn chờ duyệt của các thành viên trong nhóm sang trưởng nhóm mới
        List<User> members = userRepository.findByTeamId(team.getId());
        int transferredCount = 0;
        for (User m : members) {
            if (m.getId().equals(newLeader.getId())) continue;
            m.setManagerId(newLeader.getId());
            userRepository.save(m);

            List<RequestEntity> pending = requestRepository.findByUserIdAndStatus(m.getId(), "PENDING_APPROVAL");
            for (RequestEntity r : pending) {
                r.setDecidedBy(newLeader.getId());
                requestRepository.save(r);
                transferredCount++;
            }
        }

        // Bắn thông báo bổ nhiệm cho Trưởng nhóm mới và các thành viên
        try {
            notificationDispatcher.dispatch(
                    "MANAGER_REASSIGNED",
                    newLeader.getId(),
                    "Bổ nhiệm Trưởng nhóm mới",
                    "Bạn đã được bổ nhiệm làm Trưởng nhóm " + team.getName() + ". Đã tiếp nhận " + transferredCount + " đơn chờ duyệt từ các thành viên.",
                    "TEAM",
                    "HIGH",
                    "/attendance/approvals",
                    "team-leader-new:" + team.getId() + ":" + System.currentTimeMillis()
            );

            for (User m : members) {
                if (!m.getId().equals(newLeader.getId())) {
                    notificationDispatcher.dispatch(
                            "MANAGER_REASSIGNED",
                            m.getId(),
                            "Thay đổi Trưởng nhóm " + team.getName(),
                            "Nhóm " + team.getName() + " đã có trưởng nhóm mới: "
                                    + newLeader.getFullName() + " (" + newLeader.getEmployeeCode() + "). Các đơn chờ duyệt đã được chuyển giao tự động.",
                            "TEAM",
                            "MEDIUM",
                            "/org/tree",
                            "team-leader-changed:" + team.getId() + ":" + m.getId() + ":" + System.currentTimeMillis()
                    );
                }
            }
        } catch (Exception ignored) {}

        // Ghi Audit Log
        AuditLog audit = AuditLog.builder()
                .action("CHANGE_TEAM_LEADER")
                .entityName("TEAM")
                .entityId(team.getId().toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "Admin")
                .userName(resolveActorName())
                .oldValue("Trưởng nhóm cũ: " + oldLeaderName)
                .newValue("Trưởng nhóm mới: " + newLeader.getFullName() + " (" + newLeader.getEmployeeCode() + ")")
                .reason(reason.trim())
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        Map<String, Object> resp = new HashMap<>();
        resp.put("teamId", team.getId().toString());
        resp.put("teamName", team.getName());
        resp.put("newLeaderId", newLeader.getId().toString());
        resp.put("newLeaderName", newLeader.getFullName());
        resp.put("newLeaderCode", newLeader.getEmployeeCode());
        resp.put("transferredRequestsCount", transferredCount);
        resp.put("reason", reason.trim());

        return ApiResponse.ok(resp,
                "Đổi trưởng nhóm thành công! Đã chuyển " + transferredCount + " đơn chờ sang trưởng nhóm mới.");
    }

    @DeleteMapping(value = { "/admin/teams/{id}", "/admin/departments/{id}" })
    @Operation(summary = "Xóa nhóm / phòng ban — bắt buộc chỉ định nhóm nhận nhân sự nếu còn thành viên")
    @Transactional
    public ApiResponse<Map<String, Object>> deleteTeam(
            @PathVariable String id,
            @RequestParam(value = "transferToTeamId", required = false) String transferToTeamId,
            @RequestParam(value = "reason", required = false) String reason) {
        UUID teamId = UUID.fromString(id.trim());
        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy nhóm: " + id));

        List<Team> childTeams = teamRepository.findByParentId(teamId);
        if (!childTeams.isEmpty()) {
            throw new RuntimeException("Không thể xóa nhóm đang có nhóm con trực thuộc (" + childTeams.size()
                    + " nhóm con). Hãy xử lý các nhóm con trước.");
        }

        List<User> members = userRepository.findByTeamId(teamId);
        Team transferTeam = null;
        if (!members.isEmpty()) {
            if (transferToTeamId == null || transferToTeamId.isBlank()) {
                throw new RuntimeException("Nhóm đang có " + members.size()
                        + " nhân sự. Vui lòng chỉ định nhóm nhận nhân sự trước khi xóa.");
            }
            UUID targetId;
            try {
                targetId = UUID.fromString(transferToTeamId.trim());
            } catch (Exception ex) {
                throw new RuntimeException("Nhóm nhận nhân sự không hợp lệ.");
            }
            if (targetId.equals(teamId)) {
                throw new RuntimeException("Không thể chuyển nhân sự sang chính nhóm đang xóa.");
            }
            transferTeam = teamRepository.findById(targetId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy nhóm nhận nhân sự: " + transferToTeamId));

            for (User member : members) {
                member.setTeamId(transferTeam.getId());
            }
            userRepository.saveAll(members);
        }

        String teamName = team.getName();
        int transferred = members.size();
        String targetName = transferTeam != null ? transferTeam.getName() : null;
        String targetIdStr = transferTeam != null ? transferTeam.getId().toString() : null;

        teamRepository.delete(team);

        AuditLog audit = AuditLog.builder()
                .action("DELETE_TEAM")
                .entityName("TEAM")
                .entityId(teamId.toString())
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : "Admin")
                .userName(resolveActorName())
                .oldValue("Nhóm: " + teamName + (transferred > 0 ? " (" + transferred + " nhân sự)" : " (rỗng)"))
                .newValue(transferred > 0
                        ? "Đã xóa nhóm — chuyển " + transferred + " nhân sự sang \"" + targetName + "\""
                        : "Đã xóa nhóm rỗng")
                .reason(reason != null && !reason.isBlank() ? reason.trim() : "Xóa nhóm không còn sử dụng")
                .ipAddress("127.0.0.1")
                .build();
        auditLogRepository.save(audit);

        Map<String, Object> resp = new HashMap<>();
        resp.put("teamId", teamId.toString());
        resp.put("teamName", teamName);
        resp.put("transferredCount", transferred);
        resp.put("targetTeamId", targetIdStr);
        resp.put("targetTeamName", targetName);

        String message = transferred > 0
                ? "Đã xóa nhóm \"" + teamName + "\" và chuyển " + transferred + " nhân sự sang \"" + targetName + "\""
                : "Đã xóa nhóm \"" + teamName + "\"";
        return ApiResponse.ok(resp, message);
    }

    @PostMapping("/admin/leave-adjust")
    @Operation(summary = "Điều chỉnh số dư phép năm nhân sự (ATT-LEAVE-05)")
    public ApiResponse<Boolean> adjustLeave(@RequestBody(required = false) Map<String, Object> payload) {
        return ApiResponse.ok(true, "Điều chỉnh ngày phép thành công");
    }

    private String unaccent(String text) {
        if (text == null)
            return "";
        String normalized = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace("đ", "d").replace("Đ", "D")
                .toLowerCase().trim();
    }

    /** Khớp mờ: chuỗi con, bỏ khoảng trắng (chamcong ≈ chấm công), hoặc đủ từ không cần đúng thứ tự. */
    private boolean fuzzyMatch(String unaccentedText, String cleanQuery) {
        if (cleanQuery == null || cleanQuery.isEmpty())
            return true;
        String text = unaccentedText == null ? "" : unaccentedText;
        if (text.contains(cleanQuery))
            return true;
        String compactQuery = cleanQuery.replaceAll("\\s+", "");
        if (!compactQuery.isEmpty() && text.replaceAll("\\s+", "").contains(compactQuery))
            return true;
        String[] tokens = cleanQuery.split("\\s+");
        if (tokens.length > 1) {
            boolean all = true;
            for (String token : tokens) {
                if (!token.isEmpty() && !text.contains(token)) {
                    all = false;
                    break;
                }
            }
            if (all)
                return true;
        }
        return false;
    }

    private static boolean isHrOnlyUrl(String url) {
        if (url == null)
            return false;
        return url.startsWith("/attendance/leave-ledger")
                || url.startsWith("/attendance/leave-table")
                || url.startsWith("/attendance/disputes")
                || url.equals("/attendance/rules")
                || url.startsWith("/admin/employees")
                || url.startsWith("/admin/users")
                || url.equals("/admin/shifts")
                || url.equals("/admin/rules")
                || url.equals("/admin/leave-types")
                || url.equals("/admin/devices")
                || url.equals("/admin/audit-logs")
                || url.equals("/okr/cycles")
                || url.equals("/okr/summary-report");
    }

    @GetMapping("/search/quick")
    @Operation(summary = "Tìm kiếm nhanh Command Palette Ctrl+K (CORE-CMD-01)")
    public ApiResponse<List<Map<String, String>>> quickSearch(@RequestParam(defaultValue = "") String q) {
        String cleanQ = unaccent(q);
        String currentRole = CurrentUser.role();
        UUID currentUserId = CurrentUser.userId();
        boolean isHr = CurrentUser.isHr();
        // Phạm vi quản lý suy ra từ CÂY QUẢN LÝ (có cấp dưới trực tiếp hoặc dẫn nhóm),
        // không đọc `role` — để một HR vừa là trưởng phòng vẫn tìm được người trong nhóm mình.
        boolean isManager = currentUserId != null && managerScopeService.isManagerScope(currentUserId);

        // Find allowed team members if Manager
        Set<UUID> managerAllowedUserIds = new HashSet<>();
        if (isManager && currentUserId != null) {
            managerAllowedUserIds.add(currentUserId);
            // Cấp dưới trực tiếp (có thể khác nhóm với nhóm mình dẫn)
            managerAllowedUserIds.addAll(managerScopeService.directReportIds(currentUserId));
            // Thành viên các nhóm mình dẫn
            Set<UUID> teamIds = new HashSet<>(managerScopeService.ledTeamIds(currentUserId));
            userRepository.findAll().stream()
                    .filter(u -> u.getTeamId() != null && teamIds.contains(u.getTeamId()))
                    .forEach(u -> managerAllowedUserIds.add(u.getId()));
        }

        List<Map<String, String>> results = new ArrayList<>();

        // If query is empty, return top default quick items
        if (cleanQ.isEmpty()) {
            results.add(Map.of("title", "Chấm công khuôn mặt", "subtitle", "Thao tác nhanh", "kind", "action", "url",
                    "/attendance/checkin"));
            results.add(Map.of("title", "Bảng công tổng hợp", "subtitle", "Bảng công 53 cột", "kind", "page", "url",
                    "/attendance/timesheet"));
            results.add(Map.of("title", "Tự đánh giá OKR cuối năm", "subtitle", "OKR", "kind", "page", "url",
                    "/okr/my-okr?section=assessment"));
            results.add(Map.of("title", "Quy định Đi muộn, về sớm", "subtitle", "Chính sách · 2 lần/tháng", "kind",
                    "rule", "url", "/admin/policy-doc"));
            results.add(Map.of("title", "Quy định Phép tồn & chuyển phép", "subtitle", "Chính sách · Mốc bảo lưu và hết hạn", "kind",
                    "rule", "url", "/admin/policy-doc"));
            return ApiResponse.ok(results, "Tìm kiếm nhanh thành công");
        }

        // 1. Search Rules & Policies
        List<Map<String, String>> ruleCatalog = List.of(
                Map.of("title", "Quy định Đi muộn, về sớm", "keywords", "dieu di muon muon som 60 phut 2 lan", "url",
                        "/admin/policy-doc", "sub", "Chính sách · Quota 2 lần/tháng, tối đa 60 phút"),
                Map.of("title", "Quy định Phép tồn & chuyển phép năm", "keywords",
                        "phep phep ton nghi phep phep nam bao luu het han", "url", "/admin/policy-doc", "sub",
                        "Chính sách · Mốc bảo lưu và hết hạn phép tồn"),
                Map.of("title", "Quy định Làm việc từ xa (WFH)", "keywords", "wfh lam viec tu xa online bao cao", "url",
                        "/admin/policy-doc", "sub", "Chính sách · Tối đa 2 ngày/tuần, báo cáo cuối ngày"),
                Map.of("title", "Quy định Bổ sung chấm công quên quét", "keywords",
                        "bo sung quen cham cong check in check out", "url", "/attendance/requests", "sub",
                        "Chính sách · Hạn nộp trong vòng 3 ngày làm việc"),
                Map.of("title", "Cấu hình 18 quy định (Rule Engine)", "keywords",
                        "cau hinh rule engine 18 quy dinh tham so", "url", "/admin/rules", "sub",
                        "Quản trị hệ thống · S16/S17"));

        for (Map<String, String> rc : ruleCatalog) {
            if (!isHr && isHrOnlyUrl(rc.get("url")))
                continue;
            String keywords = unaccent(rc.get("keywords") + " " + rc.get("title"));
            if (fuzzyMatch(keywords, cleanQ)) {
                results.add(Map.of(
                        "title", rc.get("title"),
                        "subtitle", rc.get("sub"),
                        "kind", "rule",
                        "url", rc.get("url")));
            }
        }

        // Search dynamic rules from DB — chỉ HR/Admin được xem cấu hình.
        try {
            if (isHr) {
                for (Rule r : ruleRepository.findAll()) {
                    String rText = unaccent(r.getName() + " " + r.getRuleKey() + " " + r.getDescription());
                    if (fuzzyMatch(rText, cleanQ)) {
                        results.add(Map.of(
                                "title", "Quy tắc: " + r.getName(),
                                "subtitle", "Tham số hệ thống · Key: " + r.getRuleKey(),
                                "kind", "rule",
                                "url", "/admin/rules"));
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Search Users (Scoped strictly by role!)
        try {
            List<User> allUsers = userRepository.findAll();
            for (User u : allUsers) {
                // Scoping check:
                if (!isHr) {
                    if (isManager) {
                        if (!managerAllowedUserIds.contains(u.getId()))
                            continue; // Manager CANNOT see outside their team!
                    } else {
                        // Employee only sees self
                        if (currentUserId != null && !currentUserId.equals(u.getId()))
                            continue;
                    }
                }

                String uText = unaccent(
                        u.getFullName() + " " + u.getEmployeeCode() + " " + (u.getEmail() != null ? u.getEmail() : ""));
                if (fuzzyMatch(uText, cleanQ)) {
                    // HR xem hồ sơ đầy đủ; Manager xem sơ đồ tổ chức; Employee về hồ sơ cá nhân.
                    String userUrl = isHr
                            ? "/admin/employees?search=" + u.getEmployeeCode()
                            : isManager
                                    ? "/admin/org-tree?search=" + u.getEmployeeCode()
                                    : "/account/profile";
                    results.add(Map.of(
                            "title", u.getFullName() + " (" + u.getEmployeeCode() + ")",
                            "subtitle",
                            "Nhân sự · " + (u.getPositionName() != null ? u.getPositionName() : u.getRole()),
                            "kind", "user",
                            "url", userUrl));
                }
            }
        } catch (Exception ignored) {
        }

        // 3. Search Common Screens / Pages
        List<Map<String, String>> screens = List.of(
                Map.of("title", "Cần làm (Todo Inbox)", "keywords", "can lam todo inbox viec can lam s02", "url",
                        "/todo", "sub", "Điều hướng · Trang mặc định sau đăng nhập"),
                Map.of("title", "Chấm công khuôn mặt", "keywords",
                        "cham cong check in check out khuôn mat face mobile camera s05", "url", "/attendance/checkin",
                        "sub", "Thao tác nhanh · Camera nhận diện 3 góc"),
                Map.of("title", "Bảng công tổng hợp 53 cột", "keywords",
                        "bang cong timesheet thang 11 thang 12 luong chot cong s15", "url", "/attendance/timesheet",
                        "sub", "Chấm công & Chốt lương"),
                Map.of("title", "Tạo đơn xin nghỉ phép / WFH / Đi muộn", "keywords",
                        "tao don xin nghi don tu wfh nghi phep di muon bo sung cong s08", "url", "/attendance/requests",
                        "sub", "Đơn từ cá nhân"),
                Map.of("title", "Hộp thư phê duyệt cấp dưới", "keywords", "duyet don phe duyet approval approvals s12",
                        "url", "/attendance/approvals", "sub", "Quản lý duyệt đơn"),
                Map.of("title", "Dashboard OKR cá nhân", "keywords", "okr dashboard muc tieu kr s20", "url",
                        "/okr/dashboard", "sub", "Phân hệ OKR"),
                Map.of("title", "Tự đánh giá OKR cuối năm", "keywords",
                        "okr assessment danh gia form 4 box business people s23", "url", "/okr/my-okr?section=assessment", "sub",
                        "Đánh giá hiệu suất"),
                Map.of("title", "Sơ đồ tổ chức phòng ban (Org Tree)", "keywords",
                        "so do to chuc org tree phong ban cay nhom long nhau s41", "url", "/admin/org-tree", "sub",
                        "Quản trị cơ cấu"),
                Map.of("title", "Nhật ký kiểm toán (Audit Logs)", "keywords",
                        "audit log nhat ky kiem toan lich su thay doi s35", "url", "/admin/audit-logs", "sub",
                        "Nhật ký append-only"),
                Map.of("title", "Tùy chỉnh thông báo", "keywords",
                        "thong bao tuy chinh cai dat quiet hours gio yen lang s36", "url", "/notifications/preferences",
                        "sub", "Cài đặt cá nhân"));

        for (Map<String, String> s : screens) {
            if (!isHr && isHrOnlyUrl(s.get("url")))
                continue;
            String keywords = unaccent(s.get("keywords") + " " + s.get("title"));
            if (fuzzyMatch(keywords, cleanQ)) {
                results.add(Map.of(
                        "title", s.get("title"),
                        "subtitle", s.get("sub"),
                        "kind", "page",
                        "url", s.get("url")));
            }
        }

        // Limit to top 15 results
        if (results.size() > 15) {
            results = results.subList(0, 15);
        }

        return ApiResponse.ok(results, "Tìm kiếm nhanh thành công");
    }

    @GetMapping("/search/actions")
    @Operation(summary = "Hành động nhanh từ Command Palette (CORE-CMD-02)")
    public ApiResponse<List<Map<String, String>>> quickActions() {
        String role = CurrentUser.role();
        boolean isHr = CurrentUser.isHr();
        // Phạm vi quản lý suy ra từ cây quản lý, không đọc `role` — HR vừa là trưởng phòng
        // vẫn phải có hành động duyệt đơn / xem lịch nhóm của nhóm mình.
        UUID currentUserId = CurrentUser.userId();
        boolean isManager = currentUserId != null && managerScopeService.isManagerScope(currentUserId);

        List<Map<String, String>> actions = new ArrayList<>();
        actions.add(Map.of("action", "CHECK_IN", "label", "Chấm công vào/ra ngay", "url", "/attendance/checkin"));
        actions.add(Map.of("action", "SUBMIT_LEAVE", "label", "Tạo đơn xin nghỉ phép", "url",
                "/attendance/requests"));
        actions.add(Map.of("action", "SUBMIT_WFH", "label", "Tạo đơn làm việc từ xa (WFH)", "url",
                "/attendance/requests"));
        actions.add(Map.of("action", "CHANGE_PASSWORD", "label", "Đổi mật khẩu", "url", "/account/profile"));
        actions.add(Map.of("action", "CHECKIN_OKR", "label", "Check-in tiến độ Key Results OKR", "url", "/okr/my-okr"));
        actions.add(Map.of("action", "VIEW_MY_TIMESHEET", "label", "Xem bảng công của tôi", "url",
                "/attendance/my-timesheet"));

        if (isManager || isHr) {
            actions.add(Map.of("action", "APPROVE_REQUESTS", "label", "Duyệt nhanh đơn từ cấp dưới", "url",
                    "/attendance/approvals"));
            actions.add(Map.of("action", "TEAM_SCHEDULE", "label", "Xem lịch làm việc nhóm", "url",
                    "/attendance/team-schedule"));
        }

        if (isHr) {
            actions.add(
                    Map.of("action", "CONFIG_RULES", "label", "Cấu hình quy định Rule Engine", "url", "/admin/rules"));
            actions.add(Map.of("action", "VIEW_AUDIT_LOGS", "label", "Xem nhật ký thay đổi hệ thống", "url",
                    "/admin/audit-logs"));
        }

        return ApiResponse.ok(actions, "Lấy danh mục hành động nhanh thành công");
    }

    @GetMapping("/notifications")
    @Operation(summary = "Danh sách thông báo phân trang + lọc phía server (CORE-NOTIF-01)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Integer limit,
            @RequestParam(defaultValue = "false") boolean unread,
            @RequestParam(required = false) String eventKey,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q) {
        UUID uid = CurrentUser.userId();
        int pageSize = size != null ? size : (limit != null ? limit : 50);
        pageSize = Math.max(1, Math.min(100, pageSize));
        int safePage = Math.max(0, page);
        long unreadCount = uid == null ? 0 : notificationRepository.countUnread(uid);

        Page<Notification> dbPage = Page.empty(PageRequest.of(safePage, pageSize));
        if (uid != null) {
            String normalizedKey = eventKey == null || eventKey.isBlank() ? null : eventKey.trim();
            String normalizedQ = q == null || q.isBlank() ? null : q.trim();
            // Lọc theo nhóm sự kiện: đổi nhóm → tập event key; nhóm lạ → không khớp gì.
            boolean filterByCategory = category != null && !category.isBlank();
            List<String> categoryKeys = filterByCategory
                    ? com.act.pulse.modules.notification.service.NotificationEventCatalog
                            .keysInCategory(category.trim())
                    : List.of();
            List<String> legacyTypes = filterByCategory
                    ? com.act.pulse.modules.notification.service.NotificationEventCatalog
                            .legacyTypesInCategory(category.trim())
                    : List.of();
            dbPage = notificationRepository.search(
                    uid, unread, normalizedKey, filterByCategory, categoryKeys, legacyTypes, normalizedQ,
                    PageRequest.of(safePage, pageSize, Sort.by(Sort.Direction.DESC, "createdAt")));
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Notification entity : dbPage.getContent()) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", entity.getId().toString());
            map.put("title", entity.getTitle());
            map.put("message", entity.getContent());
            map.put("content", entity.getContent());
            map.put("type", entity.getType());
            map.put("eventKey", entity.getEventKey());
            var eventDef = entity.getEventKey() == null ? null
                    : com.act.pulse.modules.notification.service.NotificationEventCatalog
                            .get(entity.getEventKey());
            map.put("category", eventDef != null ? eventDef.category()
                    : com.act.pulse.modules.notification.service.NotificationEventCatalog
                            .categoryForType(entity.getType()));
            map.put("priority", entity.getPriority());
            map.put("level", "HIGH".equalsIgnoreCase(entity.getPriority()) ? "urgent"
                    : "MEDIUM".equalsIgnoreCase(entity.getPriority()) ? "warning" : "info");
            map.put("actionUrl", entity.getActionUrl());
            map.put("read", Boolean.TRUE.equals(entity.getIsRead()));
            map.put("isRead", Boolean.TRUE.equals(entity.getIsRead()));
            map.put("timestamp", entity.getCreatedAt() != null ? entity.getCreatedAt().toString() : "Vừa xong");
            map.put("createdAt", entity.getCreatedAt() != null ? entity.getCreatedAt().toString() : "");
            result.add(map);
        }

        // Giữ nguyên `data` là mảng để client cũ không vỡ; metadata nằm ở header.
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Total-Count", String.valueOf(dbPage.getTotalElements()));
        headers.add("X-Unread-Count", String.valueOf(unreadCount));
        headers.add("X-Page", String.valueOf(safePage));
        headers.add("X-Page-Size", String.valueOf(pageSize));
        headers.add("X-Has-More", String.valueOf(dbPage.hasNext()));
        return ResponseEntity.ok().headers(headers)
                .body(ApiResponse.ok(result, "Lấy thông báo thành công"));
    }

    @GetMapping("/notifications/unread-count")
    @Operation(summary = "Số thông báo chưa đọc (badge) — không tải cả hộp thư")
    public ApiResponse<Map<String, Object>> unreadNotificationCount() {
        UUID uid = CurrentUser.userId();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", uid == null ? 0 : notificationRepository.countUnread(uid));
        return ApiResponse.ok(out, "Số thông báo chưa đọc");
    }

    @PutMapping("/notifications/{id}/read")
    @Operation(summary = "Đánh dấu thông báo đã đọc (CORE-NOTIF-01)")
    public ApiResponse<Boolean> markNotificationRead(@PathVariable String id) {
        try {
            UUID uid = UUID.fromString(id);
            Optional<Notification> notifOpt = notificationRepository.findById(uid);
            if (notifOpt.isPresent()) {
                Notification notif = notifOpt.get();
                // Chỉ đánh dấu được thông báo của chính mình.
                UUID currentUid = CurrentUser.userId();
                if (currentUid != null && !currentUid.equals(notif.getUserId()) && !CurrentUser.isHr()) {
                    return ApiResponse.ok(false, "Không có quyền đánh dấu thông báo của người khác");
                }
                notif.setIsRead(true);
                notificationRepository.save(notif);
                return ApiResponse.ok(true, "Đã đánh dấu thông báo " + id + " đã đọc");
            }
        } catch (Exception ignored) {
        }
        return ApiResponse.ok(true, "Đã cập nhật trạng thái");
    }

    @PutMapping("/notifications/mark-all-read")
    @Operation(summary = "Đánh dấu tất cả thông báo đã đọc (CORE-NOTIF-02)")
    @Transactional
    public ApiResponse<Boolean> markAllNotificationsRead() {
        UUID currentUid = CurrentUser.userId();
        // Chỉ đánh dấu hộp thư của chính mình — không bao giờ quét toàn hệ thống.
        if (currentUid != null) {
            notificationRepository.markAllRead(currentUid);
        }
        return ApiResponse.ok(true, "Đã đánh dấu tất cả thông báo đã đọc");
    }

    @PostMapping("/notifications")
    @Operation(summary = "Thêm thông báo mới vào Database")
    public ApiResponse<Notification> createNotification(@RequestBody Map<String, Object> body) {
        UUID uid = CurrentUser.userId();
        if (uid == null) {
            // Không ghi vào user ngẫu nhiên — yêu cầu đăng nhập.
            return ApiResponse.error("Vui lòng đăng nhập để tạo thông báo.");
        }
        String eventKey = (String) body.getOrDefault("eventKey", "MANUAL");
        Notification entity = Notification.builder()
                .userId(uid)
                .title((String) body.getOrDefault("title", "Thông báo mới"))
                .content((String) body.getOrDefault("content", "Nội dung thông báo mới"))
                .type((String) body.getOrDefault("type", "ATTENDANCE"))
                .eventKey(eventKey)
                .priority((String) body.getOrDefault("priority", "MEDIUM"))
                .actionUrl((String) body.getOrDefault("actionUrl", "/todo"))
                .isRead(false)
                .build();
        return ApiResponse.ok(notificationRepository.save(entity), "Đã thêm thông báo thành công");
    }

    @DeleteMapping("/notifications/{id}")
    @Operation(summary = "Xóa thông báo khỏi Database")
    public ApiResponse<Boolean> deleteNotification(@PathVariable String id) {
        try {
            UUID uid = UUID.fromString(id);
            // Chỉ xóa được thông báo của chính mình (HR được xóa tất cả).
            notificationRepository.findById(uid).ifPresent(notif -> {
                UUID currentUid = CurrentUser.userId();
                if (currentUid != null && !currentUid.equals(notif.getUserId()) && !CurrentUser.isHr()) {
                    throw new IllegalArgumentException("Không có quyền xóa thông báo của người khác");
                }
                notificationRepository.delete(notif);
            });
        } catch (IllegalArgumentException ex) {
            return ApiResponse.error(ex.getMessage());
        } catch (Exception ignored) {
        }
        return ApiResponse.ok(true, "Đã xóa thông báo");
    }

    @GetMapping("/admin/shifts")
    @Operation(summary = "Danh sách ca làm việc (S26) — ca chuẩn đầu bảng, ca ngoại lệ xếp theo ưu tiên tăng dần")
    public ApiResponse<List<Shift>> getShifts() {
        List<Shift> data = shiftRepository.findAll().stream()
                .sorted(Comparator
                        .comparing((Shift s) -> shiftResolver.isStandard(s) ? 0 : 1)
                        .thenComparing(s -> shiftResolver.isStandard(s) || s.getPriority() == null ? 0 : s.getPriority())
                        .thenComparing(Shift::getCode))
                .toList();
        return ApiResponse.ok(data, "Lấy danh sách ca làm việc thành công");
    }

    @PostMapping("/admin/shifts")
    @Operation(summary = "Thêm ca làm việc / ca linh hoạt — ca mới nằm cuối danh sách (ưu tiên cao nhất)")
    public ApiResponse<Shift> createShift(@RequestBody Shift shift) {
        if (shift.getCode() == null || shift.getCode().isBlank())
            throw new RuntimeException("Thiếu mã ca");
        if (shiftRepository.findByCode(shift.getCode()).isPresent())
            throw new RuntimeException("Mã ca đã tồn tại");
        int maxPriority = shiftRepository.findAll().stream()
                .filter(s -> !shiftResolver.isStandard(s))
                .mapToInt(s -> s.getPriority() == null ? 0 : s.getPriority())
                .max().orElse(0);
        shift.setPriority(maxPriority + 1);
        if (shift.getIsActive() == null) shift.setIsActive(true);
        shift.setIsException(true);
        assertHasTarget(shift);
        return ApiResponse.ok(shiftRepository.save(shift), "Đã thêm ca làm việc");
    }

    /** Ca ngoại lệ phải có ít nhất một phạm vi áp dụng — nếu không sẽ không bao giờ khớp ai. */
    private void assertHasTarget(Shift shift) {
        if (shiftResolver.isStandard(shift)) return;
        boolean any = java.util.stream.Stream.of(shift.getTargetGroup(), shift.getTargetPosition(), shift.getTargetEmployees())
                .anyMatch(v -> v != null && !v.isBlank());
        if (!any) {
            throw new RuntimeException("Ca ngoại lệ phải chọn ít nhất một nhóm, chức danh hoặc nhân viên áp dụng");
        }
    }

    @PutMapping("/admin/shifts/{code}")
    @Operation(summary = "Sửa ca làm việc / bật-tắt ca ngoại lệ (ca chuẩn luôn bật)")
    public ApiResponse<Shift> updateShift(@PathVariable String code, @RequestBody Shift payload) {
        Shift shift = shiftRepository.findByCode(code)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy ca: " + code));
        payload.setId(shift.getId());
        payload.setCode(shift.getCode());
        payload.setUpdatedAt(LocalDateTime.now());
        if (payload.getPriority() == null) payload.setPriority(shift.getPriority());
        if (payload.getTargetGroup() == null) payload.setTargetGroup(shift.getTargetGroup());
        if (payload.getTargetPosition() == null) payload.setTargetPosition(shift.getTargetPosition());
        if (payload.getTargetEmployees() == null) payload.setTargetEmployees(shift.getTargetEmployees());
        if (payload.getExcludeEmployees() == null) payload.setExcludeEmployees(shift.getExcludeEmployees());
        if (payload.getIsActive() == null) payload.setIsActive(shift.getIsActive());
        // Ca chuẩn là base toàn công ty: luôn bật, không ngoại lệ, không target/loại trừ.
        if (shiftResolver.isStandard(shift)) {
            payload.setIsActive(true);
            payload.setIsException(false);
            payload.setTargetGroup(null);
            payload.setTargetPosition(null);
            payload.setTargetEmployees(null);
            payload.setExcludeEmployees(null);
        } else {
            assertHasTarget(payload);
        }
        return ApiResponse.ok(shiftRepository.save(payload), "Đã cập nhật ca làm việc");
    }

    @DeleteMapping("/admin/shifts/{code}")
    @Operation(summary = "Xóa ca ngoại lệ — nhân sự đang dùng ca được đưa về ca chuẩn")
    public ApiResponse<Map<String, Object>> deleteShift(@PathVariable String code) {
        Shift shift = shiftRepository.findByCode(code)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy ca: " + code));
        if (shiftResolver.isStandard(shift)) {
            throw new RuntimeException("Ca chuẩn là ca mặc định toàn công ty — không thể xóa. "
                    + "Chỉ có thể sửa khung giờ.");
        }
        UUID standardId = shiftResolver.standardShiftId();
        int moved = 0;
        for (User user : userRepository.findAll()) {
            if (shift.getId().equals(user.getShiftId())) {
                user.setShiftId(standardId);
                userRepository.save(user);
                moved++;
            }
        }
        // Log đã ghi ca này sẽ mất tham chiếu (không chặn xóa vì lịch sử chấm công)…
        attendanceLogRepository.clearShiftReference(shift.getId());
        shiftRepository.delete(shift);
        return ApiResponse.ok(Map.of("moved", moved, "shiftCode", code),
                "Đã xóa ca — " + moved + " nhân sự trở về ca chuẩn");
    }

    @PutMapping("/admin/shifts/order")
    @Operation(summary = "Sắp xếp lại thứ tự ca — ca ở cuối danh sách có ưu tiên ghi đè cao nhất")
    public ApiResponse<List<Shift>> reorderShifts(@RequestBody Map<String, Object> body) {
        Object raw = body == null ? null : body.get("codes");
        List<String> codes = raw instanceof List<?> list
                ? list.stream().map(String::valueOf).toList()
                : List.of();
        if (codes.isEmpty()) throw new RuntimeException("Thiếu danh sách mã ca cần sắp xếp");
        Map<String, Shift> byCode = shiftRepository.findAll().stream()
                .filter(s -> !shiftResolver.isStandard(s))
                .collect(Collectors.toMap(Shift::getCode, s -> s, (a, b) -> a, LinkedHashMap::new));
        Set<String> seen = new HashSet<>();
        int priority = 1;
        for (String code : codes) {
            Shift shift = byCode.get(code);
            if (shift == null || !seen.add(code)) continue;
            shift.setPriority(priority++);
            shift.setUpdatedAt(LocalDateTime.now());
            shiftRepository.save(shift);
        }
        // Ca không có trong danh sách gửi lên: giữ thứ tự cũ, xếp sau cùng.
        List<Shift> remaining = byCode.values().stream()
                .filter(s -> !seen.contains(s.getCode()))
                .sorted(Comparator.comparing(s -> s.getPriority() == null ? Integer.MAX_VALUE : s.getPriority()))
                .toList();
        for (Shift s : remaining) {
            s.setPriority(priority++);
            s.setUpdatedAt(LocalDateTime.now());
            shiftRepository.save(s);
        }
        return getShifts();
    }

    @PostMapping("/admin/shifts/{code}/assign")
    @Operation(summary = "Áp ca theo cấu hình nhóm/chức danh/nhân viên — chỉ nhân sự mà ca này thắng theo thứ tự ưu tiên")
    public ApiResponse<Map<String, Object>> assignShift(@PathVariable String code) {
        Shift shift = shiftRepository.findByCode(code)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy ca: " + code));
        if (shiftResolver.isStandard(shift)) {
            throw new RuntimeException("Ca chuẩn đã áp dụng mặc định cho toàn công ty — không cần áp ca. "
                    + "Dùng \"Bỏ áp ca\" trên ca ngoại lệ để đưa nhân sự về ca chuẩn.");
        }
        int assigned = 0;
        for (User user : userRepository.findAll()) {
            Shift resolved = shiftResolver.resolveFor(user);
            if (resolved != null && shift.getId().equals(resolved.getId())) {
                user.setShiftId(shift.getId());
                userRepository.save(user);
                assigned++;
            }
        }
        return ApiResponse.ok(Map.of("assigned", assigned, "shiftCode", code),
                "Đã áp ca — ca này đang là ca hiệu lực cho " + assigned + " nhân sự");
    }

    @PostMapping("/admin/shifts/{code}/unassign")
    @Operation(summary = "Bỏ áp ca ngoại lệ (tắt ca) — nhân sự trở về ca chuẩn hoặc ca ưu tiên thấp hơn")
    public ApiResponse<Map<String, Object>> unassignShift(@PathVariable String code) {
        Shift shift = shiftRepository.findByCode(code)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy ca: " + code));
        if (shiftResolver.isStandard(shift)) {
            throw new RuntimeException("Ca chuẩn áp dụng mặc định cho toàn công ty — không thể bỏ áp");
        }
        int reverted = 0;
        for (User user : userRepository.findAll()) {
            Shift resolved = shiftResolver.resolveFor(user);
            if (resolved != null && shift.getId().equals(resolved.getId())) reverted++;
        }
        shift.setIsActive(false);
        shift.setUpdatedAt(LocalDateTime.now());
        shiftRepository.save(shift);
        UUID standardId = shiftResolver.standardShiftId();
        for (User user : userRepository.findAll()) {
            if (shift.getId().equals(user.getShiftId())) {
                user.setShiftId(standardId);
                userRepository.save(user);
            }
        }
        return ApiResponse.ok(Map.of("reverted", reverted, "shiftCode", code),
                "Đã bỏ áp ca — " + reverted + " nhân sự về ca chuẩn");
    }

    @GetMapping("/media/preview/{fileId}")
    @Operation(summary = "Trình xem nhanh file minh chứng (OKR-CONV-02)")
    public ApiResponse<Map<String, String>> previewFileRoot(@PathVariable String fileId) {
        return ApiResponse.ok(Map.of("fileId", fileId, "previewUrl", "/files/preview/" + fileId),
                "Lấy thông tin file minh chứng thành công");
    }
}
