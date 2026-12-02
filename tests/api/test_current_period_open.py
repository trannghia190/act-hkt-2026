#!/usr/bin/env python3
"""Hồi quy: KỲ ĐANG CHẠY phải mở và hiển thị được ngay — không phụ thuộc tháng nào bị viết cứng.

Lỗi gốc: màn S15 (Bảng công & chốt) viết cứng dropdown 11/2026 nên sang 12/2026 HR không
chọn được kỳ đang chạy, tưởng hệ thống chưa có kỳ mới. Đây là test phía backend để chứng minh
API đã trả kỳ hiện tại đúng (status=draft, đủ nhân sự) và vẫn chặn chốt kỳ chưa kết thúc.

Chạy: API_BASE=http://localhost:8080/api/v1 python3 tests/api/test_current_period_open.py
"""
import datetime
import json
import os
import subprocess
import urllib.error
import urllib.request

B = os.environ.get('API_BASE', 'http://localhost:8080/api/v1')
USER = subprocess.check_output(['whoami']).decode().strip()


def call(m, path, token=None, body=None):
    req = urllib.request.Request(B + path, method=m)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    try:
        r = urllib.request.urlopen(req, data=json.dumps(body).encode() if body is not None else None, timeout=30)
        return r.status, json.loads(r.read() or b'{}')
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b'{}')


def login(code):
    _, j = call('POST', '/auth/login', body={'employeeCodeOrEmail': code, 'password': '123456'})
    return j['data']['accessToken']


def q(sql):
    return subprocess.check_output(
        ['psql', '-h', '127.0.0.1', '-p', os.environ.get('PGPORT', '5432'), '-U', USER,
         '-d', os.environ.get('PGDATABASE', 'pulse_db'), '-tAc', sql]).decode().strip()


F = 0


def chk(name, cond, detail=''):
    global F
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else ' :: ' + str(detail)[:250]))
    if not cond:
        F += 1


H = login('01HR')
today = datetime.date.today()
cur = today.strftime('%Y-%m')
prev = (today.replace(day=1) - datetime.timedelta(days=1)).strftime('%Y-%m')

# 1. Kỳ đang chạy: API trả về kỳ này, trạng thái MỞ, và đủ toàn bộ nhân sự đang hoạt động.
st, j = call('GET', f'/timesheets?month={cur}', H)
d = j.get('data') or {}
chk('1.1 GET kỳ đang chạy trả 200', st == 200, (st, j.get('message')))
chk('1.2 kỳ đang chạy ở trạng thái draft (MỞ)', d.get('status') == 'draft', d.get('status'))
chk('1.3 chưa có hạn khiếu nại khi kỳ còn mở', d.get('disputeDeadline') in (None, ''), d.get('disputeDeadline'))
user_count = int(q('select count(*) from users'))
chk('1.4 đủ dòng cho toàn bộ nhân sự', len(d.get('rows') or []) == user_count,
    f"{len(d.get('rows') or [])} != {user_count}")

# 2. Không được chốt kỳ đang chạy — quy tắc nghiệp vụ phải giữ nguyên sau khi sửa UI.
st, j = call('POST', f'/timesheets/publish?month={cur}', H)
chk('2.1 chặn chốt kỳ đang chạy', st == 400 and 'kết thúc' in (j.get('message') or ''), (st, j.get('message')))

# 3. Kỳ trước vẫn xem được và trạng thái khớp nguồn DB (không bịa trạng thái).
st, j = call('GET', f'/timesheets?month={prev}', H)
d = j.get('data') or {}
chk('3.1 GET kỳ trước trả 200', st == 200, (st, j.get('message')))
y, m = prev.split('-')
db_status = q(f'select status from timesheets where period_year={y} and period_month={int(m)} limit 1') or 'draft'
chk('3.2 trạng thái kỳ trước khớp DB', d.get('status') == db_status, (d.get('status'), db_status))

# 4. Điều hướng lùi 12 kỳ như dropdown sinh ra — mọi kỳ phải trả 200, không vỡ.
ym = datetime.date(today.year, today.month, 1)
broken = []
for _ in range(12):
    key = ym.strftime('%Y-%m')
    st, _j = call('GET', f'/timesheets?month={key}', H)
    if st != 200:
        broken.append((key, st))
    ym = (ym.replace(day=1) - datetime.timedelta(days=1)).replace(day=1)
chk('4.1 cả 12 kỳ trong dropdown đều tải được', not broken, broken)

print(f'\n{F} failed' if F else '\nAll checks passed')
raise SystemExit(1 if F else 0)
