"""Kiểm tra cấu hình ngày lễ (1 ngày + nhiều ngày) được áp dụng thật vào:
   lịch công cá nhân, đơn nghỉ phép (trừ quỹ), WFH quota, bảng công HR S15, và khi xóa lễ thì trả lại ngày làm việc.
   Chạy: python3 tests/api/test_holiday_application.py
"""
import json, urllib.request, urllib.error, sys, subprocess

B = 'http://localhost:8080/api/v1'
HOLIDAY_NAME = 'ZZ Holiday Apply 2026-12'
LEAVE_START, LEAVE_END = '2026-12-07', '2026-12-11'   # Mon–Fri
HOL_START, HOL_END = '2026-12-08', '2026-12-10'       # Tue–Thu (3 ngày)
MONTH = '2026-12'


def call(method, path, token=None, body=None, expect=None):
    req = urllib.request.Request(B + path, method=method)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    data = json.dumps(body).encode() if body is not None else None
    try:
        r = urllib.request.urlopen(req, data=data, timeout=20)
        code, js = r.status, json.loads(r.read() or b'{}')
    except urllib.error.HTTPError as e:
        code, js = e.code, json.loads(e.read() or b'{}')
    if expect and code != expect:
        print(f"FAIL {method} {path}: want {expect} got {code} {str(js)[:300]}")
        sys.exit(1)
    return code, js


def login(code):
    c, j = call('POST', '/auth/login', body={'employeeCodeOrEmail': code, 'password': '123456'}, expect=200)
    return j['data']['accessToken']


def check(name, cond, extra=''):
    print(('PASS ' if cond else 'FAIL ') + name + ((' — ' + str(extra)[:400]) if extra and not cond else ''))
    if not cond:
        sys.exit(1)


def psql(sql):
    return subprocess.run(
        ['psql', '-h', '127.0.0.1', '-U', subprocess.check_output(['whoami']).decode().strip(),
         '-d', 'pulse_db', '-tAc', sql], capture_output=True, text=True).stdout.strip()


def cleanup():
    psql("delete from holidays where name like 'ZZ Holiday Apply%'")
    # Xóa sổ phép trước requests để không bỏ sót bút toán ADJUST do đối soát sinh ra.
    psql("delete from leave_ledger where request_id in "
         "(select id from requests where reason like 'ZZ holiday apply%')")
    psql("delete from leave_ledger where reason like '%ZZ Holiday Apply 2026-12%'")
    psql("delete from requests where reason like 'ZZ holiday apply%'")


cleanup()
H = login('01HR')
E = login('137ACT')   # nhân viên nghỉ phép
W = login('138ACT')   # nhân viên WFH
E2 = login('ACT0042')  # nhân viên nghỉ trọn ngày lễ

# ── Thêm kỳ lễ 3 ngày 08–10/12/2026 ─────────────────────────────
c, j = call('POST', '/admin/holidays', H,
            {'name': HOLIDAY_NAME, 'holidayDate': HOL_START, 'endDate': HOL_END, 'isPaid': True}, expect=200)
check('Tạo kỳ lễ 3 ngày', j['data']['endDate'] == HOL_END)

# ── 1. Lịch công cá nhân ───────────────────────────────────────
c, j = call('GET', f'/attendance/my-timesheet?month={MONTH}', E, expect=200)
d = j['data']
hol_days = [x for x in d['days'] if x.get('isHoliday')]
check('Lịch cá nhân: holidayDays = 3', d.get('holidayDays') == 3, d.get('holidayDays'))
check('Lịch cá nhân: đủ 3 ngày 08–10/12 là NL', sorted(x['date'] for x in hol_days) ==
      ['2026-12-08', '2026-12-09', '2026-12-10'], [x['date'] for x in hol_days])
check('Lịch cá nhân: ngày lễ gắn ký hiệu NL', all(x['symbol'] == 'NL' for x in hol_days))
check('Lịch cá nhân: standardDays loại ngày lễ (23−3=20)', d.get('standardDays') == 20, d.get('standardDays'))

# ── 2. Đơn nghỉ phép 07–11/12 chỉ tính 2 ngày làm việc ─────────
c, j = call('POST', '/requests', E, {'type': 'LEAVE', 'leaveType': 'AL',
                                     'workDate': LEAVE_START, 'endDate': LEAVE_END,
                                     'reason': 'ZZ holiday apply leave', 'payload': '{}'})
