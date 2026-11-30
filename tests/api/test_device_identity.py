#!/usr/bin/env python3
"""Định danh thiết bị bằng device key ngẫu nhiên + fingerprint phần cứng.

Kiểm tra các quy tắc mới:
  1. Device key của người A không dùng được cho tài khoản B (409, không tạo yêu cầu).
  2. Máy B có cùng cấu hình phần cứng với máy đã duyệt của A KHÔNG bị chặn —
     định danh là device key, fingerprint phần cứng chỉ để đối chiếu.
  3. Thiết bị chưa duyệt / của người khác → lớp DEVICE fail khi chấm công.
  4. Tự nhận lại thiết bị đăng ký trước bản nâng cấp qua legacyFingerprint
     (cùng id, đổi sang key mới, không tạo thêm hàng).

Chạy: python3 tests/api/test_device_identity.py
"""
import json, os, subprocess, sys, urllib.request, urllib.error, uuid

B = os.environ.get('API_BASE', 'http://localhost:8080/api/v1')
PREFIX = 'dev-tid-' + uuid.uuid4().hex[:8] + '-'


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
    assert c == 200, j
    return j['data']


def psql(sql):
    return subprocess.run(
        ['psql', '-h', '127.0.0.1', '-p', os.environ.get('PGPORT', '5432'),
         '-U', subprocess.check_output(['whoami']).decode().strip(),
         '-d', 'pulse_db', '-tAc', sql], capture_output=True, text=True).stdout.strip()


EXTRA_DEVICE_IDS = []


def cleanup():
    psql(f"delete from devices where device_fingerprint like '{PREFIX}%'")
    if EXTRA_DEVICE_IDS:
        ids = "','".join(EXTRA_DEVICE_IDS)
        psql(f"delete from devices where id in ('{ids}')")
        EXTRA_DEVICE_IDS.clear()
    psql(f"delete from audit_logs where reason like '%{PREFIX}%'")


FAILED = []


def check(name, cond, extra=''):
    print(('PASS ' if cond else 'FAIL ') + name + ((' — ' + str(extra)[:400]) if extra and not cond else ''))
    if not cond:
        FAILED.append(name)


def register(token, key, hw, legacy=None, reason='TID test thêm thiết bị'):
    body = {'deviceKey': key, 'hardwareFingerprint': hw, 'deviceName': 'TID test device',
            'reason': reason, 'wifiBssid': 'ACT_OFFICE'}
    if legacy:
        body['legacyFingerprint'] = legacy
    return call('POST', '/devices/request', token, body)


def device_layer(punch):
    return next((l for l in ((punch.get('data') or {}).get('layers') or [])
                 if l.get('layer') == 'DEVICE'), {})


def insert_legacy_row(employee='136ACT'):
    """Tạo hàng thiết bị đúng định dạng cũ (web-…) như dữ liệu trước bản nâng cấp."""
    legacy_fp = 'web-' + uuid.uuid4().hex[:12]
    owner = psql(f"select id from users where employee_code='{employee}'")
    did = str(uuid.uuid4())
    psql("insert into devices (id, user_id, device_fingerprint, is_approved, created_at, updated_at) "
         f"values ('{did}', '{owner}', '{legacy_fp}', true, now(), now())")
    EXTRA_DEVICE_IDS.append(did)
    return legacy_fp, did


cleanup()
E = login('136ACT')          # chủ máy
O = login('138ACT')          # người khác dùng chung máy
H = login('01HR')

K_E = PREFIX + 'KEY-E'
K_O = PREFIX + 'KEY-O'
HW_SHARED = 'hw-' + uuid.uuid4().hex

# ── 1. Đăng ký máy cho E rồi HR duyệt ──────────────────────────
c, j = register(E['accessToken'], K_E, HW_SHARED)
check('E đăng ký được thiết bị', c == 200, (c, j))
did_e = j['data']['id']
c, j = call('POST', f'/admin/devices/{did_e}/approve', H['accessToken'])
check('HR duyệt được thiết bị của E', c == 200 and j['data']['isApproved'] is True, (c, j))

# ── 2. Device key của E không dùng được cho tài khoản O ────────
c, j = register(O['accessToken'], K_E, HW_SHARED)
msg = (j.get('message') or '')
check('Key của E bị chặn khi O đăng ký (409)', c == 409, (c, j))
check('Thông báo nói rõ đã đăng ký bởi ai', 'đã được đăng ký bởi' in msg, msg)

# ── 3. O dùng key mới, cùng cấu hình phần cứng → không bị chặn vì cấu hình
c, j = call('GET', f'/devices/quota?deviceKey={K_O}', O['accessToken'])
within_o = bool((j.get('data') or {}).get('withinQuota'))
c, j = register(O['accessToken'], K_O, HW_SHARED)
check('O đăng ký được key mới', c == 200, (c, j))
did_o = j['data']['id']
check('Kết quả đúng theo hạn mức — cấu hình trùng không ép sang chờ duyệt',
      j['data']['isApproved'] == within_o, (within_o, j['data']))

# ── 4. HR thấy fingerprint phần cứng để đối chiếu ──────────────
c, j = call('GET', '/admin/devices', H['accessToken'])
row = next((d for d in j.get('data') or [] if d.get('deviceFingerprint') == K_O), None)
check('HR thấy thiết bị của O', row is not None, K_O)
if row:
    check('HR thấy fingerprint phần cứng', row.get('hardwareFingerprint') == HW_SHARED,
          row.get('hardwareFingerprint'))

