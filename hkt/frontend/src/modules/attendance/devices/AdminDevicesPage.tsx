import React, { useEffect, useMemo, useState } from 'react';
import { Check, Clock, Fingerprint, Laptop, MonitorSmartphone, Search, ShieldCheck, Smartphone, Tablet, Trash2, X } from 'lucide-react';
import { Badge } from '../../../components/common/Badge';
import { Modal } from '../../../components/common/Modal';
import { Panel } from '../../../components/common/Panel';

interface Device {
  id: string;
  deviceFingerprint: string;
  deviceModel?: string;
  osVersion?: string;
  deviceType?: 'DESKTOP' | 'MOBILE' | 'TABLET' | 'UNKNOWN';
  userAgent?: string;
  requestReason?: string;
  hardwareFingerprint?: string;
  hardwareMismatchAt?: string;
  isApproved: boolean;
  userId: string;
  lastActiveAt?: string;
  createdAt?: string;
  ownerName?: string;
  employeeCode?: string;
  teamName?: string;
  ownerStatus?: string;
}

const authHeaders = (): Record<string, string> => {
  try { const u = JSON.parse(localStorage.getItem('pulse_auth_user') || '{}'); return u?.accessToken ? { Authorization: `Bearer ${u.accessToken}` } : {}; } catch { return {}; }
};

