import React, { createContext, useContext, useState, useEffect } from 'react';
import { UserRole, AuthUser } from '../types/auth.types';
import {
  SESSION_KEY,
  SESSION_CHANGED_EVENT,
  clearSession,
  patchSession,
  readSession,
  writeSession,
  type StoredSession,
} from '../services/authSession';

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
  /** Áp dụng phiên server mới (sau đổi mật khẩu) mà không mất thông tin hồ sơ đã có. */
  applySession: (session: PasskeySession) => void;
  logout: () => void;
  updateUser: (partial: Partial<AuthUser>) => void;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<AuthUser | null>(() => {
    const saved = readSession();
    // Chưa có phiên → bắt buộc đăng nhập thật (không auto-login admin không token).
    return saved.accessToken ? (saved as unknown as AuthUser) : null;
  });

  /**
   * Một nguồn sự thật duy nhất là `localStorage` (xem `services/authSession.ts`).
   * Nghe sự kiện để đồng bộ khi interceptor refresh token, hoặc khi tab khác
   * đăng nhập/đăng xuất. Không ghi ngược state vào storage ở đây nữa — chính
   * việc đó trước đây đã ghi đè token vừa refresh bằng bản cũ.
   */
  useEffect(() => {
    const syncFromStorage = () => {
      const saved = readSession();
      setUser(saved.accessToken ? (saved as unknown as AuthUser) : null);
    };
    const onStorage = (e: StorageEvent) => {
      if (e.key === SESSION_KEY) syncFromStorage();
    };
    window.addEventListener(SESSION_CHANGED_EVENT, syncFromStorage);
    window.addEventListener('storage', onStorage);
    return () => {
      window.removeEventListener(SESSION_CHANGED_EVENT, syncFromStorage);
      window.removeEventListener('storage', onStorage);
    };
  }, []);

  /**
   * Đồng bộ lại cờ khuôn mặt từ server khi mở app. HR có thể vừa duyệt trong lúc
   * phiên này đang đóng; `localStorage` vẫn giữ cờ cũ nên header/badge báo sai
   * ("Chờ duyệt mặt" / "Chưa ĐK Mặt") dù hồ sơ đã active.
   */
  useEffect(() => {
    const token = user?.accessToken;
    if (!token) return;
    let cancelled = false;
    fetch('/api/v1/auth/profile', { headers: { Authorization: `Bearer ${token}` } })
      .then((res) => res.json())
      .then((json) => {
        const profile = json?.data;
        if (cancelled || !json?.success || !profile) return;
        setUser((prev) => {
          if (!prev) return prev;
          const next = {
            ...prev,
            faceEnrolled: profile.faceEnrolled ?? prev.faceEnrolled,
            facePending: profile.facePending ?? prev.facePending,
          };
          if (
            next.faceEnrolled === prev.faceEnrolled &&
            next.facePending === prev.facePending
          ) {
            return prev;
          }
          // patchSession đọc token mới nhất từ storage → không hạ cấp token đã refresh.
          patchSession({
            faceEnrolled: next.faceEnrolled,
            facePending: next.facePending,
          });
          return next;
        });
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [user?.accessToken]);

  const updateUser = (partial: Partial<AuthUser>) => {
    if (!user) return;
    // patchSession đọc token mới nhất từ storage → không bao giờ hạ cấp token
    // đã refresh bằng bản cũ trong state React.
    setUser(patchSession(partial as Record<string, unknown>) as unknown as AuthUser);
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
          createSession(json.data, username);
          return true;
        }
      }
    } catch (err) {
      console.warn('API login failed, falling back to local credentials', err);
    }

    return false;
  };

  /** Chuyển phiên server trả về khi ĐĂNG NHẬP (mật khẩu hoặc passkey) thành AuthUser. */
  const createSession = (authData: PasskeySession, fallbackEmail = '') => {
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
    writeSession(matchedUser as unknown as StoredSession);
  };

  /**
   * Áp dụng phiên server mới cho CHÍNH thiết bị này (sau đổi mật khẩu).
   * Server đã thu hồi mọi phiên cũ rồi cấp cặp token mới; giữ nguyên email và
   * các thông tin hồ sơ đang có vì `AuthResponse` không chứa đủ các trường đó.
   */
  const applySession = (authData: PasskeySession) => {
    const current = readSession() as Partial<AuthUser>;
    const merged = {
      ...(current as AuthUser),
      employeeCode: authData.employeeCode || current.employeeCode,
      fullName: authData.fullName ?? current.fullName,
      email: authData.email || current.email,
      role: (authData.role as UserRole) || current.role,
      managerScope: authData.managerScope ?? current.managerScope,
      avatarUrl: authData.avatarUrl ?? current.avatarUrl,
      accessToken: authData.accessToken,
      refreshToken: authData.refreshToken ?? current.refreshToken,
      faceEnrolled: authData.faceEnrolled ?? current.faceEnrolled,
      facePending: authData.facePending ?? current.facePending,
      mustChangePassword: authData.mustChangePassword ?? false,
      status: authData.status || current.status || 'ACTIVE',
    } as AuthUser;
    setUser(merged);
    writeSession(merged as unknown as StoredSession);
  };

  /** Đăng nhập bằng passkey: chữ ký đã được server verify ở bước gọi API. */
  const loginWithPasskey = (session: PasskeySession) => {
    createSession(session);
  };

  const logout = () => {
    // Thu hồi phiên phía server (best-effort) để refresh token không còn sống
    // 7 ngày sau khi người dùng đã đăng xuất.
    try {
      void fetch('/api/v1/auth/logout', { method: 'POST' }).catch(() => {});
    } catch {
      // Bỏ qua — đăng xuất cục bộ vẫn phải thành công.
    }
    setUser(null);
    clearSession();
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
        // patchSession đọc token mới nhất từ storage — không ghi đè phiên vừa refresh.
        setUser(patchSession({ managerScope: scope }) as unknown as AuthUser);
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
        applySession,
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
