#!/usr/bin/env python3
"""OKR cấp cao — nộp không qua duyệt nội bộ, HR xem/tổng hợp & xuất Excel.

Dùng tài khoản quản lý không có quản lý trực tiếp (06ACT) trong năm test:
- nộp OKR → trạng thái CHỜ TRÌNH CẤP CAO, không nằm trong danh sách duyệt;
- HR thấy trong danh sách OKR cấp cao và tải được file Excel;
- không ai duyệt/chấm thay trong hệ thống;
- nhân viên thường không gọi được API tổng hợp của HR.
"""
import os
import sys

import requests

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import okr_test_data as T  # noqa: E402
from okr_test_utils import h, login

BASE = os.environ.get("API_BASE", "http://localhost:8080/api/v1")
YEAR = T.TEST_YEAR
TOP_LEVEL_CODE = "06ACT"


def main():
    T.cleanup()
    try:
        _run()
        print("✓ Top-level: nộp OKR trình cấp cao, HR tổng hợp + xuất Excel, chặn duyệt nội bộ")
    finally:
        T.cleanup()


def _run():
    T.create_cycle()
    top = login(TOP_LEVEL_CODE)
    hr = login("01HR")
    employee = login("136ACT")

    T.add_objectives(top)
    T.submit_setup(top)

    my = requests.get(f"{BASE}/okr/my-okr?year={YEAR}", headers=h(top))
    assert my.status_code == 200, my.text
    assert my.json()["data"]["status"] == "submitted"

    # HR thấy hồ sơ trong danh sách cấp cao, trạng thái chờ trình.
    r = requests.get(f"{BASE}/okr/admin/top-level?year={YEAR}", headers=h(hr))
    assert r.status_code == 200, r.text
    records = r.json()["data"]["records"]
    row = next((x for x in records if x["employeeCode"] == TOP_LEVEL_CODE), None)
    assert row, f"Không thấy {TOP_LEVEL_CODE} trong danh sách OKR cấp cao: {records}"
    assert row["status"] == "CHO_TRINH_CAP_CAO", row

    # Excel tải được và là file xlsx.
    x = requests.get(f"{BASE}/okr/admin/top-level/export?year={YEAR}", headers=h(hr))
    assert x.status_code == 200, x.text
    assert x.content[:2] == b"PK", "File xuất không phải XLSX"
    assert "spreadsheetml" in x.headers.get("Content-Type", ""), x.headers

    # Không đi vào danh sách duyệt nội bộ.
    approvals = requests.get(f"{BASE}/okr/team-approvals?year={YEAR}", headers=h(hr)).json()["data"]
    assert all(a["employeeCode"] != TOP_LEVEL_CODE for a in approvals), approvals

    # Không ai duyệt thay hồ sơ cấp cao trong hệ thống.
    approve = requests.post(
        f"{BASE}/okr/reviews/{row['reviewId']}/approve?action=APPROVE",
        headers=h(hr), json={"feedback": "Duyệt thay cấp cao"},
    )
    assert approve.status_code == 409, approve.text

    # Nhân viên thường không xem/tải được báo cáo cấp cao.
    for path in ("/okr/admin/top-level", "/okr/admin/top-level/export"):
        denied = requests.get(f"{BASE}{path}?year={YEAR}", headers=h(employee))
        assert denied.status_code == 403, (path, denied.status_code, denied.text)


if __name__ == "__main__":
    main()
