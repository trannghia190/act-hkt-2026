#!/usr/bin/env python3
"""Smoke test API nghiệp vụ — chạy sau mỗi tính năng.

Dùng:  API_BASE=http://localhost:8081/api/v1 python3 tests/api/test_business_api.py
Yêu cầu: service đang chạy với DB test; tài khoản 136ACT/123456.
"""
import json
import os
import sys
import urllib.error
import urllib.request
from datetime import date, timedelta

def resolve_base_url():
    if os.environ.get("API_BASE"):
        return os.environ.get("API_BASE")
    for port in (8080, 8081):
        try:
            with urllib.request.urlopen(f"http://localhost:{port}/api/v1/actuator/health", timeout=1):
                return f"http://localhost:{port}/api/v1"
        except Exception:
            pass
    return "http://localhost:8081/api/v1"

BASE = resolve_base_url()
TOKEN = None
FAILED = []

# Dọn dữ liệu test trước mỗi lần chạy (mỗi ngày tối đa 2 đơn khiếu nại, kỳ 2020-01 phải mở lại được).
import os, subprocess as _sp
def psql(sql):
    # Cho phép trỏ vào DB test đang chạy ở cổng khác (docker-compose dùng 5433).
    port = os.environ.get("PGPORT", "5432")
    user = os.environ.get("PGUSER") or _sp.check_output(['whoami']).decode().strip()
    db = os.environ.get("PGDATABASE", "pulse_db")
    return _sp.run(['psql', '-h', os.environ.get("PGHOST", "127.0.0.1"), '-p', port, '-U', user, '-d', db, '-c', sql],
                   capture_output=True, text=True,
                   env={**os.environ, "PGPASSWORD": os.environ.get("PGPASSWORD", "")}).stdout.strip()


def call(method, path, body=None, expect=200, token=True):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token and TOKEN:
        req.add_header("Authorization", "Bearer " + TOKEN)
    try:
        with urllib.request.urlopen(req) as r:
            status, payload = r.status, r.read().decode()
    except urllib.error.HTTPError as e:
        status, payload = e.code, e.read().decode()
    try:
        parsed = json.loads(payload)
    except Exception:
        parsed = {"raw": payload}
    if status != expect:
        FAILED.append(f"{method} {path}: HTTP {status} (expected {expect}) {payload[:160]}")
    return status, parsed


def check(name, cond, detail=""):
    print(("PASS " if cond else "FAIL ") + name + ("" if cond else f" — {detail}"))
    if not cond:
        FAILED.append(name + " " + detail)


# 1. Login & JWT
status, data = call("POST", "/auth/login", {"employeeCodeOrEmail": "136ACT", "password": "123456"}, token=False)
check("login 200", status == 200, str(data.get("message")))
TOKEN = (data.get("data") or {}).get("accessToken")
check("login trả JWT", bool(TOKEN) and TOKEN.count(".") == 2)

# 2. Rule Engine: 19 rule + version
status, data = call("GET", "/rules")
rules = data.get("data") or []
check("GET /rules trả 19 rule", status == 200 and len(rules) == 19, f"got {len(rules)}")
check("rule có ruleKey/currentValue", all(r.get("ruleKey") and r.get("currentValue") for r in rules))

# 2b. Refresh token → access token mới + phiên cũ bị xoay vòng
_, login2 = call("POST", "/auth/login", {"employeeCodeOrEmail": "136ACT", "password": "123456"}, token=False)
rt = (login2.get("data") or {}).get("refreshToken")
status, refreshed = call("POST", "/auth/refresh", {"refreshToken": rt}, token=False)
new_access = (refreshed.get("data") or {}).get("accessToken")
check("refresh trả access token", status == 200 and bool(new_access) and new_access.count(".") == 2)
status, _ = call("POST", "/auth/refresh", {"refreshToken": rt}, token=False, expect=400)
check("refresh token cũ bị thu hồi (xoay vòng)", status == 400)

# 3. Loại nghỉ >= 8 + có tham số
status, data = call("GET", "/leave-types")
types = data.get("data") or []
check("GET /leave-types >= 8", len(types) >= 8, f"got {len(types)}")
check("loại nghỉ có isPaid/unit", all("isPaid" in t and "unit" in t for t in types))

