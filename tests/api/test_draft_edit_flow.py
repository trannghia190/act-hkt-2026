"""
Hồi quy luồng SỬA ĐƠN NHÁP (S07/S08).

Vấn đề gốc: nhân viên tạo đơn → lưu nháp → danh sách chỉ có "Xem chi tiết" và
"Gửi duyệt", không sửa được tiếp; trang chi tiết cũng không có nút thao tác nào.

Cơ chế backend đã sửa (PUT /requests/{id}):
- Đơn DRAFT + body.draft=true  → giữ nguyên DRAFT, KHÔNG gửi quản lý, KHÔNG trừ quota.
- Đơn DRAFT + body.draft=false → chuyển PENDING_APPROVAL (gửi quản lý), có kiểm tra
  đầy đủ điều kiện lúc gửi (hạn gửi, quỹ phép, giấy tờ bắt buộc).
- Lưu nháp KHÔNG được huỷ đơn đã có (trùng ngày) và không bị chặn vì trùng ngày —
  trùng ngày được kiểm lại lúc GỬI nháp.

Ma trận trạng thái được kiểm (mỗi ô một assert):
  DRAFT    + sửa, giữ nháp   → DRAFT, nội dung đổi, không có người duyệt
  DRAFT    + sửa, gửi        → PENDING_APPROVAL
  DRAFT    + sửa, giữ nháp, rồi gửi → PENDING_APPROVAL
  DRAFT    ngoài hạn gửi      → sửa nháp được, GỬI bị chặn (không lách hạn)
  DRAFT    thiếu giấy tờ      → sửa nháp được, GỬI bị chặn
  PENDING  + sửa              → bị chặn — chỉ xem chi tiết hoặc hủy đơn
  REJECTED + sửa              → PENDING_APPROVAL (sửa & gửi lại quản lý)
  APPROVED + sửa              → bị chặn (đã xử lý)
  Đơn người khác + sửa        → bị chặn

Test dùng nhân viên riêng (ZZDRAFT01) seed bằng psql với quỹ phép sạch, để không
phụ thuộc quota của nhân viên demo 136ACT (sẵn có sẵn đơn chờ duyệt).

Chạy: python3 tests/api/test_draft_edit_flow.py   (cần backend ở localhost:8080)
"""
import datetime
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
import uuid

B = os.environ.get('PULSE_API_BASE', 'http://localhost:8080/api/v1')
EMP = 'ZZDRAFT01'
EMP_UID = 'f1000000-0000-4000-8000-000000000777'
OTHER_UID = 'f1000000-0000-4000-8000-000000000778'
HR = '01HR'
# Quản lý trực tiếp của nhân viên test (05ACT) — người sẽ nhận thông báo duyệt.
MGR_UID = 'd0000000-0000-0000-0000-000000000002'
PREFIX = 'ZZ draft edit'
FAILED = []
# Thông báo phát sinh cho quản lý trong lúc test — dọn ở cleanup().
TEST_NOTIF_IDS = []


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


def upload_attachment(token, req_id, filename, content, content_type):
    """POST multipart một file minh chứng cho đơn."""
    boundary = '----zzdraft' + uuid.uuid4().hex
    body = ((f'--{boundary}\r\n'
             f'Content-Disposition: form-data; name="file"; filename="{filename}"\r\n'
             f'Content-Type: {content_type}\r\n\r\n').encode()
            + content + f'\r\n--{boundary}--\r\n'.encode())
    req = urllib.request.Request(B + f'/requests/{req_id}/attachments', method='POST', data=body)
    req.add_header('Authorization', 'Bearer ' + token)
    req.add_header('Content-Type', f'multipart/form-data; boundary={boundary}')
    try:
        r = urllib.request.urlopen(req, timeout=20)
        return r.status, json.loads(r.read() or b'{}')
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b'{}')


def manager_attachment_notif_count():
    return int(psql(f"select count(*) from notifications where user_id='{MGR_UID}' "
                    f"and event_key='REQUEST_ATTACHMENT_ADDED'"))


def check(name, cond, extra=''):
    print(('PASS ' if cond else 'FAIL ') + name + (f' — {str(extra)[:400]}' if extra and not cond else ''))
    if not cond:
        FAILED.append(name)


