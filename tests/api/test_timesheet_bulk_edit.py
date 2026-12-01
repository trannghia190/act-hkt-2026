"""
Hồi quy: sửa hàng loạt bảng công phải đặt CÙNG một ký hiệu vào CÙNG một ngày cho
nhiều nhân sự (POST /timesheets/bulk), lưu thật vào timesheet_cells và để các cột
tổng hợp tự tính lại từ ô ngày.

Lỗi cũ: UI gửi day=1 cố định + symbol=con số, còn phần "cộng thêm" chỉ sửa state
trên trình duyệt — reload là mất vì backend không có cột tổng hợp nào để ghi.

Test chạy trên backend + Postgres local (giống các test API khác trong tests/api).
"""
import datetime
import json
import subprocess
import sys
import urllib.error
import urllib.request

B = 'http://localhost:8080/api/v1'
MONTH = '2026-11'
EMPS = ['137ACT', '136ACT']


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
    _, j = call('POST', '/auth/login', body={'employeeCodeOrEmail': code, 'password': '123456'}, expect=200)
    return j['data']['accessToken']


def psql(sql):
    user = subprocess.check_output(['whoami']).decode().strip()
    return subprocess.run(
        ['psql', '-h', '127.0.0.1', '-p', '5432', '-U', user, '-d', 'pulse_db', '-tAc', sql],
        capture_output=True, text=True, check=True
    ).stdout.strip()


def check(name, cond, extra=''):
    print(('PASS ' if cond else 'FAIL ') + name + (f' — {extra}' if extra and not cond else ''))
    if not cond:
        sys.exit(1)


def grid(hr):
    _, j = call('GET', f'/timesheets?month={MONTH}', hr, expect=200)
    return {r['employeeCode']: r for r in j['data']['rows']}


def al_units(sym):
    """Số ngày phép (AL) của một ô — khớp TimesheetSymbols.annualLeaveUnits."""
    s = str(sym or '').strip().upper()
    if s == 'AL':
        return 1.0
    if s.startswith('AL/'):
        try: return float(s[3:])
        except ValueError: return 0.0
    if s.endswith('/AL'):
        try: return float(s[:-3])
        except ValueError: return 0.0
    return 0.0


def sheet_id_of(code):
    uid = psql(f"select id from users where employee_code='{code}'")
    return psql(
        f"select id from timesheets where user_id='{uid}' and period_month=11 and period_year=2026")


def cell_of(code, day_iso):
    sid = sheet_id_of(code)
    if not sid:
        return None
    out = psql(
        f"select symbol||'|'||is_manual from timesheet_cells "
        f"where timesheet_id='{sid}' and work_date='{day_iso}'")
    return out or None


def restore_cell(code, day_iso, orig):
    sid = sheet_id_of(code)
    if not sid:
        return
    if not orig:
        psql(f"delete from timesheet_cells where timesheet_id='{sid}' and work_date='{day_iso}'")
        return
    sym, manual = orig.split('|', 1)
    psql(f"update timesheet_cells set symbol='{sym}', is_manual={manual} "
         f"where timesheet_id='{sid}' and work_date='{day_iso}'")


H = login('01HR')

holidays = set(psql(
    "select to_char(holiday_date,'YYYY-MM-DD') from holidays "
    "where holiday_date between '2026-11-01' and '2026-11-30'").splitlines())
days_in_month = 30

# Chọn một ngày làm việc không phải lễ để đặt ký hiệu AL.
DAY = next(
    d for d in range(1, days_in_month + 1)
    if datetime.date(2026, 11, d).weekday() < 5 and f'2026-11-{d:02d}' not in holidays
)
DAY_ISO = f'2026-11-{DAY:02d}'
print(f'→ Dùng ngày {DAY_ISO} cho kịch bản sửa hàng loạt')

orig = {code: cell_of(code, DAY_ISO) for code in EMPS}
base = grid(H)
for code in EMPS:
    check(f'có bảng công {MONTH} cho {code}', code in base, code)
    check(f'{code}: ô {DAY_ISO} chưa phải AL (dữ liệu cho kịch bản)',
          al_units((base[code]['days'] or {}).get(str(DAY))) == 0.0,
          str((base[code]['days'] or {}).get(str(DAY))))

try:
    # --- 1. Đặt AL cho cả 2 nhân sự trong 1 lần gọi
    code, js = call('POST', f'/timesheets/bulk?month={MONTH}', H, body={
        'employeeCodes': EMPS,
        'day': DAY,
        'symbol': 'AL',
        'reason': '[test] đặt phép hàng loạt để kiểm tra hồi quy',
    }, expect=200)
    check('bulk trả về số nhân sự đã cập nhật',
          int(js['data']['updated']) == len(EMPS), str(js.get('data')))

    after = grid(H)
    for emp in EMPS:
        sym = (after[emp]['days'] or {}).get(str(DAY))
        check(f'{emp}: ô {DAY_ISO} = AL sau khi sửa hàng loạt', sym == 'AL', str(sym))

    # --- 2. Cột phép phải tính lại từ chính các ô AL trên lưới (không phải state tạm)
    for emp in EMPS:
        expected = sum(
            al_units(sym)
            for d, sym in (after[emp]['days'] or {}).items()
            if datetime.date(2026, 11, int(d)).weekday() < 5
            and f'2026-11-{int(d):02d}' not in holidays
        )
        check(f'{emp}: leaveDays khớp tổng ô AL trên lưới',
              abs(float(after[emp]['leaveDays']) - expected) < 1e-9,
              f"leaveDays={after[emp]['leaveDays']} expected={expected}")
        check(f'{emp}: leaveDays tăng 1 so với trước khi đặt AL',
              abs(float(after[emp]['leaveDays']) - float(base[emp]['leaveDays']) - 1.0) < 1e-9,
              f"trước={base[emp]['leaveDays']} sau={after[emp]['leaveDays']}")

    # --- 3. Ngày không tồn tại của tháng phải bị từ chối, không ghi ô nào
    code, js = call('POST', f'/timesheets/bulk?month={MONTH}', H, body={
        'employeeCodes': EMPS, 'day': days_in_month + 1, 'symbol': 'AL',
        'reason': '[test] ngày không hợp lệ',
    })
    check('ngày vượt số ngày của tháng bị từ chối (400)', code == 400, f'got {code} {str(js)[:200]}')

    # --- 4. Thiếu ký hiệu phải bị từ chối (không ghi ô trống)
    code, js = call('POST', f'/timesheets/bulk?month={MONTH}', H, body={
        'employeeCodes': EMPS, 'day': DAY, 'symbol': ' ',
        'reason': '[test] thiếu ký hiệu',
    })
    check('thiếu ký hiệu công bị từ chối (400)', code == 400, f'got {code} {str(js)[:200]}')
finally:
    for emp in EMPS:
        restore_cell(emp, DAY_ISO, orig[emp])

restored = grid(H)
for emp in EMPS:
    sym = (restored[emp]['days'] or {}).get(str(DAY)) or ''
    # So với ký hiệu ban đầu trên lưới (có thể suy từ attendance_logs, không chỉ cell lưu tay).
    expected = (base[emp]['days'] or {}).get(str(DAY)) or ''
    check(f'{emp}: ô {DAY_ISO} được hoàn nguyên', sym == expected,
          f"got={sym} expected={expected}")

print('OK — sửa hàng loạt đặt ký hiệu theo ngày và tính lại tổng hợp đúng')
