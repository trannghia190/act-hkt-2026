package com.act.pulse.modules.auth.controller;

import com.act.pulse.common.security.Roles;
import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.attendance.controller.RequestController;
import com.act.pulse.modules.attendance.entity.AttendanceLog;
import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.entity.Shift;
import com.act.pulse.modules.attendance.entity.TodoCompletion;
import com.act.pulse.modules.attendance.repository.AttendanceLogRepository;
import com.act.pulse.modules.attendance.repository.HolidayRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.attendance.repository.TodoCompletionRepository;
import com.act.pulse.modules.attendance.service.AttendancePendingService;
import com.act.pulse.modules.attendance.service.LeaveBalanceService;
import com.act.pulse.modules.attendance.service.ShiftResolver;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.okr.service.OKRManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping({ "/todos", "/todo" })
@Tag(name = "1. Todo Inbox API", description = "Màn hình việc cần làm trung tâm S02, Quick Action & Batch Approvals")
@RequiredArgsConstructor
public class TodoController {

    private final UserRepository userRepository;
    private final RequestRepository requestRepository;
    private final TodoCompletionRepository todoCompletionRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final HolidayRepository holidayRepository;
    private final ShiftResolver shiftResolver;
    private final RequestController requestController;
    private final LeaveBalanceService leaveBalanceService;
    private final AttendancePendingService attendancePendingService;
    private final OKRManagementService okrManagementService;

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TodoItem {
        private String id;
        private String priority; // HIGH, MEDIUM, LOW
        private String urgency;  // overdue, soon, today, info
        private String category; // ATTENDANCE, REQUEST, OKR, SYSTEM
        private String module;   // timesheet, okr, leave, requests, system
        private String kind;
        private String title;
        private String description;
        private String actionLabel;
        private String actionUrl;
        private String dueDate;
        private boolean isCompleted;
        private String status;   // open, done, dismissed
        private String createdAt;
        private String entityType;
        private String entityId;
        /** Việc tổng hợp (số đơn chờ, số dư phép) chỉ đổi khi dữ liệu thật đổi — không tick tay được. */
        private boolean completable;
        /** Chỉ việc do người dùng tự tạo mới được xoá khỏi danh sách. */
        private boolean deletable;
    }

    @GetMapping({ "/my-inbox", "/inbox" })
    @Operation(summary = "Lấy danh sách việc cần làm của người dùng gom CẢ 2 module (S02)")
    public ApiResponse<List<TodoItem>> getMyInbox() {
        return ApiResponse.ok(itemsForCurrentUser(), "Lấy danh sách việc cần làm thành công");
    }

    private List<TodoItem> itemsForCurrentUser() {
        return itemsFor(CurrentUser.userId());
    }

    /**
     * Việc chờ của một user cụ thể — dùng chung cho Todo Inbox, thẻ "việc chờ" trên
     * trang Tuỳ chỉnh thông báo và job digest 08:00 để số liệu luôn khớp.
     */
    public List<TodoItem> itemsFor(UUID userId) {
        return buildItems(userId, false);
    }