def seed_employee():
    """Tạo nhân viên test + cấp quỹ phép năm sạch (không đụng dữ liệu demo)."""
    cleanup()  # lần chạy trước có thể chết giữa chừng, để lại FK rows
    psql(f"delete from refresh_tokens where user_id in ('{EMP_UID}','{OTHER_UID}')")
    psql(f"""insert into users (id, employee_code, full_name, email, password_hash, role, team_id,
              manager_id, shift_id, joined_date, status, position_name)
              select '{EMP_UID}','{EMP}','Nguyễn Test Draft', 'zzdraft01@test.local', password_hash,
                     'EMPLOYEE','b0000000-0000-0000-0000-000000000001',
                     'd0000000-0000-0000-0000-000000000002','c0000000-0000-0000-0000-000000000001',
                     '2024-01-01','ACTIVE','Kỹ sư Phần mềm'
              from users where employee_code='05ACT'""")
    psql(f"""insert into users (id, employee_code, full_name, email, password_hash, role, team_id,
              manager_id, shift_id, joined_date, status, position_name)
              select '{OTHER_UID}','ZZDRAFT02','Trần Test Draft', 'zzdraft02@test.local', password_hash,
                     'EMPLOYEE','b0000000-0000-0000-0000-000000000001',
                     'd0000000-0000-0000-0000-000000000002','c0000000-0000-0000-0000-000000000001',
                     '2024-01-01','ACTIVE','Kỹ sư Phần mềm'
              from users where employee_code='05ACT'""")
    year = datetime.date.today().year
    # Cấp 30 ngày phép năm cho cả hai nhân viên test → đủ dùng cho các kịch bản.
    for uid in (EMP_UID, OTHER_UID):
        psql(f"""insert into leave_ledger (id, user_id, leave_type, action, amount, balance_after,
                  reason, effective_date, performed_by_system, created_at, updated_at)
                  values (gen_random_uuid(), '{uid}', 'AL', 'GRANT', 30.00, 30.00,
                  '{PREFIX} cấp phép năm', '{year}-01-01', false, now(), now())""")


def cleanup():
    if TEST_NOTIF_IDS:
        ids = "','".join(TEST_NOTIF_IDS)
        psql(f"delete from notification_deliveries where notification_id in ('{ids}')")
        psql(f"delete from notifications where id in ('{ids}')")
    psql(f"delete from refresh_tokens where user_id in ('{EMP_UID}','{OTHER_UID}')")
    psql(f"delete from notifications where user_id in ('{EMP_UID}','{OTHER_UID}')")
    psql(f"delete from notification_deliveries where user_id in ('{EMP_UID}','{OTHER_UID}')")
    psql(f"delete from request_attachments where request_id in "
         f"(select id from requests where user_id in ('{EMP_UID}','{OTHER_UID}'))")
    psql(f"delete from audit_logs where entity_id in "
         f"(select id::text from requests where user_id in ('{EMP_UID}','{OTHER_UID}'))")
    psql(f"delete from leave_ledger where user_id in ('{EMP_UID}','{OTHER_UID}')")
    psql(f"delete from requests where user_id in ('{EMP_UID}','{OTHER_UID}')")
    # Các bảng dữ liệu phát sinh trong lúc test (timesheets sinh khi tính công ngày nghỉ…)
    # phải xoá trước users, nếu không lần chạy sau vấp FK.
    for table in ('timesheets', 'attendance_logs', 'audit_logs', 'todo_completions',
                  'todo_custom_tasks', 'okr_reviews', 'okr_checkins',
                  'face_profiles', 'devices', 'passkey_credentials', 'push_subscriptions',
                  'notification_preferences', 'timesheet_disputes', 'leave_balance_snapshot'):
        psql(f"delete from {table} where user_id in ('{EMP_UID}','{OTHER_UID}')")
    psql(f"delete from users where id in ('{EMP_UID}','{OTHER_UID}')")


def holidays_of(token):
    c, j = call('GET', '/admin/holidays', token)
    return {h.get('holidayDate') for h in (j.get('data') or [])}