# 4. Số dư phép
status, data = call("GET", "/leaves/my-balance")
check("GET /leaves/my-balance", status == 200 and "remaining" in (data.get("data") or {}))

# 5. WFH quota 2/tuần: tạo 3 đơn cùng tuần → đơn 3 bị chặn
# Chọn một tuần còn trống để test lặp lại được nhiều lần.
_, existing = call("GET", "/requests/my-requests")
used_weeks = set()
for r in existing.get("data") or []:
    if r.get("requestType") == "WFH" and r.get("workDate"):
        d = date.fromisoformat(r["workDate"])
        used_weeks.add(d.isocalendar()[:2])
def _no_conflict(day):
    st, js = call("POST", "/requests/check-conflicts", {"type": "WFH", "workDate": str(day), "payload": "{}"})
    return st == 200 and not (js.get("data") or [])

target = None
for k in range(1, 53):
    cand = date.today() + timedelta(days=3 + 7 * k)
    monday = cand - timedelta(days=cand.weekday())
    if monday.isocalendar()[:2] in used_weeks: continue
    if _no_conflict(monday) and _no_conflict(monday + timedelta(days=1)):
        target = monday
        break
assert target is not None, "Không còn tuần trống để test WFH"
# Quota đếm theo NGÀY: tạo 2 đơn 2 ngày khác nhau trong tuần
for i in range(2):
    call("POST", "/requests", {"type": "WFH", "workDate": str(target + timedelta(days=i)), "reason": f"WFH test {i}", "payload": "{}"})
status, data = call("POST", "/requests", {"type": "WFH", "workDate": str(target + timedelta(days=2)), "reason": "WFH thứ 3", "payload": "{}"}, expect=400)
check("WFH ngày thứ 3 trong tuần bị chặn", status == 400 and "quota WFH" in json.dumps(data, ensure_ascii=False), str(data)[:160])

# 5b. Đi muộn: quota 2/tháng → lần thứ 3 bị chặn
late_target = None
_, existing2 = call("GET", "/requests/my-requests")
used_months = {(r.get("workDate") or "")[:7] for r in (existing2.get("data") or []) if r.get("requestType") == "LATE_EARLY"}
for k in range(1, 24):
    cand = date.today() + timedelta(days=30 * k)
    if cand.isoformat()[:7] not in used_months:
        late_target = cand
        break
if late_target:
    for i in range(2):
        call("POST", "/requests", {"type": "LATE_EARLY", "workDate": str(late_target), "minutes": 10, "reason": f"Kẹt xe {i}", "payload": "{}"})
    status, data = call("POST", "/requests", {"type": "LATE_EARLY", "workDate": str(late_target), "minutes": 10, "reason": "Kẹt xe 3", "payload": "{}"}, expect=400)
    check("Đi muộn lần 3 trong tháng bị chặn", status == 400 and "2 lần" in json.dumps(data, ensure_ascii=False), str(data)[:120])

# 5c. Từ chối thiếu lý do → backend chặn
status, data = call("GET", "/requests/my-requests")
pending = [r for r in (data.get("data") or []) if r.get("status") == "PENDING_APPROVAL"]
if pending:
    pid = pending[0]["id"]
    status, data = call("POST", f"/requests/{pid}/reject", {"comment": ""}, expect=400)
    check("Từ chối thiếu lý do bị chặn", status == 400 and "lý do" in json.dumps(data, ensure_ascii=False).lower(), str(data)[:120])

# 5d. Inbox của quản lý trả danh sách
status, data = call("GET", "/requests/inbox")
check("GET /requests/inbox", status == 200 and isinstance(data.get("data"), list))

# 6. Danh sách đơn của tôi
status, data = call("GET", "/requests/my-requests")
check("GET /requests/my-requests", status == 200 and isinstance(data.get("data"), list))

# 7. Ca & lịch lễ
status, data = call("GET", "/admin/shifts")
check("GET /admin/shifts", status == 200 and isinstance(data.get("data"), list))
status, data = call("GET", "/admin/holidays")
check("GET /admin/holidays", status == 200 and isinstance(data.get("data"), list))