    /**
     * Nguồn duy nhất cho danh sách việc chờ: badge sidebar, Todo Inbox, thẻ "việc chờ"
     * trên trang Tuỳ chỉnh thông báo và digest 08:00 đều gọi method này.
     *
     * @param includeCompleted true khi cần kiểm tra một mục đã tick trước khi hoàn tất lại.
     */
    public List<TodoItem> buildItems(UUID userId, boolean includeCompleted) {
        Set<String> done = new HashSet<>();
        if (userId != null) {
            todoCompletionRepository.findByUserId(userId).forEach(c -> done.add(c.getTodoId()));
        }

        List<TodoItem> items = new ArrayList<>();
        LocalDate today = LocalDate.now();
        String now = LocalDateTime.now().toString();

        // 0. Đơn của chính người dùng bị từ chối — id kèm số đơn để đơn mới bị từ chối lại nổi lên.
        if (userId != null) {
            long rejectedCount = requestRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                    .filter(r -> "REJECTED".equalsIgnoreCase(r.getStatus()))
                    .count();
            if (rejectedCount > 0) {
                String id = "todo-my-rejected-requests-" + rejectedCount;
                items.add(TodoItem.builder()
                        .id(id)
                        .priority("HIGH")
                        .urgency("overdue")
                        .category("REQUEST")
                        .module("requests")
                        .kind("REQUEST_REJECTED")
                        .title("Bạn có " + rejectedCount + " đơn bị từ chối cần xem phản hồi & gửi lại")
                        .description("Xem chi tiết lý do từ chối từ người phê duyệt và nộp lại nếu cần.")
                        .actionLabel("Xem Đơn Của Tôi")
                        .actionUrl("/attendance/requests")
                        .dueDate("Hôm nay")
                        .completable(true)
                        .deletable(false)
                        .isCompleted(done.contains(id))
                        .status(done.contains(id) ? "done" : "open")
                        .createdAt(now)
                        .build());
            }
        }

        // 1. Việc hôm nay: chỉ nhắc khi ngày làm việc, không nghỉ/WFH và chưa chấm công thật.
        if (userId != null) {
            User user = userRepository.findById(userId).orElse(null);
            if (user != null) {
                boolean workday = today.getDayOfWeek().getValue() <= 5
                        && holidayRepository.findAll().stream().noneMatch(h -> h.covers(today));
                boolean absent = requestRepository.findApprovedAbsencesOn(today).stream()
                        .anyMatch(r -> userId.equals(r.getUserId()));
                AttendanceLog log = attendanceLogRepository.findByUserIdAndWorkDate(userId, today).orElse(null);
                Shift shift = shiftResolver.resolveFor(user, log);
                String shiftWindow = shift != null
                        ? shift.getCheckInStart() + " - " + shift.getCheckOutStart()
                        : "08:30 - 17:30";
                String checkInDue = shift != null ? shift.getCheckInEnd().toString() : "09:00";

                if (workday && !absent && (log == null || log.getCheckInAt() == null)) {
                    String id = "todo-today-checkin-" + today;
                    items.add(TodoItem.builder()
                            .id(id)
                            .priority("HIGH")
                            .urgency("today")
                            .category("ATTENDANCE")
                            .module("timesheet")
                            .kind("CHECKIN_TODAY")
                            .title("Chấm công vào ca hôm nay (Ca " + shiftWindow + ")")
                            .description("Check-in khuôn mặt bằng camera điện thoại hoặc webcam máy tính.")
                            .actionLabel("Chấm Công Ngay")
                            .actionUrl("/attendance/checkin")
                            .dueDate("Hôm nay trước " + checkInDue)
                            .completable(true)
                            .deletable(false)
                            .isCompleted(done.contains(id))
                            .status(done.contains(id) ? "done" : "open")
                            .createdAt(now)
                            .build());
                } else if (workday && !absent && log != null
                        && log.getCheckInAt() != null && log.getCheckOutAt() == null) {
                    String id = "todo-today-checkout-" + today;
                    items.add(TodoItem.builder()
                            .id(id)
                            .priority("MEDIUM")
                            .urgency("today")
                            .category("ATTENDANCE")
                            .module("timesheet")
                            .kind("CHECKOUT_TODAY")
                            .title("Chấm công ra ca hôm nay (Ca " + shiftWindow + ")")
                            .description("Bạn đã check-in lúc " + log.getCheckInAt().toLocalTime().withNano(0) + " — đừng quên check-out.")
                            .actionLabel("Chấm Công Ra")
                            .actionUrl("/attendance/checkin")
                            .dueDate("Hôm nay")
                            .completable(true)
                            .deletable(false)
                            .isCompleted(done.contains(id))
                            .status(done.contains(id) ? "done" : "open")
                            .createdAt(now)
                            .build());
                }
            }
        }

        // 2. Ngày công thiếu chưa bổ sung — tách 2 nhóm vì hành động khác nhau:
        //    ngày CÒN nộp được (bấm là mở form) và ngày ĐÃ quá hạn (chỉ liên hệ HR).
        if (userId != null) {
            List<AttendancePendingService.MissingPunch> missing = attendancePendingService
                    .missingPunches(userId, today).stream()
                    .filter(mp -> mp.workDate().isBefore(today))
                    .toList();
            List<AttendancePendingService.MissingPunch> open = missing.stream()
                    .filter(mp -> mp.daysLeft(today) >= 0).toList();
            List<AttendancePendingService.MissingPunch> overdue = missing.stream()
                    .filter(mp -> mp.daysLeft(today) < 0).toList();

            if (!open.isEmpty()) {
                AttendancePendingService.MissingPunch first = open.get(0); // đã sắp theo hạn
                long minLeft = first.daysLeft(today);
                String title = open.size() == 1
                        ? "Bổ sung chấm công ngày " + first.workDate().format(DAY_MONTH)
                        : "Bổ sung chấm công cho " + open.size() + " ngày còn thiếu";
                String description = "Thiếu công ngày " + first.workDate().format(DAY_MONTH)
                        + " chưa nộp đơn bổ sung (hạn " + first.deadline().format(DAY_MONTH) + ").";
                items.add(TodoItem.builder()
                        .id("todo-adjust-makeup")
                        .priority(minLeft == 0 ? "HIGH" : "MEDIUM")
                        .urgency(minLeft == 0 ? "today" : "soon")
                        .category("ATTENDANCE")
                        .module("timesheet")
                        .kind("ADJUST_MAKEUP")
                        .title(title)
                        .description(description)
                        .actionLabel("Bổ sung Công")
                        .actionUrl("/attendance/requests?create=ADJUST&date=" + first.workDate())
                        .dueDate(minLeft == 0 ? "Hạn hôm nay" : "Còn " + minLeft + " ngày")
                        .completable(false)
                        .deletable(false)
                        .isCompleted(false)
                        .status("open")
                        .createdAt(now)
                        .build());
            }
            if (!overdue.isEmpty()) {
                AttendancePendingService.MissingPunch first = overdue.get(0);
                long minLeft = first.daysLeft(today);
                String title = overdue.size() == 1
                        ? "Quá hạn bổ sung chấm công ngày " + first.workDate().format(DAY_MONTH)
                        : "Quá hạn bổ sung chấm công " + overdue.size() + " ngày";
                String description = "Ngày " + first.workDate().format(DAY_MONTH)
                        + " đã quá hạn nộp đơn bổ sung — liên hệ HR để được hỗ trợ.";
                items.add(TodoItem.builder()
                        .id("todo-adjust-overdue")
                        .priority("HIGH")
                        .urgency("overdue")
                        .category("ATTENDANCE")
                        .module("timesheet")
                        .kind("ADJUST_OVERDUE")
                        .title(title)
                        .description(description)
                        .actionLabel("Liên Hệ HR")
                        .actionUrl("/attendance/requests")
                        .dueDate("Quá hạn " + (-minLeft) + " ngày")
                        .completable(false)
                        .deletable(false)
                        .isCompleted(false)
                        .status("open")
                        .createdAt(now)
                        .build());
            }
        }

        // 3. Bảng công đã công bố mà còn hạn khiếu nại — nhắc kiểm tra trước khi hết hạn.
        if (userId != null) {
            List<AttendancePendingService.DisputeWindow> windows = attendancePendingService
                    .openDisputeWindows(userId, today);
            if (!windows.isEmpty()) {
                AttendancePendingService.DisputeWindow w = windows.get(0); // hạn sớm nhất
                long left = w.daysLeft(today);
                String monthLabel = String.format("%02d/%d", w.period().getMonthValue(), w.period().getYear());
                String id = "todo-timesheet-dispute-window";
                items.add(TodoItem.builder()
                        .id(id)
                        .priority(left <= 1 ? "HIGH" : "MEDIUM")
                        .urgency(left == 0 ? "today" : "soon")
                        .category("ATTENDANCE")
                        .module("timesheet")
                        .kind("DISPUTE_WINDOW")
                        .title("Bảng công kỳ " + monthLabel + " đã công bố — kiểm tra trước khi hết hạn khiếu nại")
                        .description("Gửi khiếu nại nếu có ngày công sai lệch trước "
                                + w.deadline().toLocalTime().format(HOUR_MINUTE) + " "
                                + w.deadline().toLocalDate().format(DAY_MONTH) + ".")
                        .actionLabel("Xem Bảng Công")
                        .actionUrl("/attendance/my-timesheet?month=" + w.period())
                        .dueDate(left == 0 ? "Hạn hôm nay" : "Còn " + left + " ngày")
                        .completable(false)
                        .deletable(false)
                        .isCompleted(false)
                        .status("open")
                        .createdAt(now)
                        .build());
            }
        }

        // 4. Việc OKR — lấy từ cùng nguồn với panel "Việc cần làm" trên dashboard OKR
        //    (tạo/gửi/sửa bộ mục tiêu, check-in tiến độ, tự chấm điểm, đề xuất kỳ sau).
        if (userId != null) {
            User okrUser = userRepository.findById(userId).orElse(null);
            for (OKRManagementService.OkrTask task : okrManagementService.okrTasks(okrUser, today.getYear())) {
                long left = task.deadline() == null ? 0 : ChronoUnit.DAYS.between(today, task.deadline());
                items.add(TodoItem.builder()
                        .id(task.id())
                        .priority(task.priority())
                        .urgency(left < 0 ? "overdue" : left == 0 ? "today" : "soon")
                        .category("OKR")
                        .module("okr")
                        .kind(task.type())
                        .title(task.title())
                        .description("Việc OKR đang mở cho bạn trong chu kỳ " + today.getYear()
                                + (task.deadline() == null ? "." : " — hạn " + task.deadline().format(DAY_MONTH) + "."))
                        .actionLabel(task.actionText())
                        .actionUrl(task.actionUrl())
                        .dueDate(task.deadline() == null ? "Không hạn"
                                : left <= 0 ? "Hạn hôm nay" : "Còn " + left + " ngày")
                        .completable(true)
                        .deletable(false)
                        .isCompleted(done.contains(task.id()))
                        .status(done.contains(task.id()) ? "done" : "open")
                        .createdAt(now)
                        .build());
            }
        }

        // 5. Số đơn đang chờ CHÍNH người này duyệt — quản lý trực tiếp hoặc HR/Admin toàn bộ.
        if (userId != null) {
            long pendingCount = pendingApprovalsFor(userId).size();
            if (pendingCount > 0) {
                String id = "todo-pending-approvals";
                items.add(0, TodoItem.builder()
                        .id(id)
                        .priority("HIGH")
                        .urgency("overdue")
                        .category("REQUEST")
                        .module("requests")
                        .kind("APPROVAL_PENDING")
                        .title("Có " + pendingCount + " đơn từ đang chờ bạn phê duyệt")
                        .description("Đơn nghỉ phép, WFH hoặc bổ sung công cần duyệt theo SLA 48h.")
                        .actionLabel("Duyệt Đơn Ngay")
                        .actionUrl("/attendance/approvals")
                        .dueDate("Trong 24h")
                        .completable(false)
                        .deletable(false)
                        .isCompleted(false)
                        .status("open")
                        .createdAt(now)
                        .build());
            }
        }

        // 6. Lưu ý thông tin: Số dư phép năm từ DB.
        // Dùng chung LeaveBalanceService với S09/S46 — helper cũ cộng dồn mọi năm nên
        // "Số dư phép" trên Todo Inbox lệch với Sổ phép.
        Object leaveBalance = leaveBalanceService.balanceOf(userId).getOrDefault("remaining", BigDecimal.ZERO);
        // BigDecimal giữ scale của sổ (vd -12.50) — bỏ số 0 thừa để khớp số hiển thị trên UI.
        String leaveBalanceText = leaveBalance instanceof BigDecimal bd
                ? bd.stripTrailingZeros().toPlainString() : String.valueOf(leaveBalance);
        String leaveId = "todo-leave-balance-info";
        items.add(TodoItem.builder()
                .id(leaveId)
                .priority("LOW")
                .urgency("info")
                .category("SYSTEM")
                .module("leave")
                .kind("LEAVE_NOTICE")
                .title("Số dư phép năm hiện tại của bạn còn " + leaveBalanceText + " ngày")
                .description("Phép tồn được bảo lưu theo mốc cắt và hạn dùng trong quy chế hiện hành.")
                .actionLabel("Xem Sổ Phép")
                .actionUrl("/attendance/leaves")
                .dueDate("Thông tin")
                .completable(false)
                .deletable(false)
                .isCompleted(false)
                .status("open")
                .createdAt(now)
                .build());

        if (!includeCompleted) {
            items.removeIf(i -> done.contains(i.getId()));
        }
        return items;
    }

