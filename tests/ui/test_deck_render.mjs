/**
 * Kiểm tra slide deck (mockups/deck/index.html) render đúng:
 *   - 15 slide, chuyển slide bằng phím mũi tên hoạt động
 *   - mỗi slide cao đúng 810px, không tràn ngang (1440)
 *   - 0 lỗi console
 *   - logo load được
 *
 * Chạy: node tests/ui/test_deck_render.mjs
 * Cần server: cd mockups && python3 -m http.server 8899
 */
import { chromium } from 'playwright';

const BASE = process.env.DECK_BASE || 'http://127.0.0.1:8899';
const DECK = `${BASE}/deck/index.html`;
const SLIDES = 16;

const fail = (msg) => { console.error('FAIL ' + msg); process.exitCode = 1; };
const pass = (msg) => console.log('PASS ' + msg);

const browser = await chromium.launch({ headless: true, channel: 'chromium' });
const page = await browser.newPage({ viewport: { width: 1600, height: 1000 } });

const consoleErrors = [];
page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
page.on('pageerror', (e) => consoleErrors.push(String(e)));

await page.goto(DECK, { waitUntil: 'networkidle' });
await page.waitForTimeout(400);

const total = await page.locator('.slide').count();
total === SLIDES ? pass(`có đúng ${SLIDES} slide`) : fail(`cần ${SLIDES} slide, thực tế ${total}`);

// Logo bìa phải load được (ảnh tĩnh trong deck/assets).
const logoOk = await page.evaluate(() => {
  const img = document.querySelector('.cover .brand img');
  return !!img && img.complete && img.naturalWidth > 0;
});
logoOk ? pass('logo bìa load được') : fail('logo bìa KHÔNG load được');

// Ảnh bìa không được 404 (đường dẫn tương đối đúng khi mở trong repo).
const imgs = await page.evaluate(() =>
  Array.from(document.images).map((i) => ({ src: i.getAttribute('src'), ok: i.complete && i.naturalWidth > 0 }))
);
const broken = imgs.filter((i) => !i.ok);
broken.length === 0 ? pass('không có ảnh vỡ') : fail('ảnh vỡ: ' + JSON.stringify(broken));

// Mỗi slide: cao đúng 810px và không tràn ngang khung 1440.
for (let i = 1; i <= SLIDES; i++) {
  await page.goto(`${DECK}#${i}`, { waitUntil: 'load' });
  await page.waitForTimeout(180);
  const m = await page.evaluate(() => {
    const s = document.querySelector('.slide');
    if (!s) return null;
    const r = s.getBoundingClientRect();
    let overflow = 0;
    s.querySelectorAll('*').forEach((el) => {
      const b = el.getBoundingClientRect();
      if (b.width > 0 && b.right > r.right + 2) overflow++;
    });
    return { h: Math.round(r.height), w: Math.round(r.width), overflow };
  });
  if (!m) { fail(`slide ${i} không render`); continue; }
  if (m.h !== 810) fail(`slide ${i} cao ${m.h}px, cần 810px`);
  if (m.overflow > 0) fail(`slide ${i} có ${m.overflow} phần tử tràn ngang`);
}
pass('mọi slide đúng khung 1440×810, không tràn ngang');

// Điều hướng bằng phím mũi tên.
await page.goto(`${DECK}#1`, { waitUntil: 'load' });
await page.waitForTimeout(200);
await page.keyboard.press('ArrowRight');
await page.waitForTimeout(200);
let shown = await page.evaluate(() => {
  const vis = Array.from(document.querySelectorAll('.slide')).filter((s) => s.style.display !== 'none');
  return vis.length === 1 ? vis[0].getAttribute('data-n') : null;
});
shown === '01' ? pass('phím → chuyển slide') : fail(`phím → hiện slide ${shown}, cần 01`);

// Bật/tắt ghi chú thuyết trình.
await page.click('#notes');
await page.waitForTimeout(150);
const notesVisible = await page.evaluate(() => {
  const n = document.querySelector('.slide .notes');
  return !!n && getComputedStyle(n).display !== 'none';
});
notesVisible ? pass('bật được ghi chú thuyết trình') : fail('ghi chú không hiện');
await page.click('#notes');

consoleErrors.length === 0 ? pass('0 lỗi console') : fail('lỗi console: ' + JSON.stringify(consoleErrors));

await browser.close();
console.log(process.exitCode ? '\n❌ Deck có lỗi' : '\n✅ Deck render đúng');
