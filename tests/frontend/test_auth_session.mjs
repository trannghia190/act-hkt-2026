/**
 * Hồi quy luồng phiên đăng nhập (không cần backend/frontend đang chạy).
 *
 * Bối cảnh lỗi: access token 15′ được refresh ngầm qua `authFetch`, nhưng
 * `AuthContext` giữ một bản `user` cũ trong state và ghi đè `localStorage`
 * bằng bản cũ đó (khi mở trang Hồ sơ, lưu hồ sơ…). Token mới bị mất → request
 * kế tiếp dùng access token hết hạn + refresh token đã bị server xoay vòng →
 * người dùng bị đá ra `/login?expired=1`.
 *
 * Test này khoá lại các hành vi:
 *   1. Refresh ghi token mới; cập nhật hồ sơ sau đó KHÔNG được ghi đè token.
 *   2. Tab khác vừa rotate token thì request được thử lại, không bị đăng xuất.
 *   3. Lỗi mạng lúc refresh KHÔNG xoá phiên.
 *   4. Refresh token bị server từ chối thì mới xoá phiên + chuyển /login?expired=1.
 *
 * Chạy: node --experimental-strip-types tests/frontend/test_auth_session.mjs
 */
import assert from 'node:assert/strict';
import { installAuthFetch } from '../../hkt/frontend/src/services/authFetch.ts';
import { patchSession, readSession, writeSession } from '../../hkt/frontend/src/services/authSession.ts';

// --- Polyfill môi trường trình duyệt tối thiểu -------------------------------
const storage = new Map();
globalThis.localStorage = {
  getItem: (k) => (storage.has(k) ? storage.get(k) : null),
  setItem: (k, v) => { storage.set(k, String(v)); },
  removeItem: (k) => { storage.delete(k); },
  clear: () => storage.clear(),
};

const redirects = [];
globalThis.location = {
  pathname: '/account/profile',
  assign: (url) => redirects.push(url),
};

// Node: `window` phải trùng globalThis để authFetch gọi được `fetch` trần
// (trong trình duyệt `window === globalThis`).
const eventTarget = new EventTarget();
globalThis.addEventListener = eventTarget.addEventListener.bind(eventTarget);
globalThis.removeEventListener = eventTarget.removeEventListener.bind(eventTarget);
globalThis.dispatchEvent = eventTarget.dispatchEvent.bind(eventTarget);
globalThis.window = globalThis;

let fetchImpl = async () => { throw new Error('unexpected fetch'); };
globalThis.fetch = (input, init) => fetchImpl(input, init);

installAuthFetch();

// --- Helpers ----------------------------------------------------------------
const jsonResponse = (status, body = {}) => ({
  status,
  ok: status >= 200 && status < 300,
  json: async () => body,
  headers: new Headers(),
});
const tokenOf = (init) => new Headers(init?.headers || {}).get('X-Auth-Token');
const request = () => window.fetch('/api/v1/profile', { headers: { 'Content-Type': 'application/json' } });

let failed = 0;
async function check(name, fn) {
  storage.clear();
  redirects.length = 0;
  try {
    await fn();
    console.log('PASS ' + name);
  } catch (e) {
    failed += 1;
    console.error('FAIL ' + name + ' — ' + e.message);
  }
}

// --- 1. Token mới không bị ghi đè bởi bản user cũ ---------------------------
await check('refresh ghi token mới; cập nhật hồ sơ sau đó giữ nguyên token', async () => {
  writeSession({ accessToken: 'A1', refreshToken: 'R1', employeeCode: 'ACT001', fullName: 'Cũ', role: 'EMPLOYEE' });

  fetchImpl = async (input, init) => {
    const url = String(input);
    const token = tokenOf(init);
    if (url.includes('/auth/refresh')) {
      assert.equal(JSON.parse(init.body).refreshToken, 'R1');
      return jsonResponse(200, {
        success: true,
        data: { accessToken: 'A2', refreshToken: 'R2', employeeCode: 'ACT001', role: 'EMPLOYEE' },
      });
    }
    if (token === 'A2') return jsonResponse(200, { success: true, data: {} });
    return jsonResponse(401, {});
  };

  const res = await request();
  assert.equal(res.status, 200, 'request phải được thử lại bằng token mới');
  assert.equal(readSession().accessToken, 'A2');
  assert.equal(readSession().refreshToken, 'R2');

  // Đây là đường đi của AuthContext.updateUser (mở trang Hồ sơ, lưu hồ sơ…).
  patchSession({ fullName: 'Mới' });
  assert.equal(readSession().fullName, 'Mới');
  assert.equal(readSession().accessToken, 'A2', 'access token mới bị ghi đè');
  assert.equal(readSession().refreshToken, 'R2', 'refresh token mới bị ghi đè');

  // Kể cả khi caller lỡ truyền kèm token cũ, patchSession phải bỏ qua token.
  patchSession({ fullName: 'Mới 2', accessToken: 'A1', refreshToken: 'R1' });
  assert.equal(readSession().accessToken, 'A2');
  assert.equal(readSession().refreshToken, 'R2');
  assert.equal(redirects.length, 0);
});

// --- 2. Tab khác vừa rotate token -------------------------------------------
await check('tab khác vừa rotate token thì thử lại request, không đăng xuất', async () => {
  writeSession({ accessToken: 'B1', refreshToken: 'S1', employeeCode: 'ACT001' });

  fetchImpl = async (input, init) => {
    const url = String(input);
    if (url.includes('/auth/refresh')) {
      // Mô phỏng tab khác refresh xong và ghi cặp mới vào kho chung.
      writeSession({ accessToken: 'B2', refreshToken: 'S2', employeeCode: 'ACT001' });
      return jsonResponse(400, { success: false, message: 'Phiên cũ đã được xoay vòng' });
    }
    if (tokenOf(init) === 'B2') return jsonResponse(200, { success: true, data: {} });
    return jsonResponse(401, {});
  };

  const res = await request();
  assert.equal(res.status, 200);
  assert.equal(readSession().accessToken, 'B2');
  assert.equal(redirects.length, 0, 'không được chuyển về /login');
});

// --- 3. Lỗi mạng lúc refresh -------------------------------------------------
await check('lỗi mạng lúc refresh giữ nguyên phiên', async () => {
  writeSession({ accessToken: 'C1', refreshToken: 'T1', employeeCode: 'ACT001' });

  fetchImpl = async (input) => {
    if (String(input).includes('/auth/refresh')) throw new TypeError('network down');
    return jsonResponse(401, {});
  };

  const res = await request();
  assert.equal(res.status, 401, 'trả lỗi 401 cho caller, không retry khi chưa có token mới');
  assert.equal(readSession().refreshToken, 'T1', 'không được xoá phiên');
  assert.equal(redirects.length, 0, 'không được chuyển về /login');
});

// --- 4. Refresh token thực sự bị từ chối -------------------------------------
await check('refresh token bị từ chối thì xoá phiên và chuyển /login?expired=1', async () => {
  writeSession({ accessToken: 'D1', refreshToken: 'U1', employeeCode: 'ACT001' });

  fetchImpl = async (input) => {
    if (String(input).includes('/auth/refresh')) return jsonResponse(400, { success: false });
    return jsonResponse(401, {});
  };

  const res = await request();
  assert.equal(res.status, 401);
  assert.equal(storage.size, 0, 'phiên phải bị xoá');
  assert.deepEqual(redirects, ['/login?expired=1']);
});

if (failed > 0) {
  console.error(`\n${failed} test FAIL`);
  process.exit(1);
}
console.log('\nTất cả test phiên đăng nhập PASS');
