import type { UserRole } from '../types/auth.types';

/**
 * Nguồn duy nhất về vai trò ở frontend.
 *
 * Hệ thống có 2 trục tách biệt, đừng dùng lẫn:
 *  - `role`      = chức vụ HR khai trong hồ sơ → mở khu vực Nhân sự / Admin.
 *  - `managerScope` (server suy ra từ cây quản lý) → mở nhóm menu Quản lý.
 * Trưởng nhóm chỉ có `managerScope` chứ không mang role MANAGER, và trưởng phòng
 * nhân sự mang role HR_MANAGER nhưng chỉ thấy menu Quản lý khi thật sự có cấp dưới.
 */

export const ROLE_LABELS: Record<string, string> = {
  EMPLOYEE: 'Nhân viên',
  MANAGER: 'Quản lý',
  EXECUTIVE: 'Ban điều hành',
  HR: 'Nhân sự',
  HR_MANAGER: 'Trưởng/phó phòng Nhân sự',
  // Token cũ phát hành trước khi tách HR/HR_MANAGER — vẫn đọc được, không gán mới.
  HR_ADMIN: 'Nhân sự (vai trò cũ)',
  ADMIN: 'Quản trị viên',
};

/** 5 vai trò HR được phép gán trong Hồ sơ nhân viên (khớp `Roles.ASSIGNABLE`). */
export const ROLE_OPTIONS: { value: UserRole; label: string }[] = [
  { value: 'EMPLOYEE', label: 'Nhân viên (EMPLOYEE)' },
  { value: 'MANAGER', label: 'Quản lý (MANAGER)' },
  { value: 'HR', label: 'Nhân sự (HR)' },
  { value: 'HR_MANAGER', label: 'Trưởng/phó phòng Nhân sự (HR_MANAGER)' },
  { value: 'ADMIN', label: 'Quản trị viên (ADMIN)' },
];

export function roleLabel(role?: string | null): string {
  if (!role) return '—';
  const key = role.trim().toUpperCase();
  return ROLE_LABELS[key] || key;
}

export function isAdmin(role?: string | null): boolean {
  return (role || '').trim().toUpperCase() === 'ADMIN';
}

/** Thuộc khu vực nhân sự (HR, HR_MANAGER, ADMIN) — khớp `Roles.isHrLike` ở backend. */
export function isHrLike(role?: string | null): boolean {
  return ['ADMIN', 'HR', 'HR_MANAGER', 'HR_ADMIN'].includes((role || '').trim().toUpperCase());
}

/** Vai trò mang quyền quản lý trong hệ thống (không đồng nghĩa có cấp dưới thật). */
export function isManagerRole(role?: string | null): boolean {
  return ['MANAGER', 'HR_MANAGER'].includes((role || '').trim().toUpperCase());
}

/**
 * Người dùng có thấy nhóm menu Quản lý không.
 * Cờ `managerScope` do server suy ra từ cây quản lý; role=MANAGER vẫn giữ menu
 * như trước để HR gán quyền không bị mất khi cây chưa kịp có cấp dưới.
 */
export function hasManagerMenu(role?: string | null, managerScope?: boolean): boolean {
  return !!managerScope || (role || '').trim().toUpperCase() === 'MANAGER';
}