# 8. Bảng phép
status, data = call("GET", "/leaves/table")
check("GET /leaves/table", status == 200 and isinstance(data.get("data"), list))

# 8b. Lịch nhóm (S14) — phân quyền + cấu trúc ngày + cảnh báo xung đột
status, data = call("GET", "/attendance/team-schedule")
tdata = data.get("data") or {}
check("GET /attendance/team-schedule", status == 200 and isinstance(tdata.get("days"), list) and tdata.get("days"))
check("lịch nhóm có scope + teamSize", "scope" in tdata and tdata.get("teamSize") is not None)
check("mỗi ngày có present/wfh/leave/late", all(all(k in d for k in ("present", "wfh", "leave", "late")) for d in (tdata.get("days") or [])))
check("có ngưỡng cảnh báo 60%", tdata.get("conflictThresholdPercent") == 60)

# 8c. Bảng công (S15): dữ liệu thật + công bố + khoá
status, data = call("GET", "/timesheets")
sheet = data.get("data") or {}
check("GET /timesheets", status == 200 and isinstance(sheet.get("rows"), list))
check("bảng công có ngày trong tháng", sheet.get("daysInMonth") in (28, 29, 30, 31))
check("ngày chốt bảng công mặc định mùng 1", sheet.get("closeDay") == 1)
if sheet.get("rows"):
    r0 = sheet["rows"][0]
    check("dòng công có standardDays/actualDays", "standardDays" in r0 and "actualDays" in r0)
# C2c: hạn nộp 3 ngày — quá hạn bị chặn server-side (đi muộn/nghỉ/bổ sung)
# Bổ sung công còn bị chặn bởi QUOTA 5 lần/tháng → nhân viên demo 136ACT có thể đã
# dùng gần hết quota → lỗi trả về là "đã đủ 5 lần" chứ không phải "quá hạn 3 ngày".
# Vì vậy phần này chạy bằng nhân viên test riêng (quota sạch), không đụng dữ liệu demo.
ZZ_UID = "ff200000-0000-4000-8000-000000000001"
ZZ_EMP = "ZZBIZ01"
psql(f"delete from refresh_tokens where user_id='{ZZ_UID}'")
psql(f"delete from requests where user_id='{ZZ_UID}'")
psql(f"delete from users where id='{ZZ_UID}'")
psql(f"""insert into users (id, employee_code, full_name, email, password_hash, role, team_id,
          manager_id, shift_id, joined_date, status, position_name)
          select '{ZZ_UID}','{ZZ_EMP}','Nguyễn Test Biz','zzbiz01@test.local', password_hash,
                 'EMPLOYEE','b0000000-0000-0000-0000-000000000001',
                 'd0000000-0000-0000-0000-000000000002','c0000000-0000-0000-0000-000000000001',
                 '2024-01-01','ACTIVE','Kỹ sư Phần mềm'
          from users where employee_code='05ACT'""")
_, _zzlog = call("POST", "/auth/login", {"employeeCodeOrEmail": ZZ_EMP, "password": "123456"}, token=False)
_zz_token = (_zzlog.get("data") or {}).get("accessToken")
_prev_token = TOKEN
TOKEN = _zz_token
old_date = (date.today() - timedelta(days=10)).isoformat()
status, data = call("POST", "/requests", {"type": "ADJUST", "workDate": old_date, "minutes": 30, "reason": "Quên chấm công", "payload": "{}"}, expect=400)
check("bổ sung công quá hạn 3 ngày bị chặn", status == 400 and "3 ngày" in (data.get("message") or ""), str(data)[:120])
status, data = call("POST", "/requests", {"type": "LATE_EARLY", "workDate": old_date, "minutes": 10, "reason": "Kẹt xe", "payload": "{}"}, expect=400)
check("đi muộn quá hạn 3 ngày bị chặn", status == 400)
status, data = call("POST", "/requests", {"type": "LEAVE", "leaveType": "AL", "workDate": old_date, "reason": "Nghỉ phép", "payload": "{}"}, expect=400)
check("nghỉ phép quá hạn gửi bị chặn", status == 400)
# Dọn nhân viên test + trả token nhân viên demo.
psql(f"delete from refresh_tokens where user_id='{ZZ_UID}'")
psql(f"delete from requests where user_id='{ZZ_UID}'")
psql(f"delete from notifications where user_id='{ZZ_UID}'")
psql(f"delete from notification_deliveries where user_id='{ZZ_UID}'")
psql(f"delete from users where id='{ZZ_UID}'")
TOKEN = _prev_token

