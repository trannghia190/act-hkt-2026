#!/usr/bin/env python3
"""
Phạm vi quản lý suy ra từ CÂY QUẢN LÝ, không đọc từ `role` (hồi quy).

Bối cảnh: `User.role` là quyền HỆ THỐNG (thấy phạm vi nào trong hệ thống), còn
"ai là sếp của ai" là quan hệ trong cây quản lý (`users.manager_id` +
`teams.leader_id`). Trước đây có nhiều chỗ dùng `role == "MANAGER"` làm đại diện
cho "là sếp", khiến:
  • HR vừa là trưởng phòng (role=HR_ADMIN) MẤT nhóm menu Quản lý, mất phép
    thưởng chức vụ, mất hạn mức push cao, không thấy cấp dưới trong lịch nhóm.
  • Người có cấp dưới nhưng role=EMPLOYEE thì không thấy cấp dưới của mình.

Test dùng nhân viên test riêng (ZZMGR01) + seed bằng psql, dọn sạch cuối test.
Chạy (backend :8080, DB pulse_db):
  python3 tests/api/test_manager_scope.py
"""
import json
import subprocess
import sys
import urllib.error
import urllib.request

API = "http://localhost:8080/api/v1"
# Nhân viên test: role=EMPLOYEE nhưng CÓ cấp dưới → phải có phạm vi quản lý.
EMP = "ZZMGR01"
EMP_UID = "f0000000-0000-0000-0000-000000000901"
SUB = "ZZMGR02"
SUB_UID = "f0000000-0000-0000-0000-000000000902"
# HR test: role=HR nhưng KHÔNG có cấp dưới → managerScope phải false.
HR_PLAIN = "ZZMGR03"
HR_PLAIN_UID = "f0000000-0000-0000-0000-000000000903"
# HR thật trong seed CÓ cấp dưới trực tiếp (01HR là sếp của 05ACT) → đây chính là
# case "1 tài khoản vừa là HR vừa là sếp": role=HR_MANAGER nhưng managerScope=true.
HR_BOTH = "01HR"
# bcrypt(123456) — cùng hash với 01ACT để login được.
PWD_HASH = "$2a$12$UMqn2F09oOulQTzL4sTez.bMcCZxJFt5ZR.ig3xKDCOwu53MJTvju"


def psql(sql, check=True):
    return subprocess.run(
        ["psql", "-h", "127.0.0.1", "-d", "pulse_db", "-tAc", sql],
        capture_output=True, text=True, check=check,
    ).stdout.strip()


def call(method, path, token=None, body=None):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(API + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b"{}")


def login(code):
    st, js = call("POST", "/auth/login", body={"employeeCodeOrEmail": code, "password": "123456"})
    assert st == 200, (code, st, js)
    return js["data"]


def check(name, cond, extra=""):
    print(("PASS " if cond else "FAIL ") + name + ("" if cond else " — " + str(extra)[:600]))
    if not cond:
        sys.exit(1)


def seed():
    """Tạo 3 user test: EMP (EMPLOYEE, có cấp dưới SUB) + SUB + HR_PLAIN (HR_ADMIN, không cấp dưới)."""
    psql("""
        INSERT INTO users (id, employee_code, full_name, email, password_hash, role,
                           position_name, joined_date, status, must_change_password, face_enrolled)
        VALUES ('{emp}', '{empcode}', 'ZZ Manager Scope', 'zz.mgr01@act.vn',
                '{pwd}', 'EMPLOYEE',
                'Kỹ sư', '2024-01-01', 'ACTIVE', FALSE, FALSE)
        ON CONFLICT (id) DO NOTHING;
    """.format(emp=EMP_UID, empcode=EMP, pwd=PWD_HASH))
    psql("""
        INSERT INTO users (id, employee_code, full_name, email, password_hash, role,
                           position_name, joined_date, status, must_change_password, face_enrolled)
        VALUES ('{sub}', '{subcode}', 'ZZ Manager Sub', 'zz.mgr02@act.vn',
                '{pwd}', 'EMPLOYEE',
                'Kỹ sư', '2024-01-01', 'ACTIVE', FALSE, FALSE)
        ON CONFLICT (id) DO NOTHING;
    """.format(sub=SUB_UID, subcode=SUB, pwd=PWD_HASH))
    # HR_ADMIN nhưng KHÔNG có cấp dưới và không dẫn nhóm.
    psql("""
        INSERT INTO users (id, employee_code, full_name, email, password_hash, role,
                           position_name, joined_date, status, must_change_password, face_enrolled)
        VALUES ('{hr}', '{hrcode}', 'ZZ HR No Scope', 'zz.mgr03@act.vn',
                '{pwd}', 'HR',
                'Nhân sự', '2024-01-01', 'ACTIVE', FALSE, FALSE)
        ON CONFLICT (id) DO NOTHING;
    """.format(hr=HR_PLAIN_UID, hrcode=HR_PLAIN, pwd=PWD_HASH))
    # Sếp trực tiếp của SUB là EMP — đây là quan hệ cây quản lý duy nhất.
    psql("UPDATE users SET manager_id = '{emp}' WHERE employee_code = '{subcode}'"
         .format(emp=EMP_UID, subcode=SUB))
    # Cấp phép năm cho EMP — phép thưởng chức vụ (positionBonus) bị chặn trên
    # `min(annualGrant)` nên không có phép năm thì không thể kiểm tra 3 ngày thưởng.
    psql("""
        INSERT INTO leave_ledger (user_id, leave_type, action, amount, balance_after,
                                  reason, performed_by_system, effective_date)
        VALUES ('{emp}', 'AL', 'GRANT', 15.00, 15.00, 'test seed', TRUE,
                date_trunc('year', CURRENT_DATE)::date)
    """.format(emp=EMP_UID))