check('Tạo đơn nghỉ 5 ngày lịch', c in (200, 201), str(j)[:200])
leave_id = j['data']['id']
c, j = call('GET', f'/requests/{leave_id}', E, expect=200)
check('Đơn nghỉ trừ đúng 2 ngày làm việc (bỏ 3 ngày lễ)', j['data']['durationText'] == '2.0 ngày làm việc',
      j['data']['durationText'])
call('POST', f'/requests/{leave_id}/approve', H, {'comment': 'ZZ holiday apply'}, expect=200)
ledger = psql("select coalesce(sum(amount),0) from leave_ledger where user_id="
              "(select id from users where employee_code='137ACT') "
              "and reason like 'Duyệt đơn nghỉ AL ngày 2026-12-07%'")
check('Duyệt đơn: quỹ phép chỉ trừ 2 ngày', float(ledger) == -2.0, ledger)

c, j = call('GET', f'/attendance/my-timesheet?month={MONTH}', E, expect=200)
days = {x['date']: x for x in j['data']['days']}
check('Bảng công: 07 & 11/12 là AL', days['2026-12-07']['symbol'].startswith('AL')
      and days['2026-12-11']['symbol'].startswith('AL'), [days['2026-12-07'], days['2026-12-11']])
check('Bảng công: ngày lễ không bị đè bởi đơn nghỉ',
      all(days[d0]['symbol'] == 'NL' for d0 in ('2026-12-08', '2026-12-09', '2026-12-10')),
      [days[d0] for d0 in ('2026-12-08', '2026-12-09', '2026-12-10')])

# ── 3. WFH: quota tuần tính ngày làm việc, bỏ ngày lễ ─────────
c, j = call('POST', '/requests', W, {'type': 'WFH', 'workDate': LEAVE_START, 'endDate': LEAVE_END,
                                     'reason': 'ZZ holiday apply wfh', 'payload': '{}'})
check('WFH 5 ngày lịch nhưng chỉ 2 ngày làm việc → không vượt quota 2/tuần', c in (200, 201), str(j)[:300])
wfh_id = j['data']['id']
c, j = call('GET', f'/requests/{wfh_id}', W, expect=200)
check('WFH hiển thị 2.0 ngày làm việc', j['data']['durationText'] == '2.0 ngày làm việc', j['data']['durationText'])
call('POST', f'/requests/{wfh_id}/approve', H, {'comment': 'ZZ holiday apply'}, expect=200)
c, j = call('GET', f'/attendance/my-timesheet?month={MONTH}', W, expect=200)
days = {x['date']: x for x in j['data']['days']}
check('Bảng công WFH: 07 & 11/12 là R', days['2026-12-07']['symbol'].startswith('R')
      and days['2026-12-11']['symbol'].startswith('R'), [days['2026-12-07'], days['2026-12-11']])
check('Bảng công WFH: 08–10/12 vẫn là NL', all(days[d0]['symbol'] == 'NL'
      for d0 in ('2026-12-08', '2026-12-09', '2026-12-10')))

# ── 3b. Đơn nghỉ rơi hoàn toàn vào ngày lễ → 0 ngày, không trừ quỹ ──
c, j = call('POST', '/requests', E2, {'type': 'LEAVE', 'leaveType': 'AL',
                                     'workDate': HOL_START, 'endDate': HOL_END,
                                     'reason': 'ZZ holiday apply leave2', 'payload': '{}'})
check('Tạo đơn nghỉ trọn ngày lễ 08–10/12', c in (200, 201), str(j)[:200])
leave2_id = j['data']['id']
c, j = call('GET', f'/requests/{leave2_id}', E2, expect=200)
check('Đơn nghỉ trọn ngày lễ = 0.0 ngày làm việc', j['data']['durationText'] == '0.0 ngày làm việc',
      j['data']['durationText'])
call('POST', f'/requests/{leave2_id}/approve', H, {'comment': 'ZZ holiday apply'}, expect=200)
ledger = psql("select coalesce(sum(amount),0) from leave_ledger where user_id="
              "(select id from users where employee_code='ACT0042') "
              "and reason like 'Duyệt đơn nghỉ AL ngày 2026-12-08%'")
