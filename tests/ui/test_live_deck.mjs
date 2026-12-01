/**
 * Kiểm tra bản trình chiếu động (mockups/deck/live.html):
 *   - 11 cảnh, chuyển cảnh bằng phím mũi tên + hash
 *   - không cảnh nào tràn ra ngoài khung (trừ hiệu ứng Ken Burns có chủ ý)
 *   - 0 lỗi console
 *   - ảnh load được
 *   - ghi chú thuyết trình bật/tắt được
 *   - đếm số chạy (số liệu không còn là 0 sau khi vào cảnh)
 *
 * Chạy: node tests/ui/test_live_deck.mjs
 * Cần server: cd mockups && python3 -m http.server 8899
 */
import { chromium } from 'playwright';

const BASE = process.env.DECK_BASE || 'http://127.0.0.1:8899';
const LIVE = `${BASE}/deck/live.html`;
const SCENES = 11;

const fail = (msg) => { console.error('FAIL ' + msg); process.exitCode = 1; };
const pass = (msg) => console.log('PASS ' + msg);

const browser = await chromium.launch({ headless: true, channel: 'chromium' });
const page = await browser.newPage({ viewport: { width: 1600, height: 900 } });

const consoleErrors = [];
page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
page.on('pageerror', (e) => consoleErrors.push(String(e)));

await page.goto(LIVE, { waitUntil: 'networkidle' });
await page.waitForTimeout(700);

// ── Số cảnh ──────────────────────────────────────────────────────────────
const total = await page.locator('.scene').count();
total === SCENES ? pass(`có đúng ${SCENES} cảnh`) : fail(`cần ${SCENES} cảnh, thực tế ${total}`);

// ── Ảnh load được ───────────────────────────────────────────────────────
const broken = await page.evaluate(() =>
  Array.from(document.images).filter((i) => !i.complete || i.naturalWidth === 0).map((i) => i.getAttribute('src'))
);
broken.length === 0 ? pass('không có ảnh vỡ') : fail('ảnh vỡ: ' + JSON.stringify(broken));

// ── Từng cảnh: không tràn ra ngoài khung cảnh ────────────────────────────
// Bỏ qua .cover-visual img: Ken Burns cố ý scale > 1 nhưng bị overflow:hidden clip.
let overflowScenes = [];
for (let n = 1; n <= SCENES; n++) {
  await page.evaluate((t) => { location.hash = '#' + t; }, n);
  await page.waitForTimeout(1800);
  const r = await page.evaluate(() => {
    const sc = document.querySelector('.scene.active');
    if (!sc) return { over: 1, worst: 999 };
    const rect = sc.getBoundingClientRect();
    let over = 0, worst = 0;
    sc.querySelectorAll('*').forEach((el) => {
      if (el.closest('.cover-visual')) return;
      const b = el.getBoundingClientRect();
      if (b.width > 0 && b.bottom > rect.bottom + 3) { over++; worst = Math.max(worst, b.bottom - rect.bottom); }
    });
    return { over, worst: Math.round(worst) };
  });
  if (r.over > 0) overflowScenes.push(`cảnh ${n} (${r.worst}px)`);
}
overflowScenes.length === 0
  ? pass('không cảnh nào tràn ra ngoài khung')
  : fail('tràn ở: ' + overflowScenes.join(', '));

// ── Chuyển cảnh bằng phím mũi tên ────────────────────────────────────────
await page.goto(LIVE + '#1', { waitUntil: 'load' });
await page.waitForTimeout(700);
await page.keyboard.press('ArrowRight');
await page.waitForTimeout(700);
let idx = await page.evaluate(() => {
  const act = document.querySelector('.scene.active');
  return act ? Array.from(document.querySelectorAll('.scene')).indexOf(act) : -1;
});
idx === 1 ? pass('phím → chuyển cảnh') : fail(`phím → đang ở cảnh ${idx}, cần 1`);

await page.keyboard.press('ArrowLeft');
await page.waitForTimeout(700);
idx = await page.evaluate(() => {
  const act = document.querySelector('.scene.active');
  return act ? Array.from(document.querySelectorAll('.scene')).indexOf(act) : -1;
});
idx === 0 ? pass('phím ← quay lại') : fail(`phím ← đang ở cảnh ${idx}, cần 0`);

// ── Chỉ 1 cảnh hiện tại 1 lúc ───────────────────────────────────────────
const visibleCount = await page.evaluate(() =>
  Array.from(document.querySelectorAll('.scene')).filter((s) => getComputedStyle(s).visibility !== 'hidden').length
);
visibleCount === 1 ? pass('chỉ 1 cảnh hiện tại 1 lúc') : fail(`${visibleCount} cảnh cùng hiện`);

// ── Số đếm chạy (cảnh Kết) ──────────────────────────────────────────────
await page.evaluate(() => {
  const idx = [...document.querySelectorAll('.scene')]
    .findIndex((s) => s.dataset.title === 'Kết');
  location.hash = '#' + (idx + 1);
});
await page.waitForTimeout(2200);
const counted = await page.evaluate(() => {
  const el = document.querySelector('.scene.active .count');
  return el ? el.textContent.trim() : null;
});
counted && counted !== '0' ? pass(`số đếm chạy (giá trị = ${counted})`) : fail(`số đếm không chạy: ${counted}`);

// ── 5 lớp xác thực chuyển trạng thái ───────────────────────────────────
// Tìm theo data-title để không phụ thuộc thứ tự scene
await page.evaluate(() => {
  const idx = [...document.querySelectorAll('.scene')]
    .findIndex((s) => s.dataset.title === 'Một chạm, năm lớp');
  location.hash = '#' + (idx + 1);
});
await page.waitForTimeout(3600);
const layersPassed = await page.evaluate(() =>
  document.querySelectorAll('.scene.active #layers .layer.passed').length
);
layersPassed === 5 ? pass('5 lớp xác thực chạy hết') : fail(`mới ${layersPassed}/5 lớp chuyển trạng thái`);

// ── Ghi chú thuyết trình ─────────────────────────────────────────────────
await page.click('#btn-notes');
await page.waitForTimeout(400);
const notesOn = await page.evaluate(() => {
  const n = document.querySelector('.notes');
  return !!n && getComputedStyle(n).opacity !== '0' && n.textContent.trim().length > 20;
});
notesOn ? pass('bật được ghi chú thuyết trình') : fail('ghi chú không hiện');
await page.click('#btn-notes');

// ── Theme đổi runtime ───────────────────────────────────────────────────
await page.selectOption('#theme-pick', 'bento-studio');
await page.waitForTimeout(400);
const theme = await page.evaluate(() => document.documentElement.dataset.theme);
theme === 'bento-studio' ? pass('đổi theme runtime được') : fail(`theme = ${theme}`);

consoleErrors.length === 0 ? pass('0 lỗi console') : fail('lỗi console: ' + JSON.stringify(consoleErrors));

await browser.close();
console.log(process.exitCode ? '\n❌ Bản trình chiếu động có lỗi' : '\n✅ Bản trình chiếu động chạy đúng');