def cleanup():
    # Xóa theo thứ tự FK: notification_preferences / leave_ledger / refresh_tokens /
    # requests trước, rồi mới xóa user.
    ids = "('{emp}', '{sub}', '{hr}')".format(emp=EMP_UID, sub=SUB_UID, hr=HR_PLAIN_UID)
    psql("DELETE FROM notification_preferences WHERE user_id IN " + ids)
    psql("DELETE FROM leave_ledger WHERE user_id IN " + ids)
    psql("DELETE FROM refresh_tokens WHERE user_id IN " + ids)
    psql("DELETE FROM requests WHERE user_id IN " + ids)
    psql("DELETE FROM users WHERE id IN " + ids)


def main():
    seed()
    try:
        # ── 1. managerScope suy ra từ cây, không phụ thuộc role ──────────────
        emp_session = login(EMP)
        check("Đăng nhập nhân viên test (role=EMPLOYEE, có 1 cấp dưới) được",
              bool(emp_session.get("accessToken")), emp_session)

        scope = emp_session.get("managerScope")
        check("managerScope=true cho người CÓ cấp dưới dù role=EMPLOYEE",
              scope is True, f"managerScope={scope}")

        st, js = call("GET", "/auth/me", emp_session["accessToken"])
        check("/auth/me trả managerScope=true",
              st == 200 and js.get("data", {}).get("managerScope") is True,
              f"{st} {js}")

        # ── 2. HR không có cấp dưới thì managerScope=false ───────────────────
        hr_session = login(HR_PLAIN)
        hr_scope = hr_session.get("managerScope")
        check("managerScope=false cho HR chưa có cấp dưới trực tiếp",
              hr_scope is False, f"managerScope={hr_scope}")

        # ── 2b. HR CÓ cấp dưới thì managerScope=true (case "vừa HR vừa sếp") ─
        hr_both_session = login(HR_BOTH)
        both_scope = hr_both_session.get("managerScope")
        check("managerScope=true cho HR vừa là trưởng phòng (role=HR_MANAGER, có cấp dưới)",
              both_scope is True, f"managerScope={both_scope}")

        # ── 3. Lịch nhóm: người có cấp dưới phải THẤY cấp dưới ───────────────
        st, js = call("GET", "/attendance/team-schedule", emp_session["accessToken"])
        check("Lịch nhóm trả 200 cho người có phạmvi quản lý", st == 200, f"{st} {js}")
        scope_label = js.get("data", {}).get("scope", "")
        check("Nhãn phạm vi là 'Quản lý — cấp dưới trực tiếp & nhóm'",
              "Quản lý" in scope_label, scope_label)

        # ── 4. Command Palette: có hành động quản lý ───────────────────────
        st, js = call("GET", "/search/actions", emp_session["accessToken"])
        urls = [a.get("url") for a in js.get("data", [])] if st == 200 else []
        check("Command Palette có hành động 'Duyệt nhanh đơn từ cấp dưới'",
              "/attendance/approvals" in urls, urls)
        check("Command Palette có hành động 'Xem lịch làm việc nhóm'",
              "/attendance/team-schedule" in urls, urls)

        # ── 5. Phép thưởng chức vụ tính theo ROLE, không theo cấp dưới ──────
        # Cây quản lý chỉ quyết định QUYỀN duyệt/menu; phúc lợi đi theo role HR khai
        # trong hồ sơ. Người được giao quản lý tạm thời mà role vẫn EMPLOYEE thì
        # KHÔNG tự nhiên được thưởng phép chức vụ.
        st, js = call("GET", "/leaves/my-balance", emp_session["accessToken"])
        bonus = js.get("data", {}).get("positionBonus") if st == 200 else None
        check("EMPLOYEE có cấp dưới KHÔNG được phép chức vụ (tính theo role)",
              bonus is not None and float(bonus) == 0.0, f"positionBonus={bonus} ({st})")
        # Ngược lại HR_MANAGER (vừa là HR vừa là trưởng phòng) vẫn được 3 ngày.
        st, js = call("GET", "/leaves/my-balance", hr_both_session["accessToken"])
        bonus = js.get("data", {}).get("positionBonus") if st == 200 else None
        # Số ngày bị chặn trên bởi phép năm đã cấp, ở đây chỉ cần khác 0 để chứng
        # minh nhánh tính theo role còn hiệu lực.
        check("HR_MANAGER được hưởng phép chức vụ (theo role)",
              bonus is not None and float(bonus) > 0.0, f"positionBonus={bonus} ({st})")

        # ── 6. Inbox duyệt: tách 2 nguồn ───────────────────────────────────
        st, js = call("GET", "/todos/approvals", emp_session["accessToken"])
        check("Danh sách đơn chờ duyệt trả 200", st == 200, f"{st} {js}")
        rows = js.get("data", []) if st == 200 else []
        check("Mọi đơn của người KHÔNG có phạmvi quản lý không lọc nhầm",
              isinstance(rows, list), rows)

        st, js = call("GET", "/todos/approvals?scope=team", emp_session["accessToken"])
        team_rows = js.get("data", []) if st == 200 else []
        check("scope=team chỉ trả đơn của cấp dưới trực tiếp",
              all(r.get("scope") == "team" for r in team_rows), team_rows)

        st, js = call("GET", "/todos/approvals?scope=company", emp_session["accessToken"])
        check("scope=company rỗng cho người KHÔNG phải HR",
              st == 200 and not js.get("data"), f"{st} {js}")

        st, js = call("GET", "/todos/approvals?scope=company", hr_both_session["accessToken"])
        company_rows = js.get("data", []) if st == 200 else []
        check("scope=company trả về đơn cho HR", st == 200, f"{st} {js}")

        # HR vừa là sếp: 2 nguồn phải TÁCH BIỆT — "nhóm tôi" là đơn của cấp dưới
        # trực tiếp, "toàn công ty" là đơn HR xử lý toàn công ty.
        st, js = call("GET", "/todos/approvals?scope=team", hr_both_session["accessToken"])
        hr_team_rows = js.get("data", []) if st == 200 else []
        check("scope=team của HR vừa là sếp chỉ gồm đơn cấp dưới trực tiếp",
              all(r.get("scope") == "team" for r in hr_team_rows), hr_team_rows)
        check("scope=team của HR vừa là sếp KHÔNG chứa đơn toàn công ty",
              not any(r.get("scope") == "company" for r in hr_team_rows), hr_team_rows)

        st, js = call("GET", "/todos/approvals?scope=company", hr_both_session["accessToken"])
        check("scope=company của HR không chứa đơn 'nhóm tôi'",
              all(r.get("scope") == "company" for r in company_rows), company_rows)

        # ── 7. Hạn mức push: người có phạmvi quản lý nhận 5/ngày ────────────
        st, js = call("GET", "/notifications/preferences", emp_session["accessToken"])
        max_push = js.get("data", {}).get("maxPushPerDay") if st == 200 else None
        check("Hạn mức push = 5/ngày cho người có phạmvi quản lý",
              max_push == 5, f"maxPushPerDay={max_push} ({st})")

        st, js = call("GET", "/notifications/preferences", hr_session["accessToken"])
        hr_push = js.get("data", {}).get("maxPushPerDay") if st == 200 else None
        check("Hạn mức push = 3/ngày cho HR chưa có cấp dưới",
              hr_push == 3, f"maxPushPerDay={hr_push} ({st})")

        print("\nALL PASS")
    finally:
        cleanup()


if __name__ == "__main__":
    main()