    /**
     * Đơn đang chờ chính {@code approverId} duyệt — dùng chung cho Todo Inbox và /todos/approvals.
     * <p><b>Hai nguồn độc lập:</b></p>
     * <ul>
     *   <li><b>Nhóm tôi</b> — đơn của cấp dưới trực tiếp (suy ra từ {@code manager_id}).
     *       Đây là nguồn duy nhất áp dụng cho MỌI người có phạm vi quản lý, kể cả HR
     *       vừa là trưởng phòng — vì đó là đơn họ phải duyệt với tư cách sếp.</li>
     *   <li><b>Toàn công ty</b> — chỉ dành cho HR/Admin: đơn mà bộ phận nhân sự làm
     *       fallback/escalation khi không có sếp hợp lệ.</li>
     * </ul>
     * Trước đây HR thấy TẤT CẢ đơn công ty gộp chung, nên không phân biệt được đơn nào
     * của nhóm mình với đơn cần xử lý toàn công ty.
     */
    private List<RequestEntity> pendingApprovalsFor(UUID approverId) {
        User me = userRepository.findById(approverId).orElse(null);
        if (me == null) return List.of();
        boolean hr = Roles.isHrLike(me.getRole());
        if (hr) {
            return requestRepository.findAll().stream()
                    .filter(r -> "PENDING_APPROVAL".equalsIgnoreCase(r.getStatus()))
                    .sorted(Comparator.comparing(RequestEntity::getCreatedAt,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        }
        List<UUID> managed = userRepository.findAll().stream()
                .filter(u -> approverId.equals(u.getManagerId()))
                .map(User::getId)
                .toList();
        if (managed.isEmpty()) return List.of();
        return requestRepository.findByUserIdInAndStatusOrderByCreatedAtDesc(managed, "PENDING_APPROVAL");
    }

    /**
     * Đơn chờ duyệt của RIÊNG nhóm tôi — cấp dưới trực tiếp, suy ra từ cây quản lý.
     * <p>Không phụ thuộc {@code role}: HR vừa là trưởng phòng thì đây vẫn là các đơn
     * họ phải duyệt với tư cách sếp, tách bạch khỏi phần "toàn công ty" của bộ phận NH.</p>
     */
    private List<RequestEntity> pendingApprovalsForMyTeam(UUID approverId) {
        if (approverId == null) return List.of();
        List<UUID> managed = userRepository.findAll().stream()
                .filter(u -> approverId.equals(u.getManagerId()))
                .map(User::getId)
                .toList();
        if (managed.isEmpty()) return List.of();
        return requestRepository.findByUserIdInAndStatusOrderByCreatedAtDesc(managed, "PENDING_APPROVAL");
    }

    /**
     * Đơn chờ duyệt toàn công ty — chỉ HR/Admin mới xem (bộ phận nhân sự làm fallback
     * khi đơn không có sếp hợp lệ, và chốt kỳ công).
     * <p><b>LOẠI TRỪ</b> đơn của cấp dưới trực tiếp — những đơn đó đã nằm ở tab
     * "Nhóm tôi". Nếu không loại trừ, HR vừa là trưởng phòng sẽ thấy cùng một đơn ở
     * cả 2 tab, và 2 tab trở nên không phân biệt được.
     */
    private List<RequestEntity> pendingApprovalsCompanyWide(UUID approverId) {
        User me = userRepository.findById(approverId).orElse(null);
        if (me == null) return List.of();
        boolean hr = Roles.isHrLike(me.getRole());
        if (!hr) return List.of();
        java.util.Set<UUID> myTeam = new java.util.HashSet<>(userRepository.findAll().stream()
                .filter(u -> approverId.equals(u.getManagerId()))
                .map(User::getId)
                .toList());
        return requestRepository.findAll().stream()
                .filter(r -> "PENDING_APPROVAL".equalsIgnoreCase(r.getStatus()))
                .filter(r -> !myTeam.contains(r.getUserId()))
                .sorted(Comparator.comparing(RequestEntity::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @GetMapping("/my-tasks")
    @Operation(summary = "Tab Việc Của Tôi (Personal Tasks S02)")
    public ApiResponse<List<TodoItem>> getMyTasks() {
        return getMyInbox();
    }

    @GetMapping("/leave-summary")
    @Operation(summary = "Tổng hợp số phép còn lại hiển thị trên Todo Inbox (S02 - C1)")
    public ApiResponse<Map<String, Object>> getLeaveSummary() {
        UUID userId = CurrentUser.userId();
        // Dùng chung LeaveBalanceService với S09 — tránh mỗi màn hình tính một kiểu
        // (trước đây chỗ này hard-code 10,5 ngày nên lệch với sổ phép thật).
        Map<String, Object> balance = leaveBalanceService.balanceOf(userId);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRemaining", balance.getOrDefault("remaining", BigDecimal.ZERO));
        summary.put("carriedRemaining", balance.getOrDefault("carriedRemaining", BigDecimal.ZERO));
        summary.put("annualRemaining", balance.getOrDefault("annualRemaining", BigDecimal.ZERO));
        summary.put("carriedExpiryDate", balance.get("carriedExpiryDate"));
        summary.put("policyNotice", balance.get("policyNotice"));
        summary.put("carryStatus", balance.get("carryStatus"));
        summary.put("carriedYear", balance.get("carriedYear"));
        summary.put("annualYear", balance.get("annualYear"));
        // Thêm số đã cấp / đã dùng để vẽ thanh tiến trình (mockup S02).
        summary.put("granted", balance.getOrDefault("granted", BigDecimal.ZERO));
        summary.put("used", balance.getOrDefault("used", BigDecimal.ZERO));
        summary.put("annualEntitlement", balance.getOrDefault("annualEntitlement", BigDecimal.ZERO));
        summary.put("annualUsed", balance.getOrDefault("annualUsed", BigDecimal.ZERO));
        summary.put("expiredCarry", balance.getOrDefault("expiredCarry", BigDecimal.ZERO));
        summary.put("sickUsed", balance.getOrDefault("sickUsed", BigDecimal.ZERO));
        return ApiResponse.ok(summary, "Lấy thông tin số dư phép thành công");
    }

    @PostMapping("/{id}/complete")
    @Operation(summary = "Hoàn tất một mục việc cần làm (1-click action)")
    public ResponseEntity<ApiResponse<Boolean>> completeTodo(@PathVariable String id) {
        UUID userId = CurrentUser.userId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Vui lòng đăng nhập để hoàn tất công việc."));
        }
        TodoCompletion.Key key = new TodoCompletion.Key(userId, id);
        if (!todoCompletionRepository.existsById(key)) {
            todoCompletionRepository.save(TodoCompletion.builder()
                    .userId(userId).todoId(id).completedAt(LocalDateTime.now()).build());
        }
        return ResponseEntity.ok(ApiResponse.ok(true, "Đã cập nhật trạng thái"));
    }

    @GetMapping("/completed")
    @Operation(summary = "Danh sách việc đã hoàn thành")
    public ApiResponse<List<Map<String, Object>>> getCompletedTasks() {
        UUID userId = CurrentUser.userId();
        if (userId == null) return ApiResponse.ok(Collections.emptyList(), "Lấy danh sách việc đã hoàn thành thành công");

        List<Map<String, Object>> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. TodoCompletions đã lưu
        List<TodoCompletion> completions = todoCompletionRepository.findTop50ByUserIdOrderByCompletedAtDesc(userId);
        Map<String, String> currentTitles = buildItems(userId, true).stream()
                .collect(Collectors.toMap(TodoItem::getId, TodoItem::getTitle, (a, b) -> a));

        for (TodoCompletion c : completions) {
            String title = currentTitles.get(c.getTodoId());
            if (title == null) {
                if (c.getTodoId().startsWith("approval-")) {
                    String reqUuidStr = c.getTodoId().substring("approval-".length());
                    try {
                        UUID reqId = UUID.fromString(reqUuidStr);
                        RequestEntity req = requestRepository.findById(reqId).orElse(null);
                        if (req != null) {
                            User requester = userRepository.findById(req.getUserId()).orElse(null);
                            String reqName = requester != null ? requester.getFullName() : "nhân viên";
                            String actionName = "REJECTED".equalsIgnoreCase(req.getStatus()) ? "Đã từ chối" : "Đã phê duyệt";
                            String typeName = switch (req.getRequestType()) {
                                case "LEAVE" -> "nghỉ phép";
                                case "WFH" -> "làm việc từ xa (WFH)";
                                case "ADJUST" -> "bổ sung công";
                                case "LATE_EARLY" -> "đi muộn/về sớm";
                                default -> "đơn yêu cầu";
                            };
                            title = actionName + " đơn " + typeName + " của " + reqName;
                        }
                    } catch (Exception ignored) {}
                }
                if (title == null) {
                    title = completedFallbackTitle(c.getTodoId());
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getTodoId());
            row.put("title", title);
            row.put("completedAt", c.getCompletedAt() == null ? null : c.getCompletedAt().toString());
            list.add(row);
            seenIds.add(c.getTodoId());
        }

        // 2. Chấm công hôm nay (nếu đã chấm vào/ra)
        LocalDate today = LocalDate.now();
        AttendanceLog log = attendanceLogRepository.findByUserIdAndWorkDate(userId, today).orElse(null);
        if (log != null && log.getCheckInAt() != null) {
            String checkInId = "todo-today-checkin-" + today;
            if (!seenIds.contains(checkInId)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", checkInId);
                row.put("title", "Đã chấm công vào ca hôm nay (" + log.getCheckInAt().toLocalTime().format(HOUR_MINUTE) + ")");
                row.put("completedAt", log.getCheckInAt().toString());
                list.add(row);
                seenIds.add(checkInId);
            }
        }
        if (log != null && log.getCheckOutAt() != null) {
            String checkOutId = "todo-today-checkout-" + today;
            if (!seenIds.contains(checkOutId)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", checkOutId);
                row.put("title", "Đã chấm công ra ca hôm nay (" + log.getCheckOutAt().toLocalTime().format(HOUR_MINUTE) + ")");
                row.put("completedAt", log.getCheckOutAt().toString());
                list.add(row);
                seenIds.add(checkOutId);
            }
        }

        // 3. Đơn đã duyệt/từ chối bởi người này trong 7 ngày gần nhất
        List<RequestEntity> decidedRequests = requestRepository.findAll().stream()
                .filter(r -> userId.equals(r.getDecidedBy()) && r.getDecidedAt() != null)
                .filter(r -> r.getDecidedAt().isAfter(LocalDateTime.now().minusDays(7)))
                .sorted(Comparator.comparing(RequestEntity::getDecidedAt).reversed())
                .limit(20)
                .toList();

        for (RequestEntity req : decidedRequests) {
            String compId = "approval-" + req.getId();
            if (!seenIds.contains(compId)) {
                User requester = userRepository.findById(req.getUserId()).orElse(null);
                String reqName = requester != null ? requester.getFullName() : "nhân viên";
                String actionName = "REJECTED".equalsIgnoreCase(req.getStatus()) ? "Đã từ chối" : "Đã phê duyệt";
                String typeName = switch (req.getRequestType()) {
                    case "LEAVE" -> "nghỉ phép";
                    case "WFH" -> "làm việc từ xa (WFH)";
                    case "ADJUST" -> "bổ sung công";
                    case "LATE_EARLY" -> "đi muộn/về sớm";
                    default -> "đơn yêu cầu";
                };
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", compId);
                row.put("title", actionName + " đơn " + typeName + " của " + reqName);
                row.put("completedAt", req.getDecidedAt().toString());
                list.add(row);
                seenIds.add(compId);
            }
        }

        // Sắp xếp theo completedAt giảm dần
        list.sort((a, b) -> {
            String tA = (String) a.get("completedAt");
            String tB = (String) b.get("completedAt");
            if (tA == null && tB == null) return 0;
            if (tA == null) return 1;
            if (tB == null) return -1;
            return tB.compareTo(tA);
        });

        return ApiResponse.ok(list, "Lấy danh sách việc đã hoàn thành thành công");
    }

    /** Nhãn cho việc đã hoàn tất mà dữ liệu nguồn không còn dựng lại được. */
    private static String completedFallbackTitle(String todoId) {
        if (todoId == null) return "Việc đã hoàn tất";
        if (todoId.startsWith("todo-today-checkin")) return "Chấm công vào hôm nay";
        if (todoId.startsWith("todo-today-checkout")) return "Chấm công ra hôm nay";
        if (todoId.startsWith("todo-my-rejected-requests")) return "Đơn bị từ chối cần xử lý";
        if (todoId.startsWith("todo-okr-checkin")) return "Check-in tiến độ OKR";
        if ("todo-adjust-makeup".equals(todoId)) return "Bổ sung chấm công";
        if ("todo-adjust-overdue".equals(todoId)) return "Quá hạn bổ sung chấm công";
        if ("todo-timesheet-dispute-window".equals(todoId)) return "Kiểm tra bảng công";
        if (todoId.startsWith("todo-custom-")) return "Việc tự tạo";
        if ("todo-pending-approvals".equals(todoId)) return "Đơn chờ bạn phê duyệt";
        if ("todo-leave-balance-info".equals(todoId)) return "Thông tin số dư phép năm";
        return "Việc đã hoàn tất";
    }

    /**
     * Tab Chờ Duyệt — TÁCH 2 NGUỒN đơn:
     * <ul>
     *   <li>{@code scope=team} (mặc định) — đơn của cấp dưới trực tiếp ("Nhóm tôi").</li>
     *   <li>{@code scope=company} — đơn toàn công ty, chỉ HR/Admin xem được.</li>
     * </ul>
     * Không truyền {@code scope} thì trả về gộp cả 2 (mỗi dòng có {@code scope} để FE tách tab).
     */
    @GetMapping("/approvals")
    @Operation(summary = "Tab Chờ Duyệt — tách 'Nhóm tôi' và 'Toàn công ty' (CORE-TODO-02)")
    public ApiResponse<List<Map<String, Object>>> getApprovals(
            @RequestParam(required = false) String scope) {
        UUID me = CurrentUser.userId();
        List<RequestEntity> pendingList;
        if ("team".equalsIgnoreCase(scope)) {
            pendingList = me == null ? Collections.emptyList() : pendingApprovalsForMyTeam(me);
        } else if ("company".equalsIgnoreCase(scope)) {
            pendingList = me == null ? Collections.emptyList() : pendingApprovalsCompanyWide(me);
        } else {
            pendingList = me == null ? Collections.emptyList() : pendingApprovalsFor(me);
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (RequestEntity r : pendingList) {
            String requesterName = "Nhân viên";
            if (r.getUserId() != null) {
                requesterName = userRepository.findById(r.getUserId())
                        .map(u -> u.getFullName() + " (" + u.getEmployeeCode() + ")")
                        .orElse("—");
            }

            long elapsedHours = Duration.between(
                    r.getCreatedAt() != null ? r.getCreatedAt() : LocalDateTime.now(),
                    LocalDateTime.now()
            ).toHours();
            long slaHoursRemaining = Math.max(0, 48 - elapsedHours);

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId().toString());
            m.put("type", r.getRequestType());
            m.put("requester", requesterName);
            m.put("days", r.getMinutes() != null ? r.getMinutes() / 60.0 : 1.0);
            m.put("reason", r.getReason() != null ? r.getReason() : "Đề xuất phê duyệt");
            m.put("slaHoursRemaining", slaHoursRemaining);
            m.put("priority", slaHoursRemaining < 12 ? "red" : slaHoursRemaining < 36 ? "yellow" : "green");
            m.put("badgeText", slaHoursRemaining <= 0 ? "Quá hạn SLA" : "Còn " + slaHoursRemaining + "h");
            m.put("submittedAt", r.getCreatedAt() != null ? r.getCreatedAt().format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")) : "Hôm nay");
            // Đơn này nằm trong nhóm tôi (cấp dưới trực tiếp) hay phần toàn công ty?
            m.put("scope", isDirectReportOf(me, r.getUserId()) ? "team" : "company");
            rows.add(m);
        }

        return ApiResponse.ok(rows, "Lấy danh sách đơn chờ duyệt thành công");
    }

    /** Đơn này có thuộc cấp dưới trực tiếp của {@code approverId} không. */
    private boolean isDirectReportOf(UUID approverId, UUID requestUserId) {
        if (approverId == null || requestUserId == null) return false;
        return userRepository.findById(requestUserId)
                .map(u -> approverId.equals(u.getManagerId()))
                .orElse(false);
    }

    @PostMapping("/approvals/{id}/action")
    @Operation(summary = "Phê duyệt nhanh hoặc từ chối kèm lý do (CORE-TODO-03)")
    public ResponseEntity<ApiResponse<Boolean>> processApproval(
            @PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        if (CurrentUser.userId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Vui lòng đăng nhập để xử lý đơn."));
        }
        UUID requestId;
        try {
            requestId = UUID.fromString(id);
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error("Mã đơn không hợp lệ."));
        }
        RequestEntity r = requestRepository.findById(requestId).orElse(null);
        if (r == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error("Không tìm thấy đơn cần xử lý."));
        }
        if (!"PENDING_APPROVAL".equalsIgnoreCase(r.getStatus())) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("Đơn này đã được xử lý (" + r.getStatus() + ")."));
        }
        String action = body == null || body.get("action") == null ? "APPROVE" : String.valueOf(body.get("action"));
        String comment = body == null || body.get("comment") == null
                ? (body != null && body.get("reason") != null ? String.valueOf(body.get("reason")) : null)
                : String.valueOf(body.get("comment"));
        boolean approve = !("REJECT".equalsIgnoreCase(action) || "REJECTED".equalsIgnoreCase(action));
        if (!approve && (comment == null || comment.isBlank())) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error("Từ chối phải nhập lý do."));
        }
        try {
            requestController.decide(requestId, approve, comment);
            TodoCompletion.Key compKey = new TodoCompletion.Key(CurrentUser.userId(), "approval-" + requestId);
            if (!todoCompletionRepository.existsById(compKey)) {
                todoCompletionRepository.save(TodoCompletion.builder()
                        .userId(CurrentUser.userId())
                        .todoId("approval-" + requestId)
                        .completedAt(LocalDateTime.now())
                        .build());
            }
        } catch (RuntimeException ex) {
            String msg = ex.getMessage() == null ? "Không xử lý được đơn." : ex.getMessage();
            HttpStatus status = msg.startsWith("Chỉ quản lý") ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST;
            return ResponseEntity.status(status).body(ApiResponse.error(msg));
        }
        return ResponseEntity.ok(ApiResponse.ok(true,
                "Đã xử lý đơn " + id + " thành công (" + (approve ? "APPROVE" : "REJECT") + ")"));
    }