def workday_after(token, offset):
    """Ngày làm việc cách hôm nay `offset` ngày (bỏ cuối tuần + lễ)."""
    hol = holidays_of(token)
    d = datetime.date.today() + datetime.timedelta(days=offset)
    while d.weekday() >= 5 or d.isoformat() in hol:
        d += datetime.timedelta(days=1)
    return d


def consecutive_workdays(token, offset, count):
    """`count` ngày làm việc LIÊN TIẾP (bỏ cuối tuần + lễ), không bao giờ trùng nhau.

    workday_after(3), workday_after(4), workday_after(5) có thể dồn về cùng một
    thứ Hai khi rơi vào cuối tuần — khi đó đơn nháp ngày trước chặn đơn ngày sau
    với lỗi "trùng ngày", dù lỗi đó là của dữ liệu test chứ không phải luồng sửa.
    """
    hol = holidays_of(token)
    out = []
    d = datetime.date.today() + datetime.timedelta(days=offset)
    while len(out) < count:
        if d.weekday() < 5 and d.isoformat() not in hol:
            out.append(d)
        d += datetime.timedelta(days=1)
    return out


def create_draft(token, work_date, reason, payload='{}', leave_type='AL', end_date=None):
    body = {'type': 'LEAVE', 'leaveType': leave_type, 'workDate': work_date.isoformat(),
            'endDate': (end_date or work_date).isoformat(), 'reason': reason,
            'payload': payload, 'draft': True}
    c, j = call('POST', '/requests', token, body)
    return c, (j.get('data') or {}), j


def status_of(token, req_id):
    c, j = call('GET', f'/requests/{req_id}', token)
    return (j.get('data') or {}).get('request') or {}


cleanup()
seed_employee()

emp = login(EMP)
other = login(OTHER_UID and 'ZZDRAFT02')
hr = login(HR)

day1, day2, day3 = consecutive_workdays(hr, 3, 3)
past = datetime.date.today() - datetime.timedelta(days=40)

# ── 1. Sửa đơn nháp và GIỮ NHÁP → vẫn DRAFT, nội dung đổi, không có người duyệt ──
c, draft, j = create_draft(emp, day1, f'{PREFIX} giữ nháp')
check('tạo đơn nháp thành công', c == 200 and draft.get('status') == 'DRAFT', f'{c} {draft}')
did = draft.get('id')

c, j = call('PUT', f'/requests/{did}', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day2.isoformat(), 'endDate': day2.isoformat(),
    'reason': f'{PREFIX} đã sửa nội dung', 'payload': '{"duration":"1.0 ngày làm việc"}', 'draft': True})
saved = (j.get('data') or {})
check('sửa đơn nháp (giữ nháp) → HTTP 200', c == 200, f'{c} {str(j)[:300]}')
check('sửa đơn nháp → vẫn là DRAFT', saved.get('status') == 'DRAFT', saved.get('status'))
check('sửa đơn nháp → nội dung đã đổi (lý do)',
      (saved.get('reason') or '').endswith('đã sửa nội dung'), saved.get('reason'))
check('sửa đơn nháp → ngày đã đổi', saved.get('workDate') == day2.isoformat(), saved.get('workDate'))

after = status_of(emp, did)
check('đọc lại DB: đơn vẫn DRAFT sau khi sửa', after.get('status') == 'DRAFT', after.get('status'))
check('đọc lại DB: người duyệt chưa được gán cho nháp', after.get('decidedBy') is None, after.get('decidedBy'))

# Quản lý KHÔNG được thấy đơn nháp trong hộp thư duyệt.
c, j = call('GET', '/requests/inbox', hr)
inbox_ids = [r.get('id') for r in (j.get('data') or [])]
check('đơn nháp KHÔNG xuất hiện trong hộp thư duyệt của quản lý', did not in inbox_ids, did)

# ── 1b. Đính kèm file vào đơn NHÁP → quản lý KHÔNG được báo ────────────────────
base_notif = manager_attachment_notif_count()
c, att = upload_attachment(emp, did, 'minh-chung.pdf', b'%PDF-1.4 test draft', 'application/pdf')
check('đính kèm file vào đơn nháp → HTTP 200', c == 200, f'{c} {str(att)[:300]}')
check('đính kèm vào đơn nháp → file được lưu',
      int(psql(f"select count(*) from request_attachments where request_id='{did}'")) == 1)
