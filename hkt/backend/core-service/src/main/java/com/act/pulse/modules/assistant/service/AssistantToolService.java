package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.attendance.controller.BusinessGapController;
import com.act.pulse.modules.attendance.controller.LeaveController;
import com.act.pulse.modules.attendance.controller.RequestController;
import com.act.pulse.modules.attendance.entity.Holiday;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.repository.HolidayRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.attendance.service.AttendanceService;
import com.act.pulse.modules.auth.controller.OrgStructureController;
import com.act.pulse.modules.auth.controller.TodoController;
import com.act.pulse.modules.okr.controller.OKRController;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Catalog TOOL read-only cho trợ lý ảo (function calling).
 *
 * <p>LLM chỉ được chọn TÊN tool + tham số theo schema; server thực thi tool bằng service
 * nội bộ dưới {@code CurrentUser} (không nhận URL/path, không tin tham số tuỳ ý). Pilot
 * chỉ gồm tool ĐỌC; mọi thao tác ghi vẫn qua form/intent có xác nhận của người dùng.</p>
 *
 * <p>Mỗi tool trả về bản tóm tắt ngắn (JSON) — không trả payload khổng lồ như bảng công
 * đầy đủ, để tránh tràn context của LLM.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantToolService {

    private final LeaveController leaveController;
    private final RequestController requestController;
    private final BusinessGapController businessGapController;
    private final AttendanceService attendanceService;
    private final RequestRepository requestRepository;
    private final TodoController todoController;
    private final OrgStructureController orgStructureController;
    private final OKRController okrController;
    private final HolidayRepository holidayRepository;
    private final AssistantPolicyService policyService;
    private final ObjectMapper objectMapper;

    @FunctionalInterface
    public interface ToolFn {
        Object run(UUID userId, Map<String, Object> args) throws Exception;
    }

    public record Tool(String name, String description, Map<String, Object> parameters,
                       Set<String> roles, ToolFn fn) { }

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    @PostConstruct
    void init() {
        Map<String, Object> noParams = objectSchema(Map.of(), List.of());

        tool("my_balance",
                "Số dư phép năm của CHÍNH người dùng: còn lại, khả dụng, đã dùng, đang chờ duyệt, phép tồn, nghỉ ốm đã dùng.",
                noParams,
                (uid, a) -> summarizeBalance());

        tool("my_quota",
                "Hạn mức của CHÍNH người dùng: WFH tuần này, đi muộn/về sớm tháng này, bổ sung chấm công tháng này (đã dùng / tối đa / còn lại).",
                noParams,
                (uid, a) -> requestController.myQuota().getData());

        Map<String, Map<String, Object>> reqProps = new LinkedHashMap<>();
        reqProps.put("status", enumProp("Lọc theo trạng thái (mặc định ALL).",
                "PENDING", "APPROVED", "REJECTED", "ALL"));
        reqProps.put("limit", numberProp("Số đơn tối đa trả về (1-20, mặc định 10)."));
        tool("my_requests",
                "Danh sách đơn của CHÍNH người dùng (nghỉ phép/WFH/đi muộn/bổ sung công) kèm trạng thái.",
                objectSchema(reqProps, List.of()),
                (uid, a) -> listMyRequests(uid, a));

        Map<String, Map<String, Object>> teamProps = new LinkedHashMap<>();
        teamProps.put("month", stringProp("Tháng dạng YYYY-MM (mặc định tháng hiện tại)."));
        tool("team_schedule",
                "Lịch làm việc nhóm (theo quyền xem): ai WFH/nghỉ/đi muộn theo ngày, cảnh báo ngày vắng nhiều.",
                objectSchema(teamProps, List.of()),
                (uid, a) -> businessGapController.teamSchedule(normMonth(a), null).getData());

        tool("todo_inbox",
                "Hộp việc cần làm của CHÍNH người dùng (chờ duyệt, cần xử lý…) kèm độ ưu tiên.",
                noParams,
                (uid, a) -> limitRows(todoController.getMyInbox().getData(), 20));

        Map<String, Map<String, Object>> holidayProps = new LinkedHashMap<>();
        holidayProps.put("year", numberProp("Năm (mặc định năm hiện tại)."));
        tool("holidays",
                "Danh sách ngày nghỉ lễ của công ty trong năm (tên + khoảng ngày).",
                objectSchema(holidayProps, List.of()),
                (uid, a) -> listHolidays(a));

        Map<String, Map<String, Object>> notifProps = new LinkedHashMap<>();
        notifProps.put("limit", numberProp("Số thông báo gần nhất (1-20, mặc định 10)."));
        tool("notifications",
                "Thông báo gần đây của CHÍNH người dùng (đơn được duyệt/từ chối, nhắc việc…).",
                objectSchema(notifProps, List.of()),
                (uid, a) -> listNotifications(a));

        Map<String, Map<String, Object>> okrProps = new LinkedHashMap<>();
        okrProps.put("year", numberProp("Năm OKR (mặc định năm hiện tại)."));
        tool("okr_my",
                "OKR cá nhân của CHÍNH người dùng: tiến độ, điểm 2 nhóm Business/People, việc cần làm.",
                objectSchema(okrProps, List.of()),
                (uid, a) -> okrController.getMyOkr(intArg(a, "year")).getData());

        tool("okr_team_review",
                "Review OKR cả nhóm (quản lý): điểm đề xuất + cảnh báo rủi ro. Trả rỗng nếu bạn không quản lý ai.",
                objectSchema(okrProps, List.of()),
                (uid, a) -> limitRows(okrController.teamReview(intArg(a, "year")).getData(), 20));

        tool("okr_hr_summary",
                "Bảng tổng hợp đánh giá OKR toàn công ty (chỉ HR/Admin).",
                objectSchema(okrProps, List.of()),
                Set.of("ADMIN", "HR", "HR_MANAGER", "HR_ADMIN"),
                (uid, a) -> okrController.getHrSummary(intArg(a, "year"), null).getData());

        Map<String, Map<String, Object>> tsProps = new LinkedHashMap<>();
        tsProps.put("month", stringProp("Tháng dạng YYYY-MM (mặc định tháng hiện tại)."));
        tool("my_timesheet",
                "Tổng hợp bảng công của CHÍNH người dùng theo tháng: ngày đi làm, WFH, nghỉ phép, đi muộn, ngày lễ, phép còn lại.",
                objectSchema(tsProps, List.of()),
                (uid, a) -> summarizeTimesheet(a));

        tool("my_shift",
                "Ca làm việc của CHÍNH người dùng: tên ca và khung giờ vào/ra, nghỉ trưa, số giờ yêu cầu.",
                noParams,
                (uid, a) -> businessGapController.myShift().getData());

        tool("today_status",
                "Trạng thái chấm công hôm nay (và hôm qua) của CHÍNH người dùng: đã vào/ra lúc nào, còn thiếu chấm ra không.",
                noParams,
                (uid, a) -> attendanceService.getTodayStatus(uid));

        tool("leave_types",
                "Danh mục loại nghỉ đang áp dụng: mã, tên, hạn mức ngày/năm, cần giấy tờ, hưởng lương, trừ phép năm, hạn nộp.",
                noParams,
                (uid, a) -> listLeaveTypes());

        tool("rules_summary",
                "Tổng hợp TOÀN BỘ quy định/quy chế đang áp dụng (14 rule) — dùng khi người dùng hỏi tổng hợp/liệt kê quy định.",
                noParams,
                (uid, a) -> policyService.listAll());

        Map<String, Map<String, Object>> policyProps = new LinkedHashMap<>();
        policyProps.put("query", stringProp("Câu hỏi quy định/quy chế, VD: 'quy định nghỉ ốm', 'bán kính chấm công'."));
        tool("policy",
                "Tra quy chế/nội quy công ty (WFH, đi muộn, bổ sung công, nghỉ ốm/lễ tết/thai sản, chấm công, kỳ công). Trả lời grounded từ Rule Engine.",
                objectSchema(policyProps, List.of("query")),
                (uid, a) -> policyService.lookup(str(a, "query")));
    }

    // ── public API cho agent ────────────────────────────────────────────────

    /** Định nghĩa tool theo format OpenAI function-calling. */
    public List<Map<String, Object>> openAiTools() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Tool t : tools.values()) {
            Map<String, Object> fn = new LinkedHashMap<>();
            fn.put("name", t.name());
            fn.put("description", t.description());
            fn.put("parameters", t.parameters());
            out.add(Map.of("type", "function", "function", fn));
        }
        return out;
    }

    /** Thực thi tool; trả chuỗi JSON tóm tắt hoặc "ERROR: ..." để LLM tự xử lý. */
    public String execute(UUID userId, String role, String name, String argsJson) {
        Tool t = tools.get(name);
        if (t == null) return "ERROR: tool không tồn tại: " + name;
        if (!t.roles().isEmpty() && (role == null || !t.roles().contains(role.toUpperCase(Locale.ROOT)))) {
            return "ERROR: không có quyền gọi tool " + name;
        }
        Map<String, Object> args = Map.of();
        if (argsJson != null && !argsJson.isBlank()) {
            try {
                args = objectMapper.readValue(argsJson, new TypeReference<Map<String, Object>>() { });
            } catch (Exception e) {
                return "ERROR: tham số không hợp lệ";
            }
        }
        try {
            Object result = t.fn().run(userId, args);
            String json = result instanceof String s ? s : objectMapper.writeValueAsString(result);
            return json.length() > 4000 ? json.substring(0, 4000) + "…(cắt bớt)" : json;
        } catch (Exception e) {
            log.warn("Tool {} lỗi: {}", name, e.getMessage());
            return "ERROR: " + (e.getMessage() == null ? "không thực thi được" : e.getMessage());
        }
    }

    // ── tool impl (đọc dữ liệu của chính người dùng) ────────────────────────

    private Map<String, Object> summarizeBalance() {
        Map<String, Object> d = leaveController.myBalance().getData();
        Map<String, Object> out = new LinkedHashMap<>();
        if (d == null) return out;
        for (String k : List.of("remaining", "availableForLeave", "pendingLeaveDays", "used", "granted",
                "annualRemaining", "carriedRemaining", "sickUsed", "carryStatus")) {
            if (d.containsKey(k)) out.put(k, d.get(k));
        }
        return out;
    }

    private Object listMyRequests(UUID userId, Map<String, Object> args) {
        String statusArg = str(args, "status");
        String wanted = "PENDING".equalsIgnoreCase(statusArg) ? "PENDING_APPROVAL"
                : (statusArg == null || statusArg.isBlank() || "ALL".equalsIgnoreCase(statusArg)) ? null
                : statusArg.toUpperCase(Locale.ROOT);
        int limit = (int) Math.max(1, Math.min(20, num(args, "limit", 10)));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RequestEntity r : requestRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            if (wanted != null && !wanted.equals(r.getStatus())) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", r.getRequestType());
            if (r.getLeaveType() != null) m.put("leaveType", r.getLeaveType());
            m.put("workDate", r.getWorkDate() == null ? null : r.getWorkDate().toString());
            m.put("endDate", r.getEndDate() == null ? null : r.getEndDate().toString());
            m.put("status", r.getStatus());
            if (r.getMinutes() != null) m.put("minutes", r.getMinutes());
            if (r.getReason() != null && !r.getReason().isBlank()) {
                m.put("reason", r.getReason().length() > 120 ? r.getReason().substring(0, 120) : r.getReason());
            }
            rows.add(m);
            if (rows.size() >= limit) break;
        }
        return Map.of("count", rows.size(), "requests", rows);
    }

    private Object summarizeTimesheet(Map<String, Object> args) {
        String month = str(args, "month");
        if (month != null && !month.isBlank() && !month.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new IllegalArgumentException("month phải có dạng YYYY-MM");
        }
        Map<String, Object> d = businessGapController.myTimesheet(
                month == null || month.isBlank() ? null : month, null, null, null).getData();
        Map<String, Object> out = new LinkedHashMap<>();
        if (d == null) return out;
        for (String k : List.of("month", "standardDays", "actualDays", "wfhDays", "leaveDays", "lateCount",
                "holidayDays", "sickDays", "compDays", "unpaidDays", "remainingLeave", "periodStatus")) {
            if (d.containsKey(k)) out.put(k, d.get(k));
        }
        return out;
    }

    private Object listLeaveTypes() {
        List<LeaveType> list = leaveController.publicTypes().getData();
        List<Map<String, Object>> rows = new ArrayList<>();
        if (list != null) {
            for (LeaveType lt : list) {
                if (Boolean.FALSE.equals(lt.getIsActive())) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", lt.getCode());
                m.put("name", lt.getName());
                m.put("defaultDays", lt.getDefaultDays());
                m.put("requiresAttachment", Boolean.TRUE.equals(lt.getRequiresAttachment()));
                m.put("isPaid", Boolean.TRUE.equals(lt.getIsPaid()));
                m.put("deductsAnnualLeave", Boolean.TRUE.equals(lt.getDeductsAnnualLeave()));
                m.put("submitWithinDays", lt.getSubmitWithinDays());
                rows.add(m);
                if (rows.size() >= 30) break;
            }
        }
        return Map.of("count", rows.size(), "types", rows);
    }

    // ── registration + schema helpers ───────────────────────────────────────

    private void tool(String name, String description, Map<String, Object> params, ToolFn fn) {
        tool(name, description, params, Set.of(), fn);
    }

    private void tool(String name, String description, Map<String, Object> params, Set<String> roles, ToolFn fn) {
        tools.put(name, new Tool(name, description, params, roles == null ? Set.of() : roles, fn));
    }

    // ── helpers cho tool Phase 2 ────────────────────────────────────────────

    private static Integer intArg(Map<String, Object> args, String key) {
        Object v = args == null ? null : args.get(key);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s) {
            try { return Integer.parseInt(s.trim()); } catch (Exception ignored) { }
        }
        return null;
    }

    private static String normMonth(Map<String, Object> args) {
        String m = str(args, "month");
        if (m == null || m.isBlank()) return null;
        if (!m.matches("\\d{4}-(0[1-9]|1[0-2])")) throw new IllegalArgumentException("month phải có dạng YYYY-MM");
        return m;
    }

    private static Object limitRows(Object data, int max) {
        if (data instanceof List<?> list) {
            return list.size() > max ? list.subList(0, max) : list;
        }
        return data;
    }

    private Object listHolidays(Map<String, Object> args) {
        Integer yearArg = intArg(args, "year");
        int year = yearArg == null ? LocalDate.now().getYear() : yearArg;
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Holiday h : holidayRepository.findAll()) {
            List<String> inYear = new ArrayList<>();
            for (LocalDate d : h.dates()) {
                if (d.getYear() == year) inYear.add(d.toString());
            }
            if (inYear.isEmpty()) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", h.getName());
            m.put("dates", inYear);
            rows.add(m);
            if (rows.size() >= 50) break;
        }
        return Map.of("year", year, "count", rows.size(), "holidays", rows);
    }

    private Object listNotifications(Map<String, Object> args) {
        int limit = (int) Math.max(1, Math.min(20, num(args, "limit", 10)));
        var resp = orgStructureController.getNotifications(0, limit, null, false, null, null, null);
        var body = resp.getBody();
        return body == null ? List.of() : limitRows(body.getData(), limit);
    }

    private Map<String, Object> objectSchema(Map<String, Map<String, Object>> props, List<String> required) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "object");
        p.put("properties", props);
        if (required != null && !required.isEmpty()) p.put("required", required);
        p.put("additionalProperties", false);
        return p;
    }

    private Map<String, Object> stringProp(String desc) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "string");
        p.put("description", desc);
        return p;
    }

    private Map<String, Object> numberProp(String desc) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "integer");
        p.put("description", desc);
        return p;
    }

    private Map<String, Object> enumProp(String desc, String... values) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "string");
        p.put("description", desc);
        p.put("enum", List.of(values));
        return p;
    }

    private static String str(Map<String, Object> args, String key) {
        Object v = args == null ? null : args.get(key);
        return v == null ? null : String.valueOf(v);
    }

    private static double num(Map<String, Object> args, String key, double fallback) {
        Object v = args == null ? null : args.get(key);
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof String s) {
            try { return Double.parseDouble(s.trim()); } catch (Exception ignored) { }
        }
        return fallback;
    }
}