# Chốt/khoá kỳ công chỉ dành cho ADMIN/HR_ADMIN → dùng token HR cho phần bảng công.
_, _hlog = call("POST", "/auth/login", {"employeeCodeOrEmail": "01HR", "password": "123456"}, token=False)
TOKEN = (_hlog.get("data") or {}).get("accessToken")
# Mô hình kỳ MỞ: chỉ chốt được kỳ đã kết thúc, không chốt kỳ đang chạy/tương lai.
status, data = call("POST", "/timesheets/publish?month=2049-01", expect=400)
check("chặn chốt kỳ tương lai", status == 400 and "kết thúc" in (data.get("message") or ""))
psql("update timesheets set status='draft', published_at=null, dispute_deadline=null, locked_at=null "
     "where period_year=2020 and period_month=1")
status, data = call("POST", "/timesheets/publish?month=2020-01")
check("chốt bảng công kỳ đã kết thúc", status == 200 and (data.get("data") or {}).get("status") == "published")
# Sửa ô + sửa hàng loạt có audit
status, data = call("POST", "/timesheets/cell?month=2020-01", {"employeeCode": "136ACT", "day": 5, "symbol": "1.00", "reason": "Đối chiếu log"}, expect=200)
check("sửa ô bảng công có lý do", status == 200 and (data.get("data") or {}).get("edited") is True)
status, data = call("POST", "/timesheets/cell?month=2020-01", {"employeeCode": "136ACT", "day": 5, "symbol": "1.00", "reason": ""}, expect=400)
check("sửa ô thiếu lý do bị chặn", status == 400)
status, data = call("POST", "/timesheets/bulk?month=2020-01", {"employeeCodes": ["136ACT", "05ACT"], "day": 6, "symbol": "0.50", "reason": "Bù công cả lô"})
check("sửa hàng loạt 1 audit", status == 200 and (data.get("data") or {}).get("updated") == 2)

# Còn khiếu nại chưa xử lý → khoá bị chặn (dùng token HR để thấy & xử lý mọi khiếu nại)
# Mỗi ngày tối đa 2 đơn khiếu nại (chặn khi còn PENDING) — dọn đơn còn sót của lần chạy trước.
# Khiếu nại TIME_FIX phải có đủ CẢ giờ vào + giờ ra (commit ba2e9c2): thiếu một đầu
# thì HR không sửa được ô công → server trả 400.
psql("delete from timesheet_disputes where work_date='2020-01-05'")
call("POST", "/disputes", {"workDate": "2020-01-05", "reason": "Đối chiếu log — test lock",
                           "requestedKind": "TIME_FIX",
                           "requestedCheckIn": "08:00", "requestedCheckOut": "17:00"})
_, hlog = call("POST", "/auth/login", {"employeeCodeOrEmail": "01HR", "password": "123456"}, token=False)
hr_early = (hlog.get("data") or {}).get("accessToken")
_prev_token = TOKEN
TOKEN = hr_early
status, data = call("POST", "/timesheets/lock?month=2020-01", expect=400)
check("khoá bị chặn khi còn khiếu nại", status == 400)
_, dl = call("GET", "/disputes")
for d in (dl.get("data") or []):
    if d.get("status") == "PENDING":
        # Sửa giờ cần đủ CẢ giờ vào + giờ ra (nếu khiếu nại không có đề xuất thì HR
        # phải tự nhập cặp giờ) → nếu thiếu thì server trả 400 và khoá vẫn bị chặn.
        body = {"action": "FIX", "reason": "Đã đối chiếu log"}
        if not (d.get("requestedCheckIn") and d.get("requestedCheckOut")):
            body["requestedCheckIn"] = "08:00"
            body["requestedCheckOut"] = "17:00"
        call("POST", f"/disputes/{d['id']}/resolve", body)