check('đính kèm vào đơn nháp → KHÔNG báo quản lý',
      manager_attachment_notif_count() == base_notif,
      f'{base_notif} -> {manager_attachment_notif_count()}')

# ── 2. Sửa nháp rồi bấm "Gửi duyệt" → PENDING_APPROVAL ─────────────────────────
c, j = call('POST', f'/requests/{did}/submit', emp)
sent = (j.get('data') or {})
check('gửi duyệt đơn nháp đã sửa → HTTP 200', c == 200, f'{c} {str(j)[:300]}')
check('gửi duyệt đơn nháp → PENDING_APPROVAL', sent.get('status') == 'PENDING_APPROVAL', sent.get('status'))
check('gửi duyệt đơn nháp → đã gán người duyệt', sent.get('decidedBy') is not None, sent.get('decidedBy'))

c, j = call('GET', '/requests/inbox', hr)
inbox_ids = [r.get('id') for r in (j.get('data') or [])]
check('sau khi gửi, đơn CÓ xuất hiện trong hộp thư duyệt', did in inbox_ids, did)

# ── 2b. Đơn ĐÃ GỬI: đính kèm thêm → quản lý ĐƯỢC báo ──────────────────────────
base_notif = manager_attachment_notif_count()
c, att = upload_attachment(emp, did, 'bo-sung.pdf', b'%PDF-1.4 test pending', 'application/pdf')
check('đính kèm file vào đơn đã gửi → HTTP 200', c == 200, f'{c} {str(att)[:300]}')
check('đính kèm vào đơn đã gửi → quản lý nhận thông báo',
      manager_attachment_notif_count() == base_notif + 1,
      f'{base_notif} -> {manager_attachment_notif_count()}')
new_nid = psql(f"select id from notifications where user_id='{MGR_UID}' "
               f"and event_key='REQUEST_ATTACHMENT_ADDED' order by created_at desc limit 1")
if new_nid:
    TEST_NOTIF_IDS.append(new_nid)

# ── 3. Nháp ngoài hạn gửi: sửa được nháp, GỬI thì bị chặn (không lách hạn) ──────
c, old_draft, j = create_draft(emp, past, f'{PREFIX} quá hạn')
check('tạo nháp cho ngày cũ vẫn lưu được', c == 200 and old_draft.get('status') == 'DRAFT',
      f'{c} {str(j)[:200]}')
old_id = old_draft.get('id')
c, j = call('PUT', f'/requests/{old_id}', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': past.isoformat(), 'endDate': past.isoformat(),
    'reason': f'{PREFIX} quá hạn đã sửa', 'payload': '{}', 'draft': True})
check('sửa đơn nháp ngoài hạn gửi → vẫn lưu được', c == 200, f'{c} {str(j)[:300]}')
check('sửa đơn nháp ngoài hạn gửi → vẫn DRAFT',
      ((j.get('data') or {}).get('status')) == 'DRAFT', (j.get('data') or {}).get('status'))
c, j = call('POST', f'/requests/{old_id}/submit', emp)
check('GỬI đơn nháp ngoài hạn bị chặn', c != 200, f'{c} {str(j)[:200]}')
check('thông báo chặn nêu rõ hạn gửi', 'trong vòng' in (j.get('message') or ''), j.get('message'))
check('đơn nháp bị chặn gửi vẫn giữ trạng thái DRAFT',
      status_of(emp, old_id).get('status') == 'DRAFT', status_of(emp, old_id).get('status'))

# ── 4. Nháp thiếu giấy tờ bắt buộc: sửa nháp được, GỬI thì bị chặn ──────────────
c, att_draft, j = create_draft(emp, day1, f'{PREFIX} cần giấy tờ', leave_type='S')
check('tạo nháp nghỉ ốm (bắt buộc giấy tờ) vẫn lưu được',
      c == 200 and att_draft.get('status') == 'DRAFT', f'{c} {str(j)[:200]}')
att_id = att_draft.get('id')
c, j = call('PUT', f'/requests/{att_id}', emp, {
    'type': 'LEAVE', 'leaveType': 'S', 'workDate': day1.isoformat(), 'endDate': day1.isoformat(),
    'reason': f'{PREFIX} cần giấy tờ đã sửa', 'payload': '{}', 'draft': True})
