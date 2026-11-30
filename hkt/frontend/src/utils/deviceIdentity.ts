import { getDeviceFingerprint } from './deviceFingerprint';

/**
 * Định danh thiết bị phía client — ba lớp, mỗi lớp một vai trò:
 *
 * - `deviceKey`: chuỗi ngẫu nhiên 128-bit sinh một lần, lưu nguyên trên browser profile
 *   (localStorage + cookie dự phòng). Ổn định qua cập nhật trình duyệt, gần như không thể
 *   trùng giữa hai máy → là khoá định danh chính. Một key chỉ thuộc đúng một tài khoản.
 * - `hardwareFingerprint`: chữ ký cấu hình phần cứng KHÔNG phụ thuộc trình duyệt, dùng để
 *   phát hiện "cùng máy nhưng xoá storage / đổi browser". Không dùng để chặn chấm công.
 * - `legacyFingerprint`: công thức cũ (UA + màn hình) — chỉ gửi kèm để server tự nhận lại
 *   thiết bị đã đăng ký trước bản nâng cấp, không bắt nhân viên đăng ký lại.
 */

const LS_KEY = 'pulse.deviceKey.v1';
const COOKIE_KEY = 'pulse_device_key';
const KEY_PATTERN = /^dev-[0-9a-f]{32}$/;

const randomKey = (): string => {
  const bytes = new Uint8Array(16);
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    crypto.getRandomValues(bytes);
  } else {
    for (let i = 0; i < bytes.length; i += 1) bytes[i] = Math.floor(Math.random() * 256);
  }
  return `dev-${Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')}`;
};

const readCookie = (): string | null => {
  try {
    const hit = document.cookie.split('; ').find((c) => c.startsWith(`${COOKIE_KEY}=`));
    const value = hit ? decodeURIComponent(hit.slice(COOKIE_KEY.length + 1)) : '';
    return KEY_PATTERN.test(value) ? value : null;
  } catch {
    return null;
  }
};

const writeCookie = (key: string): void => {
  try {
    const secure = window.location.protocol === 'https:' ? '; Secure' : '';
    document.cookie = `${COOKIE_KEY}=${encodeURIComponent(key)}; Max-Age=31536000; Path=/; SameSite=Lax${secure}`;
  } catch {
    /* cookie bị chặn — localStorage vẫn đủ dùng */
  }
};

let cachedKey: string | null = null;

/**
 * Device key của browser profile hiện tại. Nếu một lớp lưu trữ bị xoá, lớp còn lại tự
 * phục hồi — và mọi lần đọc đều ghi lại để cả hai lớp luôn đồng bộ.
 */
export const getDeviceKey = (): string => {
  if (cachedKey) return cachedKey;

  let key: string | null = null;
  try {
    key = localStorage.getItem(LS_KEY);
  } catch {
    /* storage bị chặn */
  }
  if (!key || !KEY_PATTERN.test(key)) key = readCookie();
  if (!key) key = randomKey();

  cachedKey = key;
  try {
    localStorage.setItem(LS_KEY, key);
  } catch {
    /* storage bị chặn */
  }
  writeCookie(key);
  return key;
};

/** GPU renderer — tín hiệu phân biệt máy mạnh nhất mà vẫn dùng được trên cả 3 browser. */
const gpuSignature = (): string => {
  try {
    const canvas = document.createElement('canvas');
    const gl = (canvas.getContext('webgl') || canvas.getContext('experimental-webgl')) as WebGLRenderingContext | null;
    if (!gl) return '';
    const ext = gl.getExtension('WEBGL_debug_renderer_info');
    const vendor = ext ? String(gl.getParameter(ext.UNMASKED_VENDOR_WEBGL)) : String(gl.getParameter(gl.VENDOR));
    const renderer = ext ? String(gl.getParameter(ext.UNMASKED_RENDERER_WEBGL)) : String(gl.getParameter(gl.RENDERER));
    return `${vendor}|${renderer}`.replace(/\s+/g, ' ').trim();
  } catch {
    return '';
  }
};

/** Hash 64-bit (hai accumulator độc lập) — đủ để đối chiếu, không cần bảo mật. */
const hash64 = (raw: string): string => {
  let h1 = 0x811c9dc5;
  let h2 = 0x01000193;
  for (let i = 0; i < raw.length; i += 1) {
    const c = raw.charCodeAt(i);
    h1 = Math.imul(h1 ^ c, 16777619) >>> 0;
    h2 = Math.imul(h2 + c, 2246822519) >>> 0;
  }
  return h1.toString(16).padStart(8, '0') + h2.toString(16).padStart(8, '0');
};

/**
 * Chữ ký cấu hình phần cứng, **không** chứa User-Agent hay phiên bản trình duyệt: hai
 * browser khác nhau trên cùng một máy (Chrome/Safari/private mode) ra cùng giá trị.
 */
let cachedHardwareFingerprint: string | null = null;

export const getHardwareFingerprint = (): string => {
  // Cache để không tạo WebGL context mới mỗi lần chấm công (trình duyệt giới hạn ~16 context).
  if (cachedHardwareFingerprint) return cachedHardwareFingerprint;
  const nav = navigator as Navigator & { deviceMemory?: number };
  const raw = [
    `${screen.width}x${screen.height}x${screen.colorDepth}`,
    Intl.DateTimeFormat().resolvedOptions().timeZone,
    nav.platform || '',
    String(nav.hardwareConcurrency || ''),
    String(nav.deviceMemory || ''),
    (nav.languages || [nav.language]).filter(Boolean).join(','),
    String(nav.maxTouchPoints || 0),
    gpuSignature(),
  ].join('|');
  cachedHardwareFingerprint = `hw-${hash64(raw)}`;
  return cachedHardwareFingerprint;
};

let cachedLegacyFingerprint: string | null = null;

/** Fingerprint kiểu cũ — chỉ dùng cho giai đoạn chuyển đổi. */
export const getLegacyFingerprint = (): string => {
  if (!cachedLegacyFingerprint) cachedLegacyFingerprint = getDeviceFingerprint();
  return cachedLegacyFingerprint;
};
