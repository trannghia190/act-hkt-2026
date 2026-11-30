package com.act.pulse.modules.auth.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Chuẩn hóa cột "Vai trò" khi import Excel — KHÔNG được nâng quyền ngoài ý muốn.
 *
 * <p>Hai lỗi thật đã xảy ra trước đây (do so khớp chuỗi):</p>
 * <ul>
 *   <li>{@code "HR_ADMIN"} chứa "ADMIN" → bị map thành {@code ADMIN} (TOÀN QUYỀN hệ
 *       thống) thay vì {@code HR_ADMIN}. Người nhập sự đến cấp quyền cao hơn mức HR.</li>
 *   <li>{@code "Quản trị nhân sự"} chứa cả "QUẢN TRỊ" lẫn "NHÂN SỰ" → tùy thứ tự
 *       kiểm tra mà ra {@code ADMIN} hoặc {@code HR_ADMIN}; phải ưu tiên "nhân sự".</li>
 * </ul>
 *
 * <p>Vai trò quản lý suy ra từ cây quản lý ({@code manager_id} / {@code teams.leader_id})
 * nên chức danh "Trưởng ..." KHÔNG được tự nâng thành quyền hệ thống.</p>
 */
class EmployeeImportRoleNormalizationTest {

    @Test
    void blankOrUnknown_isEmployee() {
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole(null));
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole(""));
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole("   "));
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole("Kỹ sư phần mềm"));
    }

    @Test
    void exactRoleCodes_areMappedVerbatim() {
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole("EMPLOYEE"));
        assertEquals("MANAGER", EmployeeImportServiceImpl.normalizeRole("MANAGER"));
        assertEquals("HR_ADMIN", EmployeeImportServiceImpl.normalizeRole("HR_ADMIN")); // file Excel cũ
        assertEquals("HR", EmployeeImportServiceImpl.normalizeRole("HR"));
        assertEquals("HR_MANAGER", EmployeeImportServiceImpl.normalizeRole("HR_MANAGER"));
        assertEquals("ADMIN", EmployeeImportServiceImpl.normalizeRole("ADMIN"));
    }

    @Test
    void hrAdminCode_isNotEscalatedToFullAdmin() {
        // LỖI CŨ: contains("ADMIN") bắt được "HR_ADMIN" → lộ quyền toàn hệ thống.
        assertEquals("HR_ADMIN", EmployeeImportServiceImpl.normalizeRole("HR_ADMIN"));
    }

    @Test
    void vietnameseRoleNames_areMappedCorrectly() {
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole("Nhân viên"));
        assertEquals("MANAGER", EmployeeImportServiceImpl.normalizeRole("Cấp Quản lý"));
        assertEquals("HR", EmployeeImportServiceImpl.normalizeRole("Nhân sự"));
        assertEquals("ADMIN", EmployeeImportServiceImpl.normalizeRole("Quản trị viên"));
    }

    @Test
    void hrTitle_winsOverGenericAdminWord() {
        // "Quản trị nhân sự" chứa CẢ "quản trị" lẫn "nhân sự" — phải ra HR
        // (quản trị nhân sự), KHÔNG phải ADMIN (toàn quyền hệ thống).
        assertEquals("HR", EmployeeImportServiceImpl.normalizeRole("Quản trị nhân sự"));
        assertEquals("HR", EmployeeImportServiceImpl.normalizeRole("Quản trị Nhân Sự"));
        // Trưởng/phó phòng là quản lý con người → hưởng phép chức vụ.
        assertEquals("HR_MANAGER", EmployeeImportServiceImpl.normalizeRole("Trưởng phòng Nhân sự"));
        assertEquals("HR_MANAGER", EmployeeImportServiceImpl.normalizeRole("Phó phòng Nhân sự"));
    }

    @Test
    void teamLeadTitle_doesNotGrantSystemManagerRole() {
        // "Trưởng nhóm" là vị trí trong cây quản lý, không phải quyền hệ thống —
        // quyền sếp đến từ manager_id / teams.leader_id.
        assertEquals("EMPLOYEE", EmployeeImportServiceImpl.normalizeRole("Trưởng nhóm"));
    }

    @Test
    void lowercaseAndMixedCase_areAccepted() {
        assertEquals("HR_ADMIN", EmployeeImportServiceImpl.normalizeRole("hr_admin"));
        assertEquals("HR", EmployeeImportServiceImpl.normalizeRole("hr"));
        assertEquals("HR_MANAGER", EmployeeImportServiceImpl.normalizeRole("hr_manager"));
        assertEquals("ADMIN", EmployeeImportServiceImpl.normalizeRole("admin"));
        assertEquals("MANAGER", EmployeeImportServiceImpl.normalizeRole("manager"));
    }
}