_, dl2 = call("GET", "/disputes")
check("khiếu nại có hạn xử lý (daysLeft)", all(("daysLeft" in d) or d.get("status") != "PENDING" for d in (dl2.get("data") or [])))
status, data = call("POST", "/timesheets/lock?month=2020-01")
check("khoá kỳ công", status == 200 and (data.get("data") or {}).get("status") == "locked")
TOKEN = _prev_token
status, data = call("GET", "/timesheets?month=2020-01")
check("trạng thái sau khoá = locked", (data.get("data") or {}).get("status") == "locked")

# 9. Khiếu nại
status, data = call("GET", "/disputes")
check("GET /disputes", status == 200 and len(data.get("data") or []) >= 1)

# 10. Loại nghỉ: chống trùng mã với thông điệp thân thiện (không lộ lỗi SQL)
def login_as(code):
    _, d = call("POST", "/auth/login", {"employeeCodeOrEmail": code, "password": "123456"}, token=False)
    return (d.get("data") or {}).get("accessToken")

emp_token = TOKEN
HR_TOKEN = login_as("01HR")
check("login HR 01HR", bool(HR_TOKEN))
TOKEN = HR_TOKEN
status, data = call("POST", "/admin/leave-types", {"code": "AL", "name": "Trùng mã", "defaultDays": 1, "unit": "DAY", "submitWithinDays": 3}, expect=400)
check("trùng mã loại nghỉ bị chặn với thông điệp rõ", status == 400 and "đã tồn tại" in (data.get("message") or ""), str(data.get("message"))[:80])

# 11. Bảng công trả đủ dữ liệu cho 17 cột tổng hợp kiểu Pine
status, data = call("GET", "/timesheets")
rows = (data.get("data") or {}).get("rows") or []
required = {"teamName", "managerCode", "totalDays", "sickDays", "sickBhDays", "compDays",
            "unpaidDays", "maternityDays", "paternityDays", "specialLeaveDays", "remainingLeave"}
check("bảng công có đủ trường cho 17 cột tổng hợp", bool(rows) and required.issubset(rows[0].keys()),
      f"missing {required - set(rows[0].keys()) if rows else required}")

# 12. Bảng phép có tên nhóm để lọc/hiển thị
status, data = call("GET", "/leaves/table")
lt_rows = data.get("data") or []
check("bảng phép có teamName", bool(lt_rows) and all("teamName" in r for r in lt_rows))

# 13. Từ chối khiếu nại: bắt buộc lý do + nhân viên nhận thông báo
psql("delete from timesheet_disputes where work_date='{}'".format(date.today().isoformat()))
_, fresh = call("POST", "/disputes", {"workDate": date.today().isoformat(), "reason": "Test từ chối khiếu nại"})
fresh_id = (fresh.get("data") or {}).get("id")
status, data = call("POST", f"/disputes/{fresh_id}/resolve", {"action": "REJECT"}, expect=400)
check("từ chối khiếu nại thiếu lý do bị chặn", status == 400)
status, data = call("POST", f"/disputes/{fresh_id}/resolve", {"action": "REJECT", "reason": "Bảng công đã khớp log"}, expect=200)
check("từ chối khiếu nại có lý do", status == 200 and (data.get("data") or {}).get("status") == "REJECTED")
status, data = call("GET", "/notifications")
notifs = data.get("data") or []
check("thông báo từ chối khiếu nại được lưu DB", any("từ chối" in (n.get("title") or "").lower() for n in notifs),
      f"got {len(notifs)} notifications")

# 14. Hộp thư duyệt trả kèm tên/mã nhân viên
MGR_TOKEN = login_as("05ACT")
check("login manager 05ACT", bool(MGR_TOKEN))
TOKEN = MGR_TOKEN
status, data = call("GET", "/requests/inbox")
inbox = data.get("data") or []
check("hộp thư duyệt có tên + mã nhân viên", all(r.get("employeeCode") and r.get("employeeName") for r in inbox) if inbox else True)