check('sửa nháp thiếu giấy tờ → vẫn lưu được', c == 200, f'{c} {str(j)[:300]}')
c, j = call('POST', f'/requests/{att_id}/submit', emp)
check('GỬI nháp thiếu giấy tờ bị chặn', c != 200, f'{c} {str(j)[:200]}')
check('thông báo chặn nêu rõ giấy tờ', 'giấy tờ' in (j.get('message') or ''), j.get('message'))

# ── 5. Lưu nháp KHÔNG được huỷ đơn đã có (trùng ngày) ──────────────────────────
c, j = call('POST', '/requests', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day3.isoformat(), 'endDate': day3.isoformat(),
    'reason': f'{PREFIX} chờ duyệt', 'payload': '{}'})
pending = (j.get('data') or {})
check('tạo đơn chờ duyệt ở ngày X', c == 200 and pending.get('status') == 'PENDING_APPROVAL',
      f'{c} {str(j)[:200]}')
pending_id = pending.get('id')

c, j = call('POST', '/requests', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day3.isoformat(), 'endDate': day3.isoformat(),
    'reason': f'{PREFIX} nháp trùng ngày', 'payload': '{}', 'draft': True})
overlap_draft = (j.get('data') or {})
check('lưu nháp trùng ngày với đơn đang chờ → KHÔNG bị chặn',
      c == 200 and overlap_draft.get('status') == 'DRAFT', f'{c} {str(j)[:300]}')
check('lưu nháp trùng ngày → đơn cũ vẫn còn hiệu lực',
      status_of(emp, pending_id).get('status') == 'PENDING_APPROVAL',
      status_of(emp, pending_id).get('status'))

# Gửi nháp trùng ngày thì phải bị chặn (không tự huỷ đơn đã có).
c, j = call('POST', f"/requests/{overlap_draft.get('id')}/submit", emp)
check('gửi nháp trùng ngày bị chặn', c != 200, f'{c} {str(j)[:200]}')
check('đơn cũ KHÔNG bị huỷ khi gửi nháp trùng ngày',
      status_of(emp, pending_id).get('status') == 'PENDING_APPROVAL',
      status_of(emp, pending_id).get('status'))

# ── 6. Lưu nháp KHÔNG được huỷ đơn ĐÃ ĐƯỢT DUYỆT cùng ngày ─────────────────────
c, j = call('POST', '/requests', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day1.isoformat(), 'endDate': day1.isoformat(),
    'reason': f'{PREFIX} đã duyệt', 'payload': '{}'})
appr = (j.get('data') or {})
approved_id = appr.get('id')
check('tạo đơn để duyệt ở ngày Y', c == 200 and approved_id, f'{c} {str(j)[:200]}')
call('POST', f'/requests/{approved_id}/approve', hr, {'comment': 'ZZ draft edit approve'})
check('đơn được duyệt', status_of(emp, approved_id).get('status') == 'APPROVED',
      status_of(emp, approved_id).get('status'))
c, j = call('POST', '/requests', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day1.isoformat(), 'endDate': day1.isoformat(),
    'reason': f'{PREFIX} nháp trùng đơn đã duyệt', 'payload': '{}', 'draft': True})
check('lưu nháp trùng ngày với đơn đã duyệt → KHÔNG bị chặn', c == 200, f'{c} {str(j)[:300]}')
check('đơn đã duyệt KHÔNG bị huỷ khi lưu nháp',
      status_of(emp, approved_id).get('status') == 'APPROVED',
      status_of(emp, approved_id).get('status'))

# ── 7. Ma trận trạng thái còn lại ──────────────────────────────────────────────
# Đơn đang chờ duyệt: khoá sửa — chỉ xem chi tiết hoặc hủy đơn.
c, j = call('PUT', f'/requests/{pending_id}', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': pending.get('workDate'), 'endDate': pending.get('endDate'),
    'reason': f'{PREFIX} sửa đơn chờ duyệt', 'payload': '{}'})
