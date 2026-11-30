/**
 * Tự động làm mới access token (15′) bằng refresh token (7 ngày).
 * Mọi fetch trả 401/403 sẽ thử refresh 1 lần rồi gọi lại — tránh đăng xuất giữa phiên.
 */
// Đuôi `.ts` để Node chạy thẳng file test hồi quy (tests/frontend) không cần bundler.
import { clearSession, readSession, writeSession, type StoredSession } from './authSession.ts';

type RefreshOutcome =
  | { token: string }
  /** Server từ chối refresh token (hết hạn/đã bị thu hồi) → buộc đăng nhập lại. */
  | { invalid: true }
  /** Lỗi tạm thời (mạng/5xx) — KHÔNG được coi là hết phiên. */
  | { transient: true };

let refreshing: Promise<RefreshOutcome> | null = null;

async function refreshAccessToken(): Promise<RefreshOutcome> {
  if (refreshing) return refreshing;

  const pending = (async (): Promise<RefreshOutcome> => {
    const user = readSession();
    if (!user.refreshToken) return { invalid: true };

    let res: Response;
    try {
      res = await fetch('/api/v1/auth/refresh', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: user.refreshToken }),
      });
    } catch {
      // Mất mạng đúng lúc refresh không có nghĩa là phiên hết hạn — giữ phiên
      // lại và để request gốc báo lỗi, thay vì đá người dùng ra màn đăng nhập.
      return { transient: true };
    }

    if (!res.ok) {
      // Tab/thiết bị khác có thể vừa refresh xong và đã xoay vòng token. Nếu kho
      // chung đã đổi sang cặp mới thì dùng luôn, chỉ logout khi thực sự không
      // còn token mới nào.
      const latest = readSession();
      if (latest.accessToken && latest.refreshToken && latest.refreshToken !== user.refreshToken) {
        return { token: latest.accessToken };
      }
      return { invalid: true };
    }

    const json = await res.json().catch(() => ({}));
    const data = json?.data as StoredSession | undefined;
    if (!data?.accessToken) return { invalid: true };

    // Ghi phiên mới + phát sự kiện để AuthContext đồng bộ state React. Không
    // ghi trực tiếp bằng object `user` đọc lúc đầu để tránh ghi đè chéo.
    try {
      writeSession({ ...user, ...data });
    } catch {
      // localStorage đầy/bị chặn — vẫn dùng token mới cho request này.
    }
    return { token: data.accessToken as string };
  })();

  refreshing = pending;
  pending.finally(() => {
    if (refreshing === pending) refreshing = null;
  });
  return pending;
}

let installed = false;

export function installAuthFetch(): void {
  if (installed) return;
  installed = true;
  const original = window.fetch.bind(window);

  window.fetch = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const url = typeof input === 'string' ? input : input instanceof URL ? input.toString() : input.url;
    const isApi = url.startsWith('/api/') || url.includes('/api/v1/');
    const isAuthCall = url.includes('/auth/login') || url.includes('/auth/refresh');
    // Đăng xuất chủ động: vẫn gửi token nhưng không thử refresh nếu 401.
    const isLogoutCall = url.includes('/auth/logout');

    /**
     * Gửi JWT qua X-Auth-Token, KHÔNG dùng Authorization.
     * Nhờ vậy có thể chạy sau tunnel dùng Authorization cho basic auth
     * (ngrok --basic-auth) mà không bị ghi đè header.
     */
    const withToken = (token?: string, base?: RequestInit): RequestInit => {
      const headers = new Headers(base?.headers || {});
      const auth = headers.get('Authorization');
      let t = token;
      if (!t && auth && auth.startsWith('Bearer ')) t = auth.substring(7);
      if (t) {
        headers.set('X-Auth-Token', t);
        // KHÔNG set Authorization: header này thuộc về tunnel (ngrok Basic Auth).
        // Nếu set Bearer ở đây, ngrok sẽ không thấy Basic và trả 401 → trình duyệt
        // hỏi lại user/pass liên tục. Backend đọc JWT từ X-Auth-Token.
        headers.delete('Authorization');
      }
      return { ...(base || {}), headers };
    };

    // API thường: luôn chuyển Bearer (nếu có) sang X-Auth-Token trước khi gửi.
    const prepared = isApi && !isAuthCall ? withToken(readSession().accessToken, init) : init;
    const response = await original(input as RequestInfo, prepared);
    if (!isApi || isAuthCall || isLogoutCall || (response.status !== 401 && response.status !== 403)) {
      return response;
    }

    let outcome: RefreshOutcome;
    try {
      outcome = await refreshAccessToken();
    } catch {
      outcome = { transient: true };
    }

    if ('token' in outcome) {
      return original(input as RequestInfo, withToken(outcome.token, init));
    }

    // Chỉ xoá phiên khi server khẳng định refresh token không còn hiệu lực.
    if ('invalid' in outcome) {
      clearSession();
      if (!location.pathname.startsWith('/login')) {
        location.assign('/login?expired=1');
      }
    }
    return response;
  };
}
