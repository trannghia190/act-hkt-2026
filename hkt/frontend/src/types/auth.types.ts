/**
 * `HR_ADMIN` là giá trị cũ còn trong token đã phát hành — không gán mới, chỉ đọc.
 * Nhãn hiển thị và các nhóm quyền suy ra nằm ở `utils/roles.ts`.
 */
export type UserRole = 'ADMIN' | 'HR' | 'HR_MANAGER' | 'HR_ADMIN' | 'MANAGER' | 'EMPLOYEE' | 'EXECUTIVE';

export interface AuthUser {
  employeeCode: string;
  fullName: string;
  email: string;
  role: UserRole;
  /**
   * Có phạm vi quản lý hay không — suy ra từ cây quản lý (có cấp dưới trực tiếp hoặc
   * dẫn nhóm), KHÔNG phải từ `role`. Một HR vừa là trưởng phòng (`role=HR_ADMIN`)
   * vẫn có `managerScope=true` và vẫn thấy nhóm menu Quản lý.
   */
  managerScope?: boolean;
  department?: string;
  team?: string;
  avatarUrl?: string;
  accessToken?: string;
  refreshToken?: string;
  faceEnrolled?: boolean;
  facePending?: boolean;
  hasPasskey?: boolean;
  mustChangePassword?: boolean;
  status?: string;
}

export interface SmtpConfigPayload {
  host: string;
  port: number;
  username: string;
  password?: string;
}

export interface SmtpStatusResponse {
  configured: boolean;
  senderEmail: string;
  defaultHost: string;
  defaultPort: number;
}