check('sửa đơn đang chờ duyệt → bị chặn', c != 200, f'{c} {str(j)[:300]}')
check('thông báo chặn nói rõ đơn chờ duyệt chỉ xem/hủy',
      'chờ quản lý duyệt' in (j.get('message') or ''), j.get('message'))
check('đơn chờ duyệt KHÔNG bị đổi nội dung khi bị chặn sửa',
      status_of(emp, pending_id).get('status') == 'PENDING_APPROVAL',
      status_of(emp, pending_id).get('status'))

# Đơn đã duyệt: không sửa được.
c, j = call('PUT', f'/requests/{approved_id}', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day1.isoformat(), 'endDate': day1.isoformat(),
    'reason': f'{PREFIX} sửa đơn đã duyệt', 'payload': '{}'})
check('sửa đơn đã duyệt → bị chặn', c != 200, f'{c} {str(j)[:200]}')
check('thông báo chặn nói rõ chỉ sửa được nháp/từ chối',
      'Chỉ sửa được đơn nháp' in (j.get('message') or ''), j.get('message'))

# Đơn của người khác: không sửa được.
c, j = call('PUT', f'/requests/{pending_id}', other, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': pending.get('workDate'), 'endDate': pending.get('endDate'),
    'reason': f'{PREFIX} sửa đơn người khác', 'payload': '{}'})
check('sửa đơn của người khác → bị chặn', c != 200, f'{c} {str(j)[:200]}')
check('thông báo chặn nói rõ chỉ sửa đơn của mình',
      'đơn của mình' in (j.get('message') or ''), j.get('message'))

# Đơn không còn nháp thì không được "lưu nháp" để lách.
c, j = call('PUT', f'/requests/{pending_id}', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': pending.get('workDate'), 'endDate': pending.get('endDate'),
    'reason': f'{PREFIX} cố lưu nháp', 'payload': '{}', 'draft': True})
check('cố lưu nháp cho đơn đã gửi → bị chặn', c != 200, f'{c} {str(j)[:200]}')

# ── 8. Đơn bị từ chối: sửa lại nội dung và gửi lại quản lý ────────────────────
day4 = consecutive_workdays(hr, 3, 4)[3]
c, j = call('POST', '/requests', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day4.isoformat(), 'endDate': day4.isoformat(),
    'reason': f'{PREFIX} sẽ bị từ chối', 'payload': '{}'})
rejected_id = (j.get('data') or {}).get('id')
check('tạo đơn để từ chối', c == 200 and rejected_id, f'{c} {str(j)[:200]}')
c, j = call('POST', f'/requests/{rejected_id}/reject', hr, {'comment': 'ZZDRAFT từ chối để test sửa lại'})
check('quản lý từ chối đơn → REJECTED', c == 200 and status_of(emp, rejected_id).get('status') == 'REJECTED',
      f'{c} {status_of(emp, rejected_id).get("status")}')

c, j = call('PUT', f'/requests/{rejected_id}', emp, {
    'type': 'LEAVE', 'leaveType': 'AL', 'workDate': day4.isoformat(), 'endDate': day4.isoformat(),
    'reason': f'{PREFIX} đã sửa sau khi bị từ chối', 'payload': '{}', 'draft': False})
edited = (j.get('data') or {})
check('sửa đơn bị từ chối → HTTP 200', c == 200, f'{c} {str(j)[:300]}')
check('sửa đơn bị từ chối → gửi lại PENDING_APPROVAL', edited.get('status') == 'PENDING_APPROVAL', edited.get('status'))
check('sửa đơn bị từ chối → nội dung đã đổi',
      (status_of(emp, rejected_id).get('reason') or '').endswith('đã sửa sau khi bị từ chối'),
      status_of(emp, rejected_id).get('reason'))

# ── 9. Audit log ghi lại lần sửa nháp ──────────────────────────────────────────
c, j = call('GET', f'/requests/{did}', emp)
history = (j.get('data') or {}).get('editHistory') or []
check('lần sửa đơn nháp được ghi vào audit log', len(history) >= 1, history)

cleanup()
print()
if FAILED:
    print(f'❌ {len(FAILED)} test failed')
    for f in FAILED:
        print(' -', f)
    sys.exit(1)
print('✅ Luồng sửa đơn nháp PASS')
