/**
 * Nguồn sự thật duy nhất cho phiên đăng nhập trong `localStorage`.
 *
 * Vì sao cần: `authFetch` có thể làm mới token (ghi cặp access/refresh mới)
 * trong khi state React vẫn giữ bản cũ. Nếu `AuthContext` ghi lại object
 * `user` cũ xuống đây thì token mới bị đè mất; request kế tiếp dùng access
 * token đã hết hạn + refresh token đã bị server xoay vòng → bị đăng xuất.
 *
 * Mọi thay đổi phiên đi qua hàm ở đây và phát `SESSION_CHANGED_EVENT` để mọi
 * component (và tab khác qua sự kiện `storage`) đồng bộ lại state.
 */
export const SESSION_KEY = 'pulse_auth_user';
export const SESSION_CHANGED_EVENT = 'pulse:auth-session-changed';

export type StoredSession = {
  accessToken?: string;
  refreshToken?: string;
  [key: string]: unknown;
};

export function readSession(): StoredSession {
  try {
    const raw = localStorage.getItem(SESSION_KEY);
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

function notifyChanged(session: StoredSession): void {
  try {
    window.dispatchEvent(new CustomEvent(SESSION_CHANGED_EVENT, { detail: session }));
  } catch {
    // Môi trường test/không có window — bỏ qua.
  }
}

/** Ghi phiên đầy đủ (dùng khi login/refresh/đăng xuất). */
export function writeSession(session: StoredSession): StoredSession {
  localStorage.setItem(SESSION_KEY, JSON.stringify(session));
  notifyChanged(session);
  return session;
}

/**
 * Cập nhật một phần thông tin người dùng (hồ sơ, cờ khuôn mặt, managerScope…).
 *
 * Luôn đọc bản mới nhất từ storage làm nền và **bỏ qua token trong `patch`**
 * — token chỉ được thay qua `writeSession` sau khi server cấp. Nhờ vậy một
 * object `user` cũ (kèm token hết hạn) không thể đè lên phiên vừa refresh.
 */
export function patchSession(patch: Record<string, unknown>): StoredSession {
  const { accessToken: _ignoredAccess, refreshToken: _ignoredRefresh, ...safePatch } = patch;
  return writeSession({ ...readSession(), ...safePatch });
}

export function clearSession(): void {
  localStorage.removeItem(SESSION_KEY);
  notifyChanged({});
}
