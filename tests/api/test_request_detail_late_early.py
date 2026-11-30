#!/usr/bin/env python3
"""Hồi quy: CHI TIẾT đơn đi muộn / về sớm phải nói rõ loại + giờ thực tế.

Vấn đề gốc: GET /requests/{id} trả durationText = "<N> phút" cho mọi đơn LATE_EARLY
(vì nhánh `r.getMinutes() != null` chạy trước payload), nên trang chi tiết không cho
biết đơn là ĐI MUỘN hay VỀ SỚM, vào/ra lúc mấy giờ — trong khi payload đã có đủ
late_early/time/shift_start/shift_end.

Test kiểm trên dữ liệu thật qua API:
  1. Đơn Đi muộn  → durationText chứa "Đi muộn", số phút, giờ vào thực tế.
  2. Đơn Về sớm   → durationText chứa "Về sớm", số phút, giờ ra thực tế.
  3. durationText KHÔNG còn là "<N> phút" trần trụi.
  4. payload đơn vẫn giữ late_early/time để giao diện hiển thị mốc ca.
  5. Đơn cũ thiếu late_early/time → suy luận đúng loại từ lý do (fallback).

Test dùng nhân viên riêng (ZZLATE01) seed bằng psql để không đụng quota demo.

Chạy: PGPORT=5433 python3 tests/api/test_request_detail_late_early.py
"""
import datetime
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

B = os.environ.get('PULSE_API_BASE', 'http://localhost:8080/api/v1')
EMP = 'ZZLATE01'
EMP_UID = 'f1000000-0000-4000-8000-000000000991'
FAILED = []


def call(method, path, token=None, body=None):
    req = urllib.request.Request(B + path, method=method)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    data = json.dumps(body).encode() if body is not None else None
    try:
        r = urllib.request.urlopen(req, data=data, timeout=20)
        return r.status, json.loads(r.read() or b'{}')
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b'{}')


def login(code):
    c, j = call('POST', '/auth/login', body={'employeeCodeOrEmail': code, 'password': '123456'})
    if c != 200:
        print(f'FAIL đăng nhập {code}: HTTP {c} {str(j)[:200]}')
        sys.exit(1)
    return j['data']['accessToken']


def psql(sql):
    user = subprocess.check_output(['whoami']).decode().strip()
    return subprocess.run(
        ['psql', '-h', '127.0.0.1', '-p', os.environ.get('PGPORT', '5432'),
         '-U', os.environ.get('PGUSER') or user, '-d', os.environ.get('PGDATABASE', 'pulse_db'),
         '-tAc', sql],
        capture_output=True, text=True, check=True).stdout.strip()


def check(name, cond, extra=''):
    print(('PASS ' if cond else 'FAIL ') + name + (f' — {str(extra)[:400]}' if extra and not cond else ''))
    if not cond:
        FAILED.append(name)


def seed_employee():
    cleanup()
    psql(f"delete from refresh_tokens where user_id='{EMP_UID}'")
    psql(f"""insert into users (id, employee_code, full_name, email, password_hash, role, team_id,
              manager_id, shift_id, joined_date, status, position_name)
              select '{EMP_UID}','{EMP}','Lê Test Late Early', 'zzlate01@test.local', password_hash,
                     'EMPLOYEE','b0000000-0000-0000-0000-000000000001',
                     'd0000000-0000-0000-0000-000000000002','c0000000-0000-0000-0000-000000000001',
                     '2024-01-01','ACTIVE','Kỹ sư Phần mềm'
              from users where employee_code='05ACT'""")


