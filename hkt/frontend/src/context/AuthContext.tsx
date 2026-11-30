import React, { createContext, useContext, useState, useEffect } from 'react';
import { UserRole, AuthUser } from '../types/auth.types';

export type { UserRole, AuthUser };

/** Phiên do server trả về khi đăng nhập bằng passkey (cùng shape /auth/login). */
export interface PasskeySession {
  accessToken: string;
  refreshToken?: string;
  employeeCode: string;
  fullName?: string;
  email?: string;
  role: string;
  /** Có phạm vi quản lý hay không (suy ra từ cây quản lý, không phải từ role). */
  managerScope?: boolean;
  avatarUrl?: string;
  faceEnrolled?: boolean;
  facePending?: boolean;
  mustChangePassword?: boolean;
  status?: string;
}

interface AuthContextType {
  user: AuthUser | null;
  isAuthenticated: boolean;
  login: (username: string, password: string) => Promise<boolean>;
  loginWithPasskey: (session: PasskeySession) => void;
  logout: () => void;
  updateUser: (partial: Partial<AuthUser>) => void;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

const STORAGE_KEY = 'pulse_auth_user';

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<AuthUser | null>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) return JSON.parse(saved);
    } catch (e) {
      console.error('Failed to load user from localStorage', e);
    }
    // Chưa có phiên → bắt buộc đăng nhập thật (không auto-login admin không token).
    return null;
  });

  useEffect(() => {
    if (user) {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(user));
    } else {
      localStorage.removeItem(STORAGE_KEY);
    }
  }, [user]);

  const updateUser = (partial: Partial<AuthUser>) => {
    setUser(prev => {
      if (!prev) return null;
      const updated = { ...prev, ...partial };
      localStorage.setItem(STORAGE_KEY, JSON.stringify(updated));
      return updated;
    });
  };

  const login = async (username: string, password: string): Promise<boolean> => {
    // Đăng nhập thật qua API — không dùng tài khoản preset thiếu token.
    // Try API login
    try {
      const response = await fetch('/api/v1/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ employeeCodeOrEmail: username.trim(), password }),
      });

      if (response.ok) {
        const json = await response.json();
        if (json.success && json.data?.accessToken && json.data?.employeeCode) {
          applySession(json.data, username);
          return true;
        }
      }
    } catch (err) {
      console.warn('API login failed, falling back to local credentials', err);
    }

    return false;
  };

  /** Chuyển phiên server trả về (mật khẩu hoặc passkey) thành AuthUser và lưu localStorage. */
  const applySession = (authData: PasskeySession, fallbackEmail = '') => {
    const matchedUser: AuthUser = {
      employeeCode: authData.employeeCode,
      fullName: authData.fullName,
      email: authData.email || (fallbackEmail.includes('@')
        ? fallbackEmail
        : `${authData.employeeCode.toLowerCase()}@act-corp.internal`),
      role: authData.role as UserRole,
      managerScope: authData.managerScope ?? false,
      avatarUrl: authData.avatarUrl,
      accessToken: authData.accessToken,
      refreshToken: authData.refreshToken,
      faceEnrolled: authData.faceEnrolled ?? false,
      facePending: authData.facePending ?? false,
      mustChangePassword: authData.mustChangePassword ?? false,
      status: authData.status || 'ACTIVE',
    };
    setUser(matchedUser);
    localStorage.setItem(STORAGE_KEY, JSON.stringify(matchedUser));
  };

  /** Đăng nhập bằng passkey: chữ ký đã được server verify ở bước gọi API. */
  const loginWithPasskey = (session: PasskeySession) => {
    applySession(session);
  };

  const logout = () => {
    setUser(null);
    localStorage.removeItem(STORAGE_KEY);
  };

  /**
   * Đồng bộ cờ `managerScope` từ server cho phiên đã lưu trong localStorage.
   * Phiên cũ (đăng nhập trước khi có cờ này) không có `managerScope` → gọi /auth/me
   * để lấy đúng phạm vi quản lý, tránh hiển thị sai menu.
   */
  useEffect(() => {
    if (!user || user.managerScope !== undefined) return;
    let cancelled = false;
    (async () => {
      try {
        const res = await fetch('/api/v1/auth/me');
        if (!res.ok) return;
        const json = await res.json();
        const scope = json?.data?.managerScope;
        if (cancelled || typeof scope !== 'boolean') return;
        setUser(prev => {
          if (!prev) return null;
          const updated = { ...prev, managerScope: scope };
          localStorage.setItem(STORAGE_KEY, JSON.stringify(updated));
          return updated;
        });
      } catch {
        // Không sửa được thì giữ nguyên — fallback theo role vẫn cho menu hợp lý.
      }
    })();
    return () => { cancelled = true; };
  }, [user]);

  return (
    <AuthContext.Provider
      value={{
        user,
        isAuthenticated: !!user,
        login,
        loginWithPasskey,
        logout,
        updateUser,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