const fmtDateTime = (iso?: string) => (iso ? new Date(iso).toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' }) : '—');

const TYPE_META: Record<string, { Icon: React.ComponentType<{ className?: string }>; label: string }> = {
  DESKTOP: { Icon: Laptop, label: 'Máy tính' },
  MOBILE: { Icon: Smartphone, label: 'Điện thoại' },
  TABLET: { Icon: Tablet, label: 'Máy tính bảng' },
  UNKNOWN: { Icon: MonitorSmartphone, label: 'Không rõ' },
};
const typeMeta = (t?: string) => TYPE_META[t || 'UNKNOWN'] ?? TYPE_META.UNKNOWN;

/** Chữ cái đầu của tên — đệm avatar chủ sở hữu. */
const initials = (name?: string) => {
  const parts = (name || '').trim().split(/\s+/).filter(Boolean);
  if (!parts.length) return '?';
  return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
};

/** Bỏ dấu tiếng Việt để tìm "nguyen" khớp "Nguyễn" (NFD không tách được đ). */
const norm = (s?: string) => (s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/gi, 'd').toLowerCase();

/** Một dòng thiết bị — chủ sở hữu là thông tin chính, thiết bị là thông tin phụ. */
const DeviceRow: React.FC<{
  device: Device;
  actions: React.ReactNode;
}> = ({ device, actions }) => {
  const { Icon, label } = typeMeta(device.deviceType);
  return (
    <section
      className={`flex flex-wrap items-start gap-3 rounded-xl border px-3.5 py-3 transition-colors sm:flex-nowrap ${
        !device.isApproved ? 'border-status-warn-line bg-status-warn-soft/30' : 'border-line bg-surface hover:border-line-hover'
      }`}
    >
      <div
        className="grid shrink-0 place-items-center rounded-full border border-accent-line bg-accent-soft font-display text-[11px] font-extrabold text-accent-dark"
        style={{ width: 34, height: 34 }}
        aria-hidden
      >
        {initials(device.ownerName)}
      </div>
      <div className="min-w-0 flex-1 basis-[calc(100%-46px)] space-y-1 sm:basis-auto">
        {/* Chủ sở hữu — HR cần thấy dòng này trước tiên */}
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-[13.5px] font-bold tracking-[-0.01em] text-ink">
            {device.ownerName || device.userId.slice(0, 8)}
          </span>
          {device.employeeCode && (
            <span className="font-mono text-[10.5px] font-semibold text-ink-muted">{device.employeeCode}</span>
          )}
          {device.teamName && <Badge variant="gray">{device.teamName}</Badge>}
          {device.isApproved ? <Badge variant="ok">đã duyệt</Badge> : <Badge variant="warn">chờ duyệt</Badge>}
          {device.ownerStatus && device.ownerStatus !== 'ACTIVE' && <Badge variant="gray">đã nghỉ</Badge>}
          {device.hardwareMismatchAt && (
            <span title={`Phát hiện ${fmtDateTime(device.hardwareMismatchAt)}`}>
              <Badge variant="warn">cấu hình máy đã đổi</Badge>
            </span>
          )}
        </div>
        {/* Thiết bị: loại + tên + OS */}
        <div className="flex flex-wrap items-center gap-1.5 text-[11.5px] text-ink-secondary">
          <span className="inline-flex items-center gap-1 rounded-md bg-surface-secondary px-1.5 py-[2px] text-[10.5px] font-semibold">
            <Icon className="h-3 w-3" />
            {label}
          </span>
          <span className="font-semibold">{device.deviceModel || 'Thiết bị'}</span>
          <span className="rounded-md bg-surface-secondary px-1.5 py-[2px] text-[10.5px] font-semibold text-ink-muted">
            {device.osVersion || 'Web'}
          </span>
        </div>
        {/* Lý do nhân viên nhập — chỉ cần thiết khi đang chờ duyệt */}
        {!device.isApproved && device.requestReason && (
          <div className="rounded-lg border border-status-warn-line bg-status-warn-soft/40 px-2.5 py-1.5 text-[11px] text-ink-secondary">
            <span className="font-semibold text-ink">Lý do: </span>
            {device.requestReason}
          </div>
        )}
        <div className="inline-flex flex-wrap items-center gap-1 font-mono text-[10.5px] text-ink-muted">
          <Fingerprint className="h-2.5 w-2.5" />
          {device.deviceFingerprint}
          {device.hardwareFingerprint && <span className="opacity-70">· {device.hardwareFingerprint}</span>}
        </div>
        <div className="flex flex-wrap gap-x-3 gap-y-1 pt-0.5 text-[11px] text-ink-muted">
          {!device.isApproved && <span className="inline-flex items-center gap-1"><Clock className="h-2.5 w-2.5" />Yêu cầu {fmtDateTime(device.createdAt)}</span>}
          <span className="inline-flex items-center gap-1"><Clock className="h-2.5 w-2.5" />
            {device.lastActiveAt ? `Hoạt động ${fmtDateTime(device.lastActiveAt)}` : 'Chưa chấm công lần nào'}
          </span>
        </div>
      </div>
      {actions && <div className="flex w-full shrink-0 gap-1.5 sm:w-auto sm:flex-col">{actions}</div>}
    </section>
  );
};

const actionBtn = 'inline-flex h-[29px] flex-1 items-center justify-center gap-1.5 rounded-lg px-2.5 text-[11.5px] font-semibold transition-colors sm:flex-none';

export const AdminDevicesPage: React.FC = () => {
  const [devices, setDevices] = useState<Device[]>([]);
  const [query, setQuery] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  /** Thiết bị đang mở hộp thoại xoá — lý do (không bắt buộc) được lưu vào nhật ký. */
  const [deleteTarget, setDeleteTarget] = useState<Device | null>(null);
  const [deleteReason, setDeleteReason] = useState('');

  const load = () => {
    fetch('/api/v1/admin/devices', { headers: authHeaders() })
      .then(r => r.json()).then(j => { if (Array.isArray(j?.data)) setDevices(j.data); else setError(j?.message || 'Không tải được thiết bị'); })
      .catch(() => setError('Không tải được thiết bị'));
  };

  useEffect(() => { load(); }, []);

  const showToast = (m: string) => { setToast(m); setTimeout(() => setToast(null), 2500); };

  const approve = async (d: Device) => {
    const res = await fetch(`/api/v1/admin/devices/${d.id}/approve`, {
      method: 'POST', headers: { 'Content-Type': 'application/json', ...authHeaders() }, body: '{}',
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok) { setError(json?.message || 'Thao tác thất bại'); return; }
    setError(null);
    showToast('Đã duyệt thiết bị');
    load();
  };

  const confirmDelete = async () => {
    const d = deleteTarget;
    if (!d) return;
    const res = await fetch(`/api/v1/admin/devices/${d.id}`, {
      method: 'DELETE', headers: { 'Content-Type': 'application/json', ...authHeaders() },
      body: JSON.stringify({ reason: deleteReason.trim() }),
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok) { setError(json?.message || 'Thao tác thất bại'); return; }
    setError(null);
    setDeleteTarget(null);
    setDeleteReason('');
    showToast('Đã xoá thiết bị');
    load();
  };

  // Số đếm trên bìa tóm tắt luôn tính trên toàn bộ thiết bị, không theo từ khóa.
  const totals = useMemo(() => ({
    pending: devices.filter(d => !d.isApproved).length,
    active: devices.filter(d => d.isApproved).length,
  }), [devices]);

  const visible = useMemo(() => {
    const q = norm(query.trim());
    if (!q) return devices;
    return devices.filter(d =>
      [d.ownerName, d.employeeCode, d.teamName, d.deviceModel, d.osVersion, d.deviceFingerprint, d.requestReason]
        .some(v => norm(v).includes(q)));
  }, [devices, query]);

  const { pending, active } = useMemo(() => ({
    pending: visible.filter(d => !d.isApproved),
    active: visible.filter(d => d.isApproved),
  }), [visible]);

  const emptyText = (fallback: string) => (query.trim() ? 'Không tìm thấy thiết bị khớp từ khóa.' : fallback);

  return (
    <div className="mx-auto max-w-4xl space-y-4 pb-24">
      {toast && (
        <div className="fixed right-6 top-16 z-[100] rounded-lg bg-status-ok px-4 py-2 text-xs font-semibold text-on-ok shadow-sm">
          {toast}
        </div>
      )}

      {/* Đầu trang — mockup `.phead` */}
      <div className="min-w-0">
        <div className="inline-flex items-center gap-1.5 text-[10.5px] font-extrabold uppercase tracking-[0.08em] text-accent-dark">
          <ShieldCheck className="h-3.5 w-3.5" />
          Quản trị HR
        </div>
        <div className="mt-1.5 flex flex-wrap items-center gap-2">
          <h1 className="font-display text-xl font-extrabold tracking-tight text-ink sm:text-[23px]">
            Thiết bị chấm công
          </h1>
          <Badge variant="accent">S11</Badge>
        </div>
        <p className="mt-1 text-xs text-ink-muted">
          Chỉ thiết bị đã duyệt mới được chấm công — xoá thiết bị trả máy về trạng thái chưa đăng ký.
        </p>
      </div>

      {error && (
        <div className="rounded-xl border border-status-danger-line bg-status-danger-soft p-3 text-sm text-status-danger">
          {error}
        </div>
      )}

      {/* Tìm theo nhân viên / mã / nhóm / thiết bị — bỏ dấu tiếng Việt */}
      <div className="relative">
        <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-ink-muted" />
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Tìm theo tên, mã nhân viên, nhóm hoặc thiết bị…"
          aria-label="Tìm thiết bị theo nhân viên, mã, nhóm, tên máy"
          className="w-full rounded-lg border border-line bg-surface py-2 pl-8 pr-2.5 text-xs text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none"
        />
      </div>

      {/* Bìa tóm tắt */}
      <div className="overflow-hidden rounded-[16px] border border-line bg-ink px-5 py-4 text-canvas">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <div className="text-[10.5px] font-extrabold uppercase tracking-[0.08em] text-canvas/60">
              Thiết bị tin cậy
            </div>
            <div className="mt-1 font-display text-lg font-extrabold">Quản lý thiết bị chấm công</div>
            <p className="mt-1 max-w-xl text-xs leading-relaxed text-canvas/75">
              Thiết bị trong hạn mức được kích hoạt ngay khi nhân viên đăng ký; chỉ máy vượt
              hạn mức cần HR duyệt. Xoá thiết bị có hiệu lực tức thì — máy phải đăng ký lại
              mới chấm công được.
            </p>
          </div>
          <dl className="flex gap-6">
            <div>
              <dd className="font-display text-2xl font-extrabold tabular-nums">{totals.pending}</dd>
              <dt className="text-[11px] text-canvas/60">chờ duyệt</dt>
            </div>
            <div>
              <dd className="font-display text-2xl font-extrabold tabular-nums">{totals.active}</dd>
              <dt className="text-[11px] text-canvas/60">đang hoạt động</dt>
            </div>
          </dl>
        </div>
      </div>

      <Panel
        title="Chờ duyệt"
        subtitle="Yêu cầu thêm thiết bị vượt hạn mức — duyệt để cho phép chấm công"
        action={<Badge variant="warn">{pending.length} thiết bị</Badge>}
        bodyClassName="space-y-2.5"
      >
        {pending.length === 0 && (
          <div className="py-2 text-xs text-ink-muted">{emptyText('Không có yêu cầu chờ duyệt.')}</div>
        )}
        {pending.map((d) => (
          <DeviceRow
            key={d.id}
            device={d}
            actions={
              <>
                <button type="button" onClick={() => approve(d)} className={`${actionBtn} bg-accent text-on-accent hover:bg-accent-hover`}>
                  <Check className="h-3 w-3" />
                  Duyệt
                </button>
                <button
                  type="button"
                  onClick={() => { setDeleteTarget(d); setDeleteReason(''); }}
                  className={`${actionBtn} border border-status-danger-line bg-surface text-status-danger hover:bg-status-danger-soft`}
                >
                  <X className="h-3 w-3" />
                  Xoá
                </button>
              </>
            }
          />
        ))}
      </Panel>

      <Panel
        title="Đang hoạt động"
        subtitle="Thiết bị đã duyệt — đang chấm công được"
        action={<Badge variant="ok">{active.length} thiết bị</Badge>}
        bodyClassName="space-y-2.5"
      >
        {active.length === 0 && (
          <div className="py-2 text-xs text-ink-muted">{emptyText('Chưa có thiết bị nào đang hoạt động.')}</div>
        )}
        {active.map((d) => (
          <DeviceRow
            key={d.id}
            device={d}
            actions={
              <button
                type="button"
                onClick={() => { setDeleteTarget(d); setDeleteReason(''); }}
                className={`${actionBtn} border border-status-danger-line bg-surface text-status-danger hover:bg-status-danger-soft`}
              >
                <Trash2 className="h-3 w-3" />
                Xoá thiết bị
              </button>
            }
          />
        ))}
      </Panel>

      <p className="text-[11px] text-ink-muted">
        Duyệt thiết bị có hiệu lực ngay. Xoá thiết bị chỉ bỏ đăng ký — lịch sử chấm công vẫn được giữ.
      </p>

      {/* Hộp thoại xoá — lý do không bắt buộc, vẫn được lưu vào nhật ký */}
      <Modal
        isOpen={!!deleteTarget}
        onClose={() => { setDeleteTarget(null); setDeleteReason(''); }}
        title={deleteTarget?.isApproved ? 'Xoá thiết bị' : 'Xoá yêu cầu đăng ký'}
        maxWidth="lg"
      >
        <div className="space-y-3">
          <div className="rounded-lg border border-line bg-canvas px-3 py-2.5 text-xs text-ink-secondary">
            <div className="font-semibold text-ink">
              {deleteTarget ? `${typeMeta(deleteTarget.deviceType).label} · ${deleteTarget.deviceModel || 'Thiết bị'}` : 'Thiết bị'}
            </div>
            <div className="mt-0.5 text-[11px] text-ink-muted">
              {deleteTarget?.ownerName || deleteTarget?.userId.slice(0, 8) || '—'}
              {deleteTarget?.employeeCode ? ` · ${deleteTarget.employeeCode}` : ''}
              {deleteTarget?.teamName ? ` · ${deleteTarget.teamName}` : ''}
              {' · '}
              <span className="font-mono text-[10.5px]">{deleteTarget?.deviceFingerprint}</span>
            </div>
            {deleteTarget?.requestReason && !deleteTarget.isApproved && (
              <div className="mt-1 text-[11px] text-ink-secondary">
                <span className="font-semibold text-ink">Lý do nhân viên: </span>
                {deleteTarget.requestReason}
              </div>
            )}
          </div>
          <p className="text-[11px] text-ink-secondary">
            Máy sẽ bị bỏ khỏi danh sách và phải đăng ký lại mới chấm công được. Lịch sử chấm công vẫn được giữ.
          </p>
          <div>
            <div className="mb-1.5 text-[11px] font-semibold text-ink">Lý do (không bắt buộc)</div>
            <div className="mb-2 flex flex-wrap gap-1.5">
              {['Mất máy', 'Đổi thiết bị mới', 'Thiết bị lạ / nghi ngờ'].map((r) => (
                <button
                  key={r}
                  type="button"
                  onClick={() => setDeleteReason(r)}
                  className={`rounded-full border px-2.5 py-1 text-[11px] font-semibold transition-colors ${
                    deleteReason === r
                      ? 'border-accent bg-accent-soft text-accent-dark'
                      : 'border-line bg-surface text-ink-secondary hover:border-line-hover'
                  }`}
                >
                  {r}
                </button>
              ))}
            </div>
            <textarea
              rows={3}
              className="w-full rounded-lg border border-line bg-surface p-2.5 text-sm text-ink"
              placeholder="Ghi chú cho nhật ký kiểm toán (không bắt buộc)"
              value={deleteReason}
              onChange={(e) => setDeleteReason(e.target.value)}
            />
          </div>
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => { setDeleteTarget(null); setDeleteReason(''); }}
              className="rounded-lg border border-line px-3 py-1.5 text-xs font-semibold text-ink-secondary"
            >
              Huỷ
            </button>
            <button
              type="button"
              onClick={confirmDelete}
              className="inline-flex items-center gap-1.5 rounded-lg bg-status-danger px-3 py-1.5 text-xs font-semibold text-white transition-opacity hover:opacity-90"
            >
              <Trash2 className="h-3 w-3" />
              {deleteTarget?.isApproved ? 'Xoá thiết bị' : 'Xoá yêu cầu'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