check('Duyệt đơn trọn ngày lễ: không trừ quỹ phép', ledger in ('', '0'), ledger)
c, j = call('GET', f'/attendance/my-timesheet?month={MONTH}', E2, expect=200)
days = {x['date']: x for x in j['data']['days']}
check('Đơn trọn ngày lễ không đè ký hiệu NL', all(days[d0]['symbol'] == 'NL'
      for d0 in ('2026-12-08', '2026-12-09', '2026-12-10')))

# ── 4. Bảng công HR S15 ───────────────────────────────────────
c, j = call('GET', f'/timesheets?month={MONTH}', H, expect=200)
row = next((r for r in j['data']['rows'] if r.get('employeeCode') == '137ACT'), None)
check('S15 có dòng nhân viên', row is not None)
check('S15: standardDays trừ 3 ngày lễ (20)', row.get('standardDays') == 20, row.get('standardDays'))
check('S15: holidayDates trả đủ 3 ngày lễ để UI tô màu cột',
      sorted(j['data'].get('holidayDates') or []) == ['2026-12-08', '2026-12-09', '2026-12-10'],
      j['data'].get('holidayDates'))
grid = row.get('days') or row.get('daySymbols') or {}
cells = grid if isinstance(grid, dict) else {str(x.get('day')): x.get('symbol') for x in grid}
check('S15: ngày 08–10/12 ký hiệu NL',
      all(str(cells.get(str(d0))) == 'NL' or (isinstance(cells.get(str(d0)), dict) and cells[str(d0)].get('symbol') == 'NL')
          for d0 in (8, 9, 10)), {k: cells.get(k) for k in ('7', '8', '9', '10', '11')})
check('S15: ngày 07 & 11/12 là AL',
      all('AL' in str(cells.get(str(d0))) for d0 in (7, 11)), {k: cells.get(k) for k in ('7', '8', '9', '10', '11')})

# ── 5. Xóa ngày lễ → trả lại ngày làm việc ─────────────────────
hol_id = psql(f"select id from holidays where name='{HOLIDAY_NAME}'")
call('DELETE', f'/admin/holidays/{hol_id}', H, expect=200)
c, j = call('GET', f'/attendance/my-timesheet?month={MONTH}', E, expect=200)
d = j['data']
check('Sau khi xóa lễ: holidayDays = 0', d.get('holidayDays') == 0, d.get('holidayDays'))
check('Sau khi xóa lễ: standardDays trở lại 23', d.get('standardDays') == 23, d.get('standardDays'))


def ledger_sum(request_id):
    return float(psql(f"select coalesce(sum(amount),0) from leave_ledger where request_id='{request_id}'"))


# ── 5b. Đối soát sổ phép: xóa lễ → đơn 2 ngày thành 5 ngày ─────
check('Xóa lễ: sổ đơn 07–11/12 trừ đủ 5 ngày', ledger_sum(leave_id) == -5.0, ledger_sum(leave_id))
check('Xóa lễ: đơn trọn ngày lễ bị trừ 3 ngày', ledger_sum(leave2_id) == -3.0, ledger_sum(leave2_id))

# ── 5c. Thêm lại kỳ lễ → hoàn đúng phần chênh lệch, không trừ đúp ──
c, j = call('POST', '/admin/holidays', H,
            {'name': HOLIDAY_NAME, 'holidayDate': HOL_START, 'endDate': HOL_END, 'isPaid': True}, expect=200)
check('Thêm lại kỳ lễ 3 ngày', j['data']['endDate'] == HOL_END)
check('Thêm lại lễ: sổ đơn 07–11/12 về 2 ngày', ledger_sum(leave_id) == -2.0, ledger_sum(leave_id))
check('Thêm lại lễ: đơn trọn ngày lễ về 0 ngày', ledger_sum(leave2_id) == 0.0, ledger_sum(leave2_id))
c, j = call('GET', f'/attendance/my-timesheet?month={MONTH}', E, expect=200)
check('Thêm lại lễ: lịch trở về 3 ngày NL', j['data'].get('holidayDays') == 3, j['data'].get('holidayDays'))

cleanup()
print('\nALL HOLIDAY APPLICATION CHECKS PASSED')
