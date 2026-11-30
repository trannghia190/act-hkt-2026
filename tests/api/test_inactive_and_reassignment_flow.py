"""Luồng tổ chức: sếp trực tiếp ăn theo trưởng nhóm — không còn "đổi sếp" riêng.

Kịch bản:
  - Tạo 2 nhóm, mỗi nhóm 1 trưởng nhóm.
  - Nhân viên chuyển nhóm A -> sếp = trưởng nhóm A; đơn chờ cũng bàn giao.
  - Chuyển sang nhóm B -> sếp = trưởng nhóm B; đơn chờ bàn giao sang B.
  - Sửa hồ sơ chỉ đổi teamId -> sếp tự đồng bộ theo trưởng nhóm.
  - Các API đổi sếp riêng đã bị gỡ (404/405).
  - Trưởng nhóm nghỉ việc -> nhóm mất trưởng, thành viên về quản lý dự phòng.
"""
import json
import uuid

import requests

BASE_URL = "http://localhost:8080/api/v1"


def _login(session, code, password):
    res = session.post(
        f"{BASE_URL}/auth/login",
        json={"employeeCodeOrEmail": code, "password": password},
    )
    if res.status_code != 200:
        res = session.post(
            f"{BASE_URL}/auth/login",
            json={"employeeCodeOrEmail": code, "password": "123456"},
        )
    assert res.status_code == 200, f"Login {code} failed: {res.text}"
    token = res.json()["data"]["accessToken"]
    return {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}


def _create_employee(session, headers, code, full_name, role):
    res = session.post(
        f"{BASE_URL}/admin/users",
        headers=headers,
        json={
            "employeeCode": code,
            "fullName": full_name,
            "email": f"{code.lower()}@act.vn",
            "role": role,
            "positionName": "Nhân sự kiểm thử",
        },
    )
    assert res.status_code == 200, f"Create {code} failed: {res.text}"
    return res.json()["data"]["id"]


def _create_team(session, headers, name, leader_id):
    res = session.post(
        f"{BASE_URL}/admin/teams",
        headers=headers,
        json={"name": name, "leaderId": leader_id, "reason": "Kiểm thử luồng chuyển nhóm"},
    )
    assert res.status_code == 200, f"Create team {name} failed: {res.text}"
    return res.json()["data"]["id"]


def _user_detail(session, headers, user_id):
    res = session.get(f"{BASE_URL}/admin/users/{user_id}", headers=headers)
    assert res.status_code == 200, f"Get user {user_id} failed: {res.text}"
    return res.json()["data"]