# ── 5. Chấm công: máy của người khác vẫn bị chặn
punch = {'latitude': 21.0285, 'longitude': 105.8542, 'accuracyMeters': 10.0,
         'ipAddress': '127.0.0.1', 'hardwareFingerprint': HW_SHARED}
c, j = call('POST', '/attendance/check-in', O['accessToken'], dict(punch, deviceKey=K_O))
dl = device_layer(j)
check('O chấm bằng máy của mình → lớp DEVICE đúng theo trạng thái duyệt',
      dl.get('passed') is within_o, (within_o, dl))

c, j = call('POST', '/attendance/check-in', O['accessToken'], dict(punch, deviceKey=K_E))
dl = device_layer(j)
check('O chấm bằng key của E → lớp DEVICE fail', dl.get('passed') is False, dl)
check('Lý do nêu rõ máy của người khác', 'đã được đăng ký bởi' in (dl.get('detail') or ''), dl)

# ── 6. Thiết bị cũ (fingerprint kiểu cũ web-…) tự nhận lại, không tạo thêm hàng
K_NEW = PREFIX + 'NEW'
LEGACY_WEB, did_old = insert_legacy_row('136ACT')
c, j = register(E['accessToken'], K_NEW, HW_SHARED, legacy=LEGACY_WEB)
check('Yêu cầu legacy dùng lại đúng hàng cũ', c == 200 and j['data']['id'] == did_old, (c, j))
check('Hàng cũ đã đổi sang device key mới', j['data']['deviceFingerprint'] == K_NEW, j['data'])
check('Không còn hàng legacy trùng lặp',
      psql(f"select count(*) from devices where device_fingerprint='{LEGACY_WEB}'") == '0')

# ── 7. Check-in tương thích ngược + tự nhận thiết bị cũ khi chấm công
c, j = call('POST', '/attendance/check-in', E['accessToken'],
            dict(punch, deviceFingerprint=K_NEW))   # client cũ chỉ gửi deviceFingerprint
dl = device_layer(j)
check('Client cũ gửi deviceFingerprint vẫn chấm được', dl.get('passed') is True, dl)

K_CI = PREFIX + 'KEY-CI'
LEGACY_WEB2, did_old2 = insert_legacy_row('136ACT')
c, j = call('POST', '/attendance/check-in', E['accessToken'],
            dict(punch, deviceKey=K_CI, legacyFingerprint=LEGACY_WEB2))
dl = device_layer(j)
check('Check-in tự nhận lại hàng cũ qua legacyFingerprint', dl.get('passed') is True, dl)
check('Hàng cũ đã đổi sang key lúc chấm công',
      psql(f"select device_fingerprint from devices where id='{did_old2}'") == K_CI,
      psql(f"select device_fingerprint from devices where id='{did_old2}'"))

# legacyFingerprint phải đúng định dạng cũ (web-…), không được nhận key mới dev-…
K_CI2 = PREFIX + 'KEY-CI2'
c, j = call('POST', '/attendance/check-in', E['accessToken'],
            dict(punch, deviceKey=K_CI2, legacyFingerprint=K_NEW))
dl = device_layer(j)
check('Không adopt nhầm khi legacyFingerprint là key mới', dl.get('passed') is False
      and 'chưa được đăng ký' in (dl.get('detail') or ''), dl)

K_NEG = PREFIX + 'NEG'
register(E['accessToken'], K_NEG, HW_SHARED, legacy=K_NEW)
check('Registration cũng không adopt key mới qua legacyFingerprint',
      psql(f"select device_fingerprint from devices where id='{did_old}'") == K_NEW)

# ── 8. HR xoá thiết bị → máy trở về chưa đăng ký, đăng ký lại trong hạn mức là dùng được
HW_REV = 'hw-' + uuid.uuid4().hex
K_REV = PREFIX + 'REV'
c, j = register(E['accessToken'], K_REV, HW_REV)
did_rev = j['data']['id']
psql(f"update devices set is_approved=true where id='{did_rev}'")  # chắc chắn đang active
c, j = call('DELETE', f'/admin/devices/{did_rev}', H['accessToken'], {'reason': 'TID xoá để test'})
check('HR xoá được thiết bị', c == 200 and j['data']['deleted'] is True, (c, j))
check('Hàng thiết bị đã bị xoá khỏi DB',
      psql(f"select count(*) from devices where id='{did_rev}'") == '0')

dl = device_layer(call('POST', '/attendance/check-in', E['accessToken'],
                       dict(punch, deviceKey=K_REV))[1])
check('Chấm công bằng thiết bị đã xoá bị chặn', dl.get('passed') is False, dl)

c, j = call('GET', f'/devices/quota?deviceKey={K_REV}', E['accessToken'])
within_after_delete = bool((j.get('data') or {}).get('withinQuota'))
c, j = register(E['accessToken'], K_REV, HW_REV)   # đăng ký lại đúng key
check('Đăng ký lại sau khi xoá đúng theo hạn mức (còn chỗ → kích hoạt ngay)',
      c == 200 and j['data']['isApproved'] == within_after_delete,
      (within_after_delete, c, j))

dl = device_layer(call('POST', '/attendance/check-in', E['accessToken'],
                       dict(punch, deviceKey=K_REV))[1])
check('Đăng ký lại → lớp DEVICE khớp trạng thái duyệt',
      dl.get('passed') is within_after_delete, dl)

cleanup()
print()
if FAILED:
    print(f'{len(FAILED)} FAILED: {FAILED}')
    sys.exit(1)
print('ALL PASS')
