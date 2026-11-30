package com.act.pulse.modules.auth.service;

import com.act.pulse.modules.attendance.entity.Team;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Xác định phạm vi quản lý của một người — **SUY RA TỪ CÂY QUẢN LÝ**, không đọc từ
 * {@code User.role}.
 * <p>Nguyên tắc: {@code role} mô tả <b>quyền hệ thống</b> (thấy phạm vi nào trong hệ thống),
 * còn cây quản lý mô tả <b>quan hệ sếp — cấp dưới</b>. Hai chiều độc lập và trục giao nhau:
 * một tài khoản {@code HR_ADMIN} vẫn có thể là sếp thật của một nhóm, và ngược lại.
 * <p>Vì vậy "có phải sếp không" phải suy ra từ dữ liệu cây:
 * <ul>
 *   <li>có cấp dưới trực tiếp — {@code User.managerId} trỏ về người này;</li>
 *   <li>hoặc dẫn một nhóm — {@code Team.leaderId} trỏ về người này.</li>
 * </ul>
 * Không dùng cột {@code role} cho mục đích này: một HR vừa làm trưởng phòng thì
 * {@code role=HR_ADMIN} nhưng vẫn phải nhận đủ quyền quản lý (duyệt đơn cấp dưới,
 * xem lịch nhóm, thưởng phép chức vụ, gom nhắc việc theo nhóm).
 * <p>Ngược lại, {@code role=MANAGER} mà không có cấp dưới nào thì không có phạm vi quản lý
 * thực tế — không được coi là sếp.
 */
@Service
@RequiredArgsConstructor
public class ManagerScopeService {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;

    /**
     * Người này có phạm vi quản lý hay không — tức là có cấp dưới trực tiếp hoặc dẫn nhóm.
     * Dùng cho: quyền xem lịch nhóm, phép thưởng chức vụ, hạn mức push theo nhóm,
     * phạm vi Command Palette, gom nhắc việc theo nhóm.
     */
    public boolean isManagerScope(UUID userId) {
        if (userId == null) return false;
        return userRepository.countByManagerId(userId) > 0 || leadsAnyTeam(userId);
    }

    /** Người này có dẫn ít nhất một nhóm hay không ({@code teams.leader_id}). */
    public boolean leadsAnyTeam(UUID userId) {
        if (userId == null) return false;
        return teamRepository.findAll().stream().anyMatch(t -> userId.equals(t.getLeaderId()));
    }

    /** Có cấp dưới trực tiếp hay không — không tính việc dẫn nhóm. */
    public boolean hasDirectReports(UUID userId) {
        if (userId == null) return false;
        return userRepository.countByManagerId(userId) > 0;
    }

    /** Id các nhóm mà người này dẫn. */
    public List<UUID> ledTeamIds(UUID userId) {
        if (userId == null) return List.of();
        return teamRepository.findAll().stream()
                .filter(t -> userId.equals(t.getLeaderId()))
                .map(Team::getId)
                .toList();
    }

    /**
     * Id các nhân viên báo cáo trực tiếp — nguồn duy nhất cho danh sách "cấp dưới của tôi".
     * Dùng cho Inbox duyệt đơn (tab "Nhóm tôi") và lịch nhóm.
     */
    public List<UUID> directReportIds(UUID userId) {
        if (userId == null) return List.of();
        return userRepository.findAll().stream()
                .filter(u -> userId.equals(u.getManagerId()))
                .map(User::getId)
                .toList();
    }

    /**
     * Id của TẤT CẢ người có phạm vi quản lý (có cấp dưới trực tiếp hoặc dẫn nhóm).
     * Tính một lần rồi lọc theo tập — tránh gọi {@link #isManagerScope(UUID)} cho từng
     * người (mỗi lần là 1 truy vấn + quét bảng nhóm).
     */
    public java.util.Set<UUID> allManagerScopeIds() {
        java.util.Set<UUID> managers = new java.util.HashSet<>();
        for (User u : userRepository.findAll()) {
            if (u.getManagerId() != null) {
                managers.add(u.getManagerId());
            }
        }
        for (Team t : teamRepository.findAll()) {
            if (t.getLeaderId() != null) {
                managers.add(t.getLeaderId());
            }
        }
        return managers;
    }
}