def test_flow():
    print("=== TEST: Sếp trực tiếp tự đồng bộ theo trưởng nhóm ===")

    s = requests.Session()
    headers = _login(s, "01HR", "password123")
    print("PASS: HR Admin login")

    # 1. Tạo 2 trưởng nhóm + 2 nhóm, mỗi nhóm do 1 người làm trưởng.
    suffix = uuid.uuid4().hex[:5].upper()
    mgr1_code = f"MGR1{suffix}"
    mgr2_code = f"MGR2{suffix}"
    sub_code = f"SUB{suffix}"

    mgr1_id = _create_employee(s, headers, mgr1_code, f"Trưởng nhóm A {suffix}", "MANAGER")
    mgr2_id = _create_employee(s, headers, mgr2_code, f"Trưởng nhóm B {suffix}", "MANAGER")
    sub_id = _create_employee(s, headers, sub_code, f"Nhân viên {suffix}", "EMPLOYEE")
    print(f"PASS: Created {mgr1_code}, {mgr2_code}, {sub_code}")

    team1_id = _create_team(s, headers, f"NhomA{suffix}", mgr1_id)
    team2_id = _create_team(s, headers, f"NhomB{suffix}", mgr2_id)
    print(f"PASS: Created teams {team1_id} (leader {mgr1_code}) and {team2_id} (leader {mgr2_code})")

    # 2. Chuyển nhân viên sang nhóm A -> sếp phải là trưởng nhóm A.
    res = s.post(
        f"{BASE_URL}/admin/users/{sub_id}/change-team",
        headers=headers,
        json={"teamId": team1_id, "reason": "Vào nhóm A"},
    )
    assert res.status_code == 200, f"Change team A failed: {res.text}"
    body = res.json()["data"]
    assert body["teamId"] == team1_id
    assert body["managerId"] == mgr1_id, f"Expected manager {mgr1_id}, got {body}"
    assert body["managerName"] == f"Trưởng nhóm A {suffix}"
    print("PASS: Chuyển nhóm A -> sếp tự động là trưởng nhóm A")

    detail = _user_detail(s, headers, sub_id)
    assert detail["teamId"] == team1_id
    assert detail["managerCode"] == mgr1_code, f"Expected managerCode {mgr1_code}, got {detail}"
    print("PASS: Chi tiết nhân sự phản ánh đúng nhóm + sếp")

    # 3. Nhân viên đăng nhập, gửi đơn -> người duyệt là trưởng nhóm A.
    reset_res = s.post(f"{BASE_URL}/admin/users/{sub_id}/reset-password", headers=headers)
    assert reset_res.status_code == 200, f"Reset password failed: {reset_res.text}"
    temp_pass = reset_res.json()["data"]

    sub_headers = _login(s, sub_code, temp_pass)
    chg = s.post(
        f"{BASE_URL}/auth/change-password",
        headers=sub_headers,
        json={"employeeCode": sub_code, "oldPassword": temp_pass, "newPassword": "SubPassword123@"},
    )
    assert chg.status_code == 200, f"Change password failed: {chg.text}"
    sub_headers = _login(s, sub_code, "SubPassword123@")

    req_res = s.post(
        f"{BASE_URL}/requests",
        headers=sub_headers,
        json={
            "type": "WFH",
            "workDate": "2026-12-01",
            "endDate": "2026-12-01",
            "reason": "Kiểm thử luồng duyệt theo trưởng nhóm",
            "payload": json.dumps({"reason": "Kiểm thử"}),
            "draft": False,
        },
    )
    assert req_res.status_code == 200, f"Submit request failed: {req_res.text}"
    req_id = req_res.json()["data"]["id"]
    req_detail = s.get(f"{BASE_URL}/requests/{req_id}", headers=sub_headers)
    assert req_detail.status_code == 200, f"Get request failed: {req_detail.text}"
    assert req_detail.json()["data"]["request"].get("decidedBy") == mgr1_id
    print(f"PASS: Đơn #{req_id} được route tới trưởng nhóm A")

    # 4. Chuyển sang nhóm B -> sếp và đơn chờ bàn giao sang trưởng nhóm B.
    res = s.post(
        f"{BASE_URL}/admin/users/{sub_id}/change-team",
        headers=headers,
        json={"teamId": team2_id, "reason": "Điều chuyển sang nhóm B"},
    )
    assert res.status_code == 200, f"Change team B failed: {res.text}"
    body = res.json()["data"]
    assert body["managerId"] == mgr2_id
    assert body["transferredRequestsCount"] >= 1
    print("PASS: Chuyển nhóm B -> sếp tự động là trưởng nhóm B, đơn chờ được bàn giao")

    req_detail = s.get(f"{BASE_URL}/requests/{req_id}", headers=sub_headers)
    assert req_detail.json()["data"]["request"].get("decidedBy") == mgr2_id
    print("PASS: Đơn chờ đã chuyển người duyệt sang trưởng nhóm B")

    # 5. Sửa hồ sơ chỉ đổi teamId -> sếp đồng bộ theo trưởng nhóm, không cần managerId.
    res = s.put(
        f"{BASE_URL}/admin/users/{sub_id}",
        headers=headers,
        json={"teamId": team1_id, "reason": "Sửa hồ sơ đổi nhóm"},
    )
    assert res.status_code == 200, f"Update employee failed: {res.text}"
    detail = _user_detail(s, headers, sub_id)
    assert detail["managerCode"] == mgr1_code
    print("PASS: PUT hồ sơ đổi teamId -> sếp tự đồng bộ theo trưởng nhóm")

    # 6. API đổi sếp riêng đã bị gỡ.
    legacy = s.post(
        f"{BASE_URL}/admin/users/{sub_code}/change-manager",
        headers=headers,
        json={"newManagerId": mgr2_id, "reason": "Không còn được hỗ trợ"},
    )
    assert legacy.status_code != 200 and not legacy.json().get("success"), legacy.text
    legacy_bulk = s.post(
        f"{BASE_URL}/admin/users/bulk-assign-manager",
        headers=headers,
        json={"userIds": [sub_id], "managerId": mgr2_id, "reason": "Không còn được hỗ trợ"},
    )
    assert legacy_bulk.status_code != 200 and not legacy_bulk.json().get("success"), legacy_bulk.text
    print("PASS: Các API đổi sếp riêng đã bị gỡ")

    # 7. Điều chuyển hàng loạt theo nhóm.
    bulk = s.post(
        f"{BASE_URL}/admin/users/bulk-assign-team",
        headers=headers,
        json={"userIds": [sub_id], "teamId": team2_id, "reason": "Điều chuyển hàng loạt sang nhóm B"},
    )
    assert bulk.status_code == 200, f"Bulk assign team failed: {bulk.text}"
    assert bulk.json()["data"]["updatedCount"] >= 1
    assert _user_detail(s, headers, sub_id)["managerCode"] == mgr2_code
    print("PASS: bulk-assign-team cập nhật nhóm + sếp theo trưởng nhóm")

    # 8. Trưởng nhóm B nghỉ việc -> nhóm B mất trưởng, thành viên về quản lý dự phòng.
    resign = s.post(
        f"{BASE_URL}/admin/users/{mgr2_id}/resign",
        headers=headers,
        json={"reason": "Trưởng nhóm B chuyển công tác"},
    )
    assert resign.status_code == 200, f"Resign manager failed: {resign.text}"
    detail = _user_detail(s, headers, sub_id)
    assert detail["managerCode"] != mgr2_code, "Thành viên không được còn sếp là người đã nghỉ"
    print(f"PASS: Trưởng nhóm B nghỉ -> thành viên về quản lý dự phòng ({detail['managerCode']})")

    # 9. Reactivate trưởng nhóm B.
    reactivate = s.put(
        f"{BASE_URL}/admin/users/{mgr2_id}",
        headers=headers,
        json={"status": "ACTIVE", "reason": "Kích hoạt lại tài khoản kiểm thử"},
    )
    assert reactivate.status_code == 200, f"Reactivate failed: {reactivate.text}"
    active_users = s.get(f"{BASE_URL}/admin/users/active", headers=headers).json()["data"]
    assert any(u["employeeCode"] == mgr2_code for u in active_users)
    print("PASS: Reactivate trưởng nhóm B")

    # 10. Dọn dẹp: xóa cứng nhân sự kiểm thử rồi xóa nhóm.
    for uid in (sub_id, mgr1_id, mgr2_id):
        deleted = s.delete(f"{BASE_URL}/admin/users/{uid}", headers=headers)
        assert deleted.status_code == 200, f"Delete user {uid} failed: {deleted.text}"
    for team_id in (team1_id, team2_id):
        deleted = s.delete(f"{BASE_URL}/admin/teams/{team_id}", headers=headers)
        assert deleted.status_code == 200, f"Delete team {team_id} failed: {deleted.text}"
    print("PASS: Dọn dẹp nhân sự + nhóm kiểm thử")

    print("\n============================================================")
    print("🎉 ALL TEAM-DRIVEN MANAGER FLOW TESTS PASSED 100%!")
    print("============================================================")


if __name__ == "__main__":
    test_flow()