    @PostMapping("/batch-approve")
    @Operation(summary = "Duyệt hàng loạt nhiều đơn cùng lúc (CORE-TODO-04)")
    public ApiResponse<Map<String, Object>> batchApprove(@RequestBody(required = false) Map<String, Object> body) {
        List<?> ids = null;
        if (body != null) {
            if (body.containsKey("ids")) ids = (List<?>) body.get("ids");
            else if (body.containsKey("requestIds")) ids = (List<?>) body.get("requestIds");
        }
        if (ids == null) ids = Collections.emptyList();

        int approved = 0;
        int skipped = 0;
        for (Object raw : ids) {
            if (raw == null) { skipped++; continue; }
            try {
                UUID requestId = UUID.fromString(String.valueOf(raw));
                RequestEntity r = requestRepository.findById(requestId).orElse(null);
                if (r == null || !"PENDING_APPROVAL".equalsIgnoreCase(r.getStatus())) {
                    skipped++;
                    continue;
                }
                // Đi qua đúng luồng duyệt chuẩn để kiểm tra thẩm quyền + trừ phép + phát thông báo.
                requestController.decide(requestId, true, "Duyệt hàng loạt theo kế hoạch xanh");
                TodoCompletion.Key compKey = new TodoCompletion.Key(CurrentUser.userId(), "approval-" + requestId);
                if (!todoCompletionRepository.existsById(compKey)) {
                    todoCompletionRepository.save(TodoCompletion.builder()
                            .userId(CurrentUser.userId())
                            .todoId("approval-" + requestId)
                            .completedAt(LocalDateTime.now())
                            .build());
                }
                approved++;
            } catch (Exception ignored) {
                skipped++;
            }
        }
        return ApiResponse.ok(Map.of("approvedCount", approved, "skippedCount", skipped),
                "Duyệt hàng loạt thành công " + approved + " đơn, bỏ qua " + skipped);
    }
}