# 15. Vòng đời đơn nháp: lưu nháp → gửi duyệt → hủy
# Dùng ngày hợp lệ trong năm nay: đơn nháp lưu được cả ngày xa, nhưng lúc gửi
# vẫn phải qua cửa sổ đặt phép (max_advance_days) nên 2030 sẽ bị chặn.
# Chạy bằng nhân viên test riêng (quota phép sạch): nhân viên demo 136ACT đã dùng
# gần hết phép năm nên lúc GỬI bị chặn bởi guard quỹ phép, che mất kiểm tra
# vòng đời đơn nháp.
ZZ_UID2 = "ff200000-0000-4000-8000-000000000002"
ZZ_EMP2 = "ZZBIZ02"
psql(f"delete from refresh_tokens where user_id='{ZZ_UID2}'")
psql(f"delete from requests where user_id='{ZZ_UID2}'")
psql(f"delete from leave_ledger where user_id='{ZZ_UID2}'")
psql(f"delete from users where id='{ZZ_UID2}'")
psql(f"""insert into users (id, employee_code, full_name, email, password_hash, role, team_id,
          manager_id, shift_id, joined_date, status, position_name)
          select '{ZZ_UID2}','{ZZ_EMP2}','Nguyễn Test Biz 2','zzbiz02@test.local', password_hash,
                 'EMPLOYEE','b0000000-0000-0000-0000-000000000001',
                 'd0000000-0000-0000-0000-000000000002','c0000000-0000-0000-0000-000000000001',
                 '2024-01-01','ACTIVE','Kỹ sư Phần mềm'
          from users where employee_code='05ACT'""")
# Cấp phép năm cho nhân viên test → gửi đơn không bị chặn bởi guard quỹ phép.
psql(f"""insert into leave_ledger (id, user_id, leave_type, action, amount, balance_after,
          reason, effective_date, performed_by_system, created_at, updated_at)
          values (gen_random_uuid(), '{ZZ_UID2}', 'AL', 'GRANT', 30.00, 30.00,
                  'ZZ business test cấp phép năm', '{date.today().year}-01-01', false, now(), now())""")
_, _zzlog2 = call("POST", "/auth/login", {"employeeCodeOrEmail": ZZ_EMP2, "password": "123456"}, token=False)
TOKEN = (_zzlog2.get("data") or {}).get("accessToken")
lifecycle_date = date.today().isoformat()
status, data = call("POST", "/requests", {"type": "LEAVE", "leaveType": "AL", "workDate": lifecycle_date,
                                          "reason": "Kiểm thử vòng đời đơn nháp", "payload": "{}", "draft": True})
draft = data.get("data") or {}
check("lưu nháp tạo DRAFT", status == 200 and draft.get("status") == "DRAFT")
draft_id = draft.get("id")
if draft_id:
    status, data = call("POST", f"/requests/{draft_id}/submit")
    check("gửi duyệt đơn nháp", status == 200 and (data.get("data") or {}).get("status") == "PENDING_APPROVAL")
    status, data = call("POST", f"/requests/{draft_id}/withdraw")
    check("hủy đơn nháp/chờ duyệt", status == 200 and (data.get("data") or {}).get("status") == "WITHDRAWN")
TOKEN = emp_token
# Dọn nhân viên test + đơn nháp còn sót (giữ DB demo sạch cho lần chạy sau).
psql(f"delete from refresh_tokens where user_id='{ZZ_UID2}'")
psql(f"delete from requests where user_id='{ZZ_UID2}'")
psql(f"delete from notifications where user_id='{ZZ_UID2}'")
psql(f"delete from notification_deliveries where user_id='{ZZ_UID2}'")
psql(f"delete from leave_ledger where user_id='{ZZ_UID2}'")
psql(f"delete from users where id='{ZZ_UID2}'")

print()
if FAILED:
    print(f"❌ {len(FAILED)} test failed")
    for f in FAILED:
        print(" -", f)
    sys.exit(1)
print("✅ All API smoke tests passed")