def cleanup():
    psql(f"delete from refresh_tokens where user_id='{EMP_UID}'")
    psql(f"delete from notifications where user_id='{EMP_UID}'")
    psql(f"delete from notification_deliveries where user_id='{EMP_UID}'")
    psql(f"delete from request_attachments where request_id in (select id from requests where user_id='{EMP_UID}')")
    psql(f"delete from audit_logs where entity_id in (select id::text from requests where user_id='{EMP_UID}')")
    psql(f"delete from leave_ledger where user_id='{EMP_UID}'")
    psql(f"delete from requests where user_id='{EMP_UID}'")
    # Bảng phát sinh trong lúc test phải xoá trước users để lần chạy sau không vấp FK.
    for table in ('timesheets', 'attendance_logs', 'audit_logs', 'todo_completions',
                  'todo_custom_tasks', 'okr_reviews', 'okr_checkins',
                  'face_profiles', 'devices', 'passkey_credentials', 'push_subscriptions',
                  'notification_preferences', 'timesheet_disputes', 'leave_balance_snapshot'):
        psql(f"delete from {table} where user_id='{EMP_UID}'")
    psql(f"delete from users where id='{EMP_UID}'")


def create(token, kind, minutes, clock):
    label = 'Đi muộn' if kind == 'LATE' else 'Về sớm'
    payload = json.dumps({
        'duration': f'{label} {minutes} phút ({clock})',
        'late_early': kind,
        'time': clock,
        'shift_start': '09:30',
        'shift_end': '17:00',
        'urgent': False,
    }, ensure_ascii=False)
    c, j = call('POST', '/requests', token, {
        'type': 'LATE_EARLY',
        'workDate': str(datetime.date.today()),
        'minutes': minutes,
        'payload': payload,
        'reason': f'{label} {minutes} phút — kiểm tra chi tiết',
    })
    if c != 200 or not (j.get('data') or {}).get('id'):
        print(f'FAIL tạo đơn {kind}: HTTP {c} {str(j)[:300]}')
        sys.exit(1)
    return j['data']['id']


def detail(token, req_id):
    c, j = call('GET', f'/requests/{req_id}', token)
    return c, (j.get('data') or {})


def main():
    seed_employee()
    token = login(EMP)

    # 1. Đơn ĐI MUỘN đầy đủ payload.
    late_id = create(token, 'LATE', 25, '08:55')
    c, d = detail(token, late_id)
    dt = str(d.get('durationText') or '')
    check('Chi tiết đơn đi muộn tải được', c == 200 and bool(d.get('request')), d)
    check('durationText nói rõ Đi muộn', 'Đi muộn' in dt, dt)
    check('durationText có số phút', '25' in dt, dt)
    check('durationText có giờ vào thực tế 08:55', '08:55' in dt, dt)
    check('durationText không còn là "25 phút" trần', dt != '25 phút', dt)
    req_payload = {}
    try:
        req_payload = json.loads((d.get('request') or {}).get('payload') or '{}')
    except Exception:
        pass
    check('payload giữ late_early/time cho giao diện', req_payload.get('late_early') == 'LATE' and req_payload.get('time') == '08:55', req_payload)

    # 2. Đơn VỀ SỚM.
    early_id = create(token, 'EARLY', 45, '16:15')
    c, d = detail(token, early_id)
    dt = str(d.get('durationText') or '')
    check('durationText nói rõ Về sớm', 'Về sớm' in dt, dt)
    check('durationText có số phút về sớm', '45' in dt, dt)
    check('durationText có giờ ra thực tế 16:15', '16:15' in dt, dt)

    # 3. Đơn CŨ thiếu late_early/time → suy luận loại từ lý do.
    psql(f"update requests set payload='{{\"work_date\":\"{datetime.date.today()}\",\"minutes\":25}}', "
         f"reason='Đi muộn 25 phút do kẹt xe (dữ liệu cũ)' where id='{late_id}'")
    c, d = detail(token, late_id)
    dt = str(d.get('durationText') or '')
    check('Đơn cũ thiếu late_early vẫn suy ra Đi muộn', 'Đi muộn' in dt and '25' in dt, dt)

    cleanup()
    print()
    if FAILED:
        print(f'❌ {len(FAILED)} kiểm tra thất bại: ' + ', '.join(FAILED))
        sys.exit(1)
    print('✅ Tất cả kiểm tra chi tiết đơn đi muộn/về sớm đều đạt.')


if __name__ == '__main__':
    main()
