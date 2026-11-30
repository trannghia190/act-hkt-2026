package com.act.pulse.common.security;

import java.util.List;
import java.util.Locale;

/**
 * Tên vai trò hệ thống và các nhóm quyền suy ra từ đó.
 *
 * <p>Hai trục tách biệt, không thay thế nhau:</p>
 * <ul>
 *   <li>{@code role} = chức vụ HR khai báo trong hồ sơ → quyết định khu vực hệ thống
 *       (HR/Admin) và phép chức vụ.</li>
 *   <li>Cây quản lý ({@link com.act.pulse.modules.auth.service.ManagerScopeService})
 *       = ai thực sự duyệt đơn và thấy menu Quản lý. Trưởng nhóm không được gán role
 *       quản lý vẫn duyệt đơn bình thường nhưng không hưởng phép chức vụ.</li>
 * </ul>
 */
public final class Roles {

    public static final String ADMIN = "ADMIN";
    public static final String EMPLOYEE = "EMPLOYEE";
    /** Chức vụ quản lý con người → hưởng phép chức vụ. */
    public static final String MANAGER = "MANAGER";
    /** Nhân sự nghiệp vụ, không phải quản lý con người. */
    public static final String HR = "HR";
    /** Trưởng/phó phòng nhân sự: quyền HR như {@link #HR} + hưởng phép chức vụ. */
    public static final String HR_MANAGER = "HR_MANAGER";
    /** Giá trị trước khi tách HR/HR_MANAGER — còn nằm trong token đã phát hành. */
    public static final String HR_LEGACY = "HR_ADMIN";

    /** Vào được toàn bộ khu vực nhân sự — HR và HR_MANAGER ngang quyền nhau. */
    public static final List<String> HR_LIKE = List.of(ADMIN, HR, HR_MANAGER, HR_LEGACY);

    /** Giá trị HR được phép gán trong hồ sơ nhân viên (HR_LEGACY chỉ để đọc dữ liệu cũ). */
    public static final List<String> ASSIGNABLE =
            List.of(EMPLOYEE, MANAGER, "EXECUTIVE", HR, HR_MANAGER, ADMIN);

    private Roles() {
    }

    public static String normalize(String role) {
        return role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isAdmin(String role) {
        return ADMIN.equals(normalize(role));
    }

    public static boolean isHrLike(String role) {
        return HR_LIKE.contains(normalize(role));
    }

    /**
     * Căn cứ DUY NHẤT để cộng phép chức vụ. Không dựa vào cây quản lý (cây thể hiện
     * quyền duyệt, không phải chức danh) và không dò từ khoá trong tên chức danh.
     */
    public static boolean isPeopleManager(String role) {
        String r = normalize(role);
        return MANAGER.equals(r) || HR_MANAGER.equals(r);
    }
}
