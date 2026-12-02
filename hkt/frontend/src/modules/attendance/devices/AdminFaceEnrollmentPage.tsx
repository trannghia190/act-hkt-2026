import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Clock,
  Image as ImageIcon,
  ScanFace,
  Search,
  ShieldCheck,
  Users,
  X,
  ZoomIn,
} from 'lucide-react';
import { Badge } from '../../../components/common/Badge';
import { Modal } from '../../../components/common/Modal';
import { Panel } from '../../../components/common/Panel';
import { useAuth } from '../../../context/AuthContext';

interface FaceEnrollmentRequest {
  id: string;
  userId: string;
  employeeCode?: string;
  fullName?: string;
  email?: string;
  teamName?: string;
  departmentName?: string;
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'SUPERSEDED';
  submittedAt?: string;
  reviewerName?: string;
  reviewedAt?: string;
  rejectReason?: string;
  frontalPhoto?: string;
  leftPhoto?: string;
  rightPhoto?: string;
}

/** Hồ sơ sinh trắc học đang active (Core Service đọc từ AI, không trả vector/ảnh). */
interface FaceIdentity {
  employeeCode: string;
  fullName?: string;
  department?: string;
  hasFaceVector: boolean;
  enrolledAt?: string;
}

const authHeaders = (): Record<string, string> => {
  try {
    const u = JSON.parse(localStorage.getItem('pulse_auth_user') || '{}');
    return u?.accessToken ? { Authorization: `Bearer ${u.accessToken}` } : {};
  } catch {
    return {};
  }
};

const fmtDateTime = (iso?: string) =>
  iso
    ? new Date(iso).toLocaleString('vi-VN', {
        day: '2-digit',
        month: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
      })
    : '—';

const initials = (name?: string) => {
  const parts = (name || '').trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'NV';
  return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
};

/** Bỏ dấu tiếng Việt để tìm kiếm không phân biệt dấu. */
const norm = (s?: string) =>
  (s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd').replace(/Đ/g, 'D').toLowerCase();

const actionBtn =
  'inline-flex h-7 items-center gap-1 rounded-md px-2 text-[11px] font-semibold transition-colors disabled:opacity-50';

interface PhotoSource {
  src: string;
  label: string;
}

/** Trạng thái xem ảnh phóng to: danh sách ảnh + ảnh đang xem. */
interface PhotoPreview {
  photos: PhotoSource[];
  index: number;
}

const PhotoThumb: React.FC<{
  src?: string;
  label: string;
  size?: number;
  /** Mở trình xem ảnh lớn; không truyền thì ảnh chỉ để xem cỡ nhỏ. */
  onOpen?: () => void;
}> = ({ src, label, size = 86, onOpen }) => (
  <figure className="shrink-0" style={{ width: size }}>
    {src ? (
      <button
        type="button"
        onClick={onOpen}
        aria-label={`Xem ảnh ${label} phóng to`}
        title={`Bấm để xem ảnh ${label} lớn hơn`}
        className="group relative block overflow-hidden rounded-lg border border-line bg-canvas transition-colors hover:border-accent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
      >
        <img
          src={src}
          alt={`Ảnh ${label}`}
          className="object-cover"
          style={{ width: size, height: size }}
        />
        <span className="pointer-events-none absolute inset-0 grid place-items-center bg-ink/0 opacity-0 transition-opacity group-hover:bg-ink/40 group-hover:opacity-100 group-focus-visible:bg-ink/40 group-focus-visible:opacity-100">
          <ZoomIn className="h-5 w-5 text-canvas" />
        </span>
      </button>
    ) : (
      <div
        className="grid place-items-center rounded-lg border border-dashed border-line bg-canvas text-ink-muted"
        style={{ width: size, height: size }}
      >
        <ImageIcon className="h-5 w-5" />
      </div>
    )}
    <figcaption className="mt-1 truncate text-center text-[10px] text-ink-muted">{label}</figcaption>
  </figure>
);

/** Lớp phủ xem ảnh phóng to — đè lên modal chi tiết, hỗ trợ phím mũi tên/ESC. */
const PhotoLightbox: React.FC<{
  preview: PhotoPreview | null;
  onClose: () => void;
  onNavigate: (delta: number) => void;
}> = ({ preview, onClose, onNavigate }) => {
  useEffect(() => {
    if (!preview) return;
    // Chặn ở pha capture để phím ESC không chạy xuống listener của modal bên dưới:
    // đóng ảnh lớn bằng ESC phải giữ nguyên hộp "Đối chiếu ảnh đăng ký khuôn mặt".
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        onClose();
      } else if (e.key === 'ArrowLeft') {
        e.stopPropagation();
        onNavigate(-1);
      } else if (e.key === 'ArrowRight') {
        e.stopPropagation();
        onNavigate(1);
      }
    };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, [preview, onClose, onNavigate]);

  if (!preview) return null;
  const current = preview.photos[preview.index];
  if (!current) return null;
  const many = preview.photos.length > 1;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Xem ảnh ${current.label} phóng to`}
      className="fixed inset-0 z-[60] flex flex-col bg-ink/90 p-4 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        className="mx-auto flex w-full max-w-5xl items-center justify-between gap-3 text-canvas"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="min-w-0 truncate text-xs font-semibold">
          {current.label}
          {many && (
            <span className="ml-2 font-normal text-canvas/60">
              {preview.index + 1}/{preview.photos.length}
            </span>
          )}
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng ảnh phóng to"
          className="grid h-8 w-8 shrink-0 place-items-center rounded-md text-canvas/80 transition-colors hover:bg-canvas/15 hover:text-canvas"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      <div
        className="mx-auto flex min-h-0 w-full max-w-5xl flex-1 items-center justify-center gap-2"
        onClick={(e) => e.stopPropagation()}
      >
        {many && (
          <button
            type="button"
            onClick={() => onNavigate(-1)}
            aria-label="Ảnh trước"
            className="grid h-10 w-10 shrink-0 place-items-center rounded-full bg-canvas/10 text-canvas transition-colors hover:bg-canvas/25"
          >
            <ChevronLeft className="h-5 w-5" />
          </button>
        )}
        {many ? (
          <button
            type="button"
            onClick={() => onNavigate(1)}
            aria-label={`Xem ảnh tiếp theo: ${
              preview.photos[(preview.index + 1) % preview.photos.length].label
            }`}
            title="Bấm vào ảnh để xem ảnh tiếp theo"
            className="flex min-h-0 items-center justify-center rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
          >
            <img
              src={current.src}
              alt={`Ảnh ${current.label}`}
              className="max-h-[78vh] min-h-0 max-w-full cursor-pointer rounded-lg object-contain shadow-2xl"
            />
          </button>
        ) : (
          <img
            src={current.src}
            alt={`Ảnh ${current.label}`}
            className="max-h-[78vh] min-h-0 max-w-full rounded-lg object-contain shadow-2xl"
          />
        )}
        {many && (
          <button
            type="button"
            onClick={() => onNavigate(1)}
            aria-label="Ảnh sau"
            className="grid h-10 w-10 shrink-0 place-items-center rounded-full bg-canvas/10 text-canvas transition-colors hover:bg-canvas/25"
          >
            <ChevronRight className="h-5 w-5" />
          </button>
        )}
      </div>

      {many && (
        <div
          className="mx-auto mt-3 flex w-full max-w-5xl flex-wrap items-center justify-center gap-2"
          onClick={(e) => e.stopPropagation()}
        >
          {preview.photos.map((p, i) => (
            <button
              key={`${p.label}-${i}`}
              type="button"
              onClick={() => onNavigate(i - preview.index)}
              aria-label={`Xem ảnh ${p.label}`}
              aria-current={i === preview.index}
              className={`h-14 w-14 overflow-hidden rounded-md border-2 transition-opacity ${
                i === preview.index
                  ? 'border-accent opacity-100'
                  : 'border-transparent opacity-60 hover:opacity-100'
              }`}
            >
              <img src={p.src} alt={`Ảnh ${p.label}`} className="h-full w-full object-cover" />
            </button>
          ))}
        </div>
      )}

      <p className="mx-auto mt-2 text-center text-[11px] text-canvas/60">
        {many
          ? 'Bấm vào ảnh hoặc phím ← → để sang ảnh tiếp theo · ESC hoặc bấm nền để đóng, quay lại hộp đối chiếu'
          : 'ESC hoặc bấm nền để đóng, quay lại hộp đối chiếu'}
      </p>
    </div>
  );
};

export const AdminFaceEnrollmentPage: React.FC = () => {
  const { user } = useAuth();
  const [tab, setTab] = useState<'pending' | 'approved' | 'rejected' | 'profiles'>('pending');
  const [profiles, setProfiles] = useState<FaceIdentity[]>([]);
  const [loadingProfiles, setLoadingProfiles] = useState(false);
  const [pending, setPending] = useState<FaceEnrollmentRequest[]>([]);
  const [approved, setApproved] = useState<FaceEnrollmentRequest[]>([]);
  const [rejected, setRejected] = useState<FaceEnrollmentRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  /** Lỗi thao tác hiển thị NGAY TRONG modal — banner ở đầu trang bị overlay che khuất. */
  const [detailError, setDetailError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [detail, setDetail] = useState<FaceEnrollmentRequest | null>(null);
  const [preview, setPreview] = useState<PhotoPreview | null>(null);
  const [rejectTarget, setRejectTarget] = useState<FaceEnrollmentRequest | null>(null);
  const [rejectReason, setRejectReason] = useState('');

  const closeDetail = () => {
    setPreview(null);
    setDetail(null);
    setDetailError(null);
  };

  /** Yêu cầu do chính người đang đăng nhập gửi → backend chặn tự duyệt. */
  const isOwnRequest = (r: FaceEnrollmentRequest) =>
    !!user?.employeeCode &&
    (r.employeeCode || '').toLowerCase() === user.employeeCode.toLowerCase();

  const navigatePreview = useCallback((delta: number) => {
    setPreview((p) =>
      p && p.photos.length > 0
        ? { ...p, index: (p.index + delta + p.photos.length) % p.photos.length }
        : p
    );
  }, []);

  const showToast = (m: string) => {
    setToast(m);
    setTimeout(() => setToast(null), 2500);
  };

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [pendingRes, approvedRes, rejectedRes] = await Promise.all([
        fetch('/api/v1/admin/face-enrollments?status=PENDING', { headers: authHeaders() }),
        fetch('/api/v1/admin/face-enrollments?status=APPROVED', { headers: authHeaders() }),
        fetch('/api/v1/admin/face-enrollments?status=REJECTED', { headers: authHeaders() }),
      ]);
      const pendingJson = await pendingRes.json().catch(() => ({}));
      const approvedJson = await approvedRes.json().catch(() => ({}));
      const rejectedJson = await rejectedRes.json().catch(() => ({}));
      if (!pendingRes.ok || pendingJson.success === false) {
        throw new Error(pendingJson?.message || 'Không tải được danh sách yêu cầu chờ duyệt.');
      }
      if (!approvedRes.ok || approvedJson.success === false) {
        throw new Error(approvedJson?.message || 'Không tải được danh sách hồ sơ đã duyệt.');
      }
      if (!rejectedRes.ok || rejectedJson.success === false) {
        throw new Error(rejectedJson?.message || 'Không tải được danh sách hồ sơ bị từ chối.');
      }
      setPending(pendingJson.data || []);
      setApproved(approvedJson.data || []);
      setRejected(rejectedJson.data || []);
    } catch (err: any) {
      setError(err?.message || 'Không tải được danh sách yêu cầu đăng ký khuôn mặt.');
    } finally {
      setLoading(false);
    }
  }, []);

  const loadProfiles = useCallback(async () => {
    setLoadingProfiles(true);
    try {
      const res = await fetch('/api/v1/admin/face-enrollments/profiles', { headers: authHeaders() });
      const json = await res.json().catch(() => ({}));
      if (!res.ok || json.success === false) {
        throw new Error(json?.message || 'Không tải được danh sách hồ sơ khuôn mặt.');
      }
      setProfiles(Array.isArray(json.data) ? json.data : []);
    } catch (err: any) {
      setError(err?.message || 'Không tải được danh sách hồ sơ khuôn mặt.');
    } finally {
      setLoadingProfiles(false);
    }
  }, []);

  useEffect(() => {
    load();
    loadProfiles();
  }, [load, loadProfiles]);

  const approve = async (r: FaceEnrollmentRequest) => {
    const name = r.fullName || r.employeeCode || 'nhân viên';
    if (!window.confirm(`Duyệt khuôn mặt cho ${name}? Hồ sơ sẽ có hiệu lực chấm công ngay.`)) return;
    setBusyId(r.id);
    setDetailError(null);
    try {
      const res = await fetch(`/api/v1/admin/face-enrollments/${r.id}/approve`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders() },
        body: '{}',
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok || json.success === false) {
        throw new Error(json?.message || 'Duyệt khuôn mặt thất bại.');
      }
      closeDetail();
      setError(null);
      showToast(`Đã duyệt khuôn mặt cho ${name}`);
      window.dispatchEvent(new Event('act_face_enrollments_updated'));
      load();
      loadProfiles();
    } catch (err: any) {
      const message = err?.message || 'Duyệt khuôn mặt thất bại.';
      // Giữ modal mở nhưng hiện lỗi ngay trong modal — nếu chỉ đặt `error` ở đầu
      // trang thì overlay che mất, HR tưởng đã duyệt xong.
      setDetailError(message);
      setError(message);
    } finally {
      setBusyId(null);
    }
  };

  const submitReject = async () => {
    const r = rejectTarget;
    const reason = rejectReason.trim();
    if (!r || !reason) return;
    setBusyId(r.id);
    try {
      const res = await fetch(`/api/v1/admin/face-enrollments/${r.id}/reject`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders() },
        body: JSON.stringify({ reason }),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok || json.success === false) {
        throw new Error(json?.message || 'Từ chối yêu cầu thất bại.');
      }
      setRejectTarget(null);
      setRejectReason('');
      closeDetail();
      setError(null);
      showToast('Đã từ chối yêu cầu đăng ký khuôn mặt');
      window.dispatchEvent(new Event('act_face_enrollments_updated'));
      load();
    } catch (err: any) {
      const message = err?.message || 'Từ chối yêu cầu thất bại.';
      setDetailError(message);
      setError(message);
    } finally {
      setBusyId(null);
    }
  };

  const resetProfile = async (p: FaceIdentity) => {
    const name = p.fullName || p.employeeCode;
    if (!window.confirm(
      `Xoá hồ sơ khuôn mặt của ${name}? Mẫu đã nạp sẽ mất hiệu lực chấm công ngay; nhân viên phải đăng ký lại và chờ duyệt.`
    )) return;
    setBusyId(`profile:${p.employeeCode}`);
    try {
      const res = await fetch(
        `/api/v1/admin/face-enrollments/profiles/${encodeURIComponent(p.employeeCode)}`,
        { method: 'DELETE', headers: authHeaders() }
      );
      const json = await res.json().catch(() => ({}));
      if (!res.ok || json.success === false) {
        throw new Error(json?.message || 'Xoá hồ sơ khuôn mặt thất bại.');
      }
      setError(null);
      showToast(`Đã xoá hồ sơ khuôn mặt của ${name}`);
      window.dispatchEvent(new Event('act_face_enrollments_updated'));
      loadProfiles();
      load();
    } catch (err: any) {
      setError(err?.message || 'Xoá hồ sơ khuôn mặt thất bại.');
    } finally {
      setBusyId(null);
    }
  };

  const visible = useMemo(() => {
    const list = tab === 'pending' ? pending : tab === 'approved' ? approved : rejected;
    const q = norm(query.trim());
    if (!q) return list;
    return list.filter((r) =>
      [r.fullName, r.employeeCode, r.email, r.teamName, r.departmentName, r.reviewerName]
        .some((v) => norm(v).includes(q))
    );
  }, [tab, pending, approved, rejected, query]);

  const visibleProfiles = useMemo(() => {
    const q = norm(query.trim());
    if (!q) return profiles;
    return profiles.filter((p) =>
      [p.fullName, p.employeeCode, p.department].some((v) => norm(v).includes(q))
    );
  }, [profiles, query]);

  const emptyText = (fallback: string) =>
    query.trim() ? 'Không tìm thấy yêu cầu khớp từ khóa.' : fallback;

  /** Ảnh chụp thực có của hồ sơ đang xem chi tiết — dùng cho cả lưới nhỏ và trình xem phóng to. */
  const detailPhotos: PhotoSource[] = detail
    ? (
        [
          detail.frontalPhoto ? { src: detail.frontalPhoto, label: 'Chính diện' } : null,
          detail.leftPhoto ? { src: detail.leftPhoto, label: 'Góc trái' } : null,
          detail.rightPhoto ? { src: detail.rightPhoto, label: 'Góc phải' } : null,
        ] as (PhotoSource | null)[]
      ).filter((p): p is PhotoSource => !!p)
    : [];

  const renderCard = (r: FaceEnrollmentRequest) => {
    const name = r.fullName || r.employeeCode || 'Nhân viên';
    const isPending = r.status === 'PENDING';
    const isApproved = r.status === 'APPROVED';
    return (
      <section
        key={r.id}
        className={`flex flex-wrap items-start gap-3 rounded-xl border px-3.5 py-3 ${
          isPending ? 'border-status-warn-line bg-status-warn-soft/30' : 'border-line bg-surface'
        }`}
      >
        <div
          className="grid shrink-0 place-items-center rounded-full border border-accent-line bg-accent-soft font-display text-[11px] font-extrabold text-accent-dark"
          style={{ width: 34, height: 34 }}
          aria-hidden
        >
          {initials(name)}
        </div>

        <div className="min-w-0 flex-1 basis-[calc(100%-46px)] space-y-1 sm:basis-auto">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="text-[13.5px] font-bold tracking-[-0.01em] text-ink">{name}</span>
            {r.employeeCode && (
              <span className="font-mono text-[10.5px] font-semibold text-ink-muted">{r.employeeCode}</span>
            )}
            {r.teamName && <Badge variant="gray">{r.teamName}</Badge>}
            {isPending ? (
              <Badge variant="warn">chờ duyệt</Badge>
            ) : isApproved ? (
              <Badge variant="ok">đã duyệt</Badge>
            ) : (
              <Badge variant="danger">bị từ chối</Badge>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-[11.5px] text-ink-secondary">
            {r.departmentName && <span>{r.departmentName}</span>}
            <span className="inline-flex items-center gap-1 text-ink-muted">
              <Clock className="h-3 w-3" />
              gửi lúc {fmtDateTime(r.submittedAt)}
            </span>
          </div>
          {isPending ? (
            <div className="text-[11px] text-ink-secondary">
              Ảnh chụp chỉ dùng để đối chiếu nhân viên — hồ sơ chưa có hiệu lực chấm công.
            </div>
          ) : (
            <div className="text-[11px] text-ink-muted">
              {isApproved ? 'Duyệt' : 'Từ chối'} bởi {r.reviewerName || '—'} lúc {fmtDateTime(r.reviewedAt)}
              {!isApproved && r.rejectReason ? ` · Lý do: ${r.rejectReason}` : ''} · ảnh đã xoá sau khi xử lý.
            </div>
          )}
        </div>

        <div className="flex w-full shrink-0 flex-wrap items-center justify-end gap-1.5 sm:w-auto">
          {isPending && (
            <>
              <button
                type="button"
                onClick={() => {
                  setDetailError(null);
                  setDetail(r);
                }}
                className={`${actionBtn} border border-line bg-surface text-ink-secondary hover:border-line-hover`}
              >
                <ImageIcon className="h-3 w-3" />
                Xem ảnh
              </button>
              <button
                type="button"
                disabled={busyId === r.id || isOwnRequest(r)}
                title={isOwnRequest(r) ? 'Cần HR/Admin khác duyệt yêu cầu của chính bạn' : undefined}
                onClick={() => approve(r)}
                className={`${actionBtn} bg-accent text-on-accent hover:bg-accent-hover`}
              >
                <CheckCircle2 className="h-3 w-3" />
                Duyệt
              </button>
              <button
                type="button"
                disabled={busyId === r.id}
                onClick={() => {
                  setDetailError(null);
                  setRejectTarget(r);
                  setRejectReason('');
                }}
                className={`${actionBtn} border border-status-danger-line bg-surface text-status-danger hover:bg-status-danger-soft`}
              >
                <X className="h-3 w-3" />
                Từ chối
              </button>
            </>
          )}
          {!isPending && (
            <button
              type="button"
              onClick={() => {
                setDetailError(null);
                setDetail(r);
              }}
              className={`${actionBtn} border border-line bg-surface text-ink-secondary hover:border-line-hover`}
            >
              Chi tiết
            </button>
          )}
        </div>
      </section>
    );
  };

  const renderProfileCard = (p: FaceIdentity) => {
    const name = p.fullName || p.employeeCode;
    const initial = initials(name);
    const isBusy = busyId === `profile:${p.employeeCode}`;
    return (
      <section
        key={p.employeeCode}
        className="rounded-xl border border-line bg-surface px-4 py-3.5 shadow-[var(--shadow-xs)]"
      >
        <div className="flex flex-wrap items-start gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-accent-soft font-display text-xs font-extrabold text-accent-dark">
            {initial}
          </div>
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="text-[13px] font-extrabold text-ink">{name}</span>
              <span className="rounded bg-surface-secondary px-1.5 py-0.5 font-mono text-[10px] font-bold text-ink-secondary">
                {p.employeeCode}
              </span>
              <Badge variant="ok">vector active</Badge>
              {isBusy && <Badge variant="warn">đang xoá…</Badge>}
            </div>
            <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-[11.5px] text-ink-secondary">
              {p.department && <span>{p.department}</span>}
              <span className="inline-flex items-center gap-1">
                <Clock className="h-3 w-3" />
                Nạp lúc {fmtDateTime(p.enrolledAt)}
              </span>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              disabled={isBusy}
              onClick={() => resetProfile(p)}
              className={`${actionBtn} border border-status-danger-line bg-surface text-status-danger hover:bg-status-danger-soft`}
            >
              <X className="h-3 w-3" />
              Xoá hồ sơ
            </button>
          </div>
        </div>
      </section>
    );
  };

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
            Duyệt khuôn mặt chấm công
          </h1>
          <Badge variant="accent">S27b</Badge>
        </div>
        <p className="mt-1 text-xs text-ink-muted">
          Đối chiếu ảnh với nhân viên trước khi duyệt — khuôn mặt chưa duyệt không dùng được để chấm công.
        </p>
      </div>

      {error && (
        <div className="rounded-xl border border-status-danger-line bg-status-danger-soft p-3 text-sm text-status-danger">
          {error}
        </div>
      )}

      <div className="relative">
        <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-ink-muted" />
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Tìm theo tên, mã nhân viên, email, nhóm…"
          aria-label="Tìm yêu cầu đăng ký khuôn mặt"
          className="w-full rounded-lg border border-line bg-surface py-2 pl-8 pr-2.5 text-xs text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none"
        />
      </div>

      {/* Bìa tóm tắt */}
      <div className="overflow-hidden rounded-[16px] border border-line bg-ink px-5 py-4 text-canvas">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <div className="text-[10.5px] font-extrabold uppercase tracking-[0.08em] text-canvas/60">
              Hồ sơ sinh trắc học
            </div>
            <div className="mt-1 font-display text-lg font-extrabold">Duyệt trước khi cho phép chấm công</div>
            <p className="mt-1 max-w-xl text-xs leading-relaxed text-canvas/75">
              Yêu cầu đăng ký chỉ lưu vector tạm, chưa kích hoạt. HR duyệt thì mới ghi vào hồ sơ
              face_profiles; từ chối sẽ xoá ảnh và trả lý do cho nhân viên.
            </p>
          </div>
          <dl className="flex flex-wrap gap-x-6 gap-y-2">
            <div>
              <dd className="font-display text-2xl font-extrabold tabular-nums">{pending.length}</dd>
              <dt className="text-[11px] text-canvas/60">chờ duyệt</dt>
            </div>
            <div>
              <dd className="font-display text-2xl font-extrabold tabular-nums">{approved.length}</dd>
              <dt className="text-[11px] text-canvas/60">đã duyệt</dt>
            </div>
            <div>
              <dd className="font-display text-2xl font-extrabold tabular-nums">{rejected.length}</dd>
              <dt className="text-[11px] text-canvas/60">bị từ chối</dt>
            </div>
          </dl>
        </div>
      </div>

      {/* Tab chờ duyệt / đã duyệt */}
      <div className="flex gap-1 overflow-x-auto border-b border-line text-[11.5px] font-semibold">
        {(
          [
            { id: 'pending', label: `Chờ duyệt (${pending.length})`, icon: ScanFace },
            { id: 'approved', label: `Đã duyệt (${approved.length})`, icon: CheckCircle2 },
            { id: 'rejected', label: `Bị từ chối (${rejected.length})`, icon: X },
            { id: 'profiles', label: `Hồ sơ đã nạp (${profiles.length})`, icon: Users },
          ] as const
        ).map((t) => (
          <button
            key={t.id}
            type="button"
            onClick={() => setTab(t.id)}
            className={`flex shrink-0 items-center gap-1.5 border-b-2 px-3 py-2.5 transition-colors ${
              tab === t.id
                ? 'border-accent font-bold text-accent'
                : 'border-transparent text-ink-muted hover:text-ink'
            }`}
          >
            <t.icon className="h-4 w-4" />
            <span>{t.label}</span>
          </button>
        ))}
      </div>

      <Panel
        title={
          tab === 'pending'
            ? 'Yêu cầu chờ duyệt'
            : tab === 'approved'
              ? 'Hồ sơ khuôn mặt đã duyệt'
              : tab === 'profiles'
                ? 'Hồ sơ khuôn mặt đang có hiệu lực'
                : 'Yêu cầu bị từ chối'
        }
        subtitle={
          tab === 'pending'
            ? 'Đối chiếu ảnh chụp với hồ sơ nhân viên — duyệt/từ chối kèm lý do'
            : tab === 'approved'
              ? 'Hồ sơ đã có hiệu lực chấm công — ảnh thô đã xoá, chỉ giữ vector'
              : tab === 'profiles'
                ? 'Danh sách đọc từ AI Face Service. Chỉ HR/ADMIN thấy; xoá hồ sơ sẽ chặn chấm công ngay.'
                : 'Lý do từ chối được trả về cho nhân viên để chụp lại và gửi yêu cầu mới'
        }
        action={
          <Badge
            variant={
              tab === 'pending' ? 'warn' : tab === 'approved' ? 'ok' : tab === 'profiles' ? 'accent' : 'danger'
            }
          >
            {tab === 'profiles' ? visibleProfiles.length : visible.length}{' '}
            {tab === 'pending' ? 'yêu cầu' : 'hồ sơ'}
          </Badge>
        }
        bodyClassName="space-y-2.5"
      >
        {(tab === 'profiles' ? loadingProfiles : loading) && (
          <div className="py-2 text-xs text-ink-muted">Đang tải danh sách…</div>
        )}
        {tab === 'profiles' && !loadingProfiles && visibleProfiles.length === 0 && (
          <div className="py-2 text-xs text-ink-muted">
            {query.trim() ? 'Không tìm thấy hồ sơ khớp từ khóa.' : 'Chưa có hồ sơ khuôn mặt nào đang active.'}
          </div>
        )}
        {tab === 'profiles' && !loadingProfiles && visibleProfiles.map(renderProfileCard)}
        {tab !== 'profiles' && !loading && visible.length === 0 && (
          <div className="py-2 text-xs text-ink-muted">
            {emptyText(
              tab === 'pending'
                ? 'Không có yêu cầu chờ duyệt.'
                : tab === 'approved'
                  ? 'Chưa có hồ sơ khuôn mặt nào được duyệt.'
                  : 'Chưa có yêu cầu nào bị từ chối.'
            )}
          </div>
        )}
        {tab !== 'profiles' && !loading && visible.map(renderCard)}
      </Panel>

      <p className="text-[11px] text-ink-muted">
        Không thể tự duyệt hồ sơ của chính mình — cần HR/ADMIN khác duyệt để tránh tự kích hoạt khuôn mặt.
      </p>

      {/* Chi tiết — xem ảnh chụp lúc đăng ký */}
      <Modal
        isOpen={!!detail}
        onClose={() => (preview ? setPreview(null) : closeDetail())}
        closeOnEscape={!preview}
        title={
          detail?.status === 'PENDING'
            ? 'Đối chiếu ảnh đăng ký khuôn mặt'
            : detail?.status === 'APPROVED'
              ? 'Hồ sơ khuôn mặt đã duyệt'
              : 'Yêu cầu đăng ký khuôn mặt bị từ chối'
        }
        maxWidth="2xl"
      >
        {detail && (
          <div className="space-y-3.5">
            <div className="rounded-lg border border-line bg-canvas px-3 py-2.5 text-xs text-ink-secondary">
              <div className="font-semibold text-ink">
                {detail.fullName || '—'}
                {detail.employeeCode ? ` · ${detail.employeeCode}` : ''}
              </div>
              <div className="mt-0.5 text-[11px] text-ink-muted">
                {[detail.departmentName, detail.teamName, detail.email].filter(Boolean).join(' · ') || '—'}
              </div>
              <div className="mt-0.5 text-[11px] text-ink-muted">
                {detail.status === 'PENDING'
                  ? `Gửi lúc ${fmtDateTime(detail.submittedAt)}`
                  : `${detail.status === 'APPROVED' ? 'Duyệt' : 'Từ chối'} bởi ${
                      detail.reviewerName || '—'
                    } lúc ${fmtDateTime(detail.reviewedAt)}`}
              </div>
            </div>

            {detail.status === 'PENDING' ? (
              <>
                <div className="flex flex-wrap gap-3">
                  {[
                    { src: detail.frontalPhoto, label: 'Chính diện' },
                    { src: detail.leftPhoto, label: 'Góc trái' },
                    { src: detail.rightPhoto, label: 'Góc phải' },
                  ].map((p) => {
                    const idx = detailPhotos.findIndex((x) => x.label === p.label);
                    return (
                      <PhotoThumb
                        key={p.label}
                        src={p.src}
                        label={p.label}
                        size={132}
                        onOpen={
                          p.src && idx >= 0
                            ? () => setPreview({ photos: detailPhotos, index: idx })
                            : undefined
                        }
                      />
                    );
                  })}
                </div>
                <p className="text-[11px] leading-relaxed text-ink-muted">
                  Bấm vào ảnh để xem phóng to, đối chiếu rõ hơn. Ảnh chỉ được giữ đến khi có quyết
                  định và bị xoá ngay sau đó.
                </p>
                {isOwnRequest(detail) && (
                  <div className="rounded-lg border border-status-warn-line bg-status-warn-soft px-3 py-2 text-[11px] leading-relaxed text-status-warn">
                    Đây là yêu cầu của chính bạn — cần HR/Admin <b>khác</b> duyệt. Hệ thống không cho
                    tự duyệt hồ sơ khuôn mặt của mình.
                  </div>
                )}
                {detailError && (
                  <div className="rounded-lg border border-status-danger-line bg-status-danger-soft px-3 py-2 text-[11px] leading-relaxed text-status-danger">
                    {detailError}
                  </div>
                )}
                <div className="flex flex-wrap justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      setRejectTarget(detail);
                      closeDetail();
                      setRejectReason('');
                    }}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-status-danger-line px-3 py-1.5 text-xs font-semibold text-status-danger hover:bg-status-danger-soft"
                  >
                    <X className="h-3.5 w-3.5" />
                    Từ chối
                  </button>
                  <button
                    type="button"
                    disabled={busyId === detail.id || isOwnRequest(detail)}
                    onClick={() => approve(detail)}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-accent px-3 py-1.5 text-xs font-semibold text-on-accent hover:bg-accent-hover disabled:opacity-50"
                  >
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    Duyệt khuôn mặt
                  </button>
                </div>
              </>
            ) : detail.status === 'APPROVED' ? (
              <div className="rounded-lg border border-line bg-surface px-3 py-3 text-xs text-ink-secondary">
                Ảnh chụp đã bị xoá sau khi duyệt — chỉ vector khuôn mặt được lưu để chấm công.
              </div>
            ) : (
              <div className="space-y-1.5 rounded-lg border border-status-danger-line bg-status-danger-soft px-3 py-3 text-xs text-status-danger">
                <div className="font-semibold">Lý do từ chối</div>
                <div className="leading-relaxed">{detail.rejectReason || 'HR không nêu lý do cụ thể.'}</div>
                <div className="text-[11px] text-ink-muted">
                  Ảnh chụp đã bị xoá. Nhân viên có thể chụp lại và gửi yêu cầu mới.
                </div>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Ảnh phóng to — mở khi bấm vào ảnh chụp ở bước đối chiếu */}
      <PhotoLightbox
        preview={preview}
        onClose={() => setPreview(null)}
        onNavigate={navigatePreview}
      />

      {/* Hộp thoại từ chối — lý do bắt buộc để nhân viên biết cách sửa */}
      <Modal
        isOpen={!!rejectTarget}
        onClose={() => {
          setRejectTarget(null);
          setRejectReason('');
        }}
        title="Từ chối yêu cầu đăng ký khuôn mặt"
        maxWidth="lg"
      >
        <div className="space-y-3">
          <div className="rounded-lg border border-line bg-canvas px-3 py-2.5 text-xs text-ink-secondary">
            <div className="font-semibold text-ink">
              {rejectTarget?.fullName || '—'}
              {rejectTarget?.employeeCode ? ` · ${rejectTarget.employeeCode}` : ''}
            </div>
            <div className="mt-0.5 text-[11px] text-ink-muted">
              Lý do sẽ hiển thị cho nhân viên để họ chụp lại ảnh đạt yêu cầu.
            </div>
          </div>
          <div>
            <div className="mb-1.5 text-[11px] font-semibold text-ink">Lý do *</div>
            <div className="mb-2 flex flex-wrap gap-1.5">
              {[
                'Ảnh mờ / không rõ mặt',
                'Ảnh có khẩu trang hoặc che mặt',
                'Không đúng người trong hồ sơ',
                'Ảnh không phải chụp trực tiếp',
              ].map((r) => (
                <button
                  key={r}
                  type="button"
                  onClick={() => setRejectReason(r)}
                  className={`rounded-full border px-2.5 py-1 text-[11px] font-semibold transition-colors ${
                    rejectReason === r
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
              placeholder="Ghi rõ lý do để nhân viên biết cách chụp lại"
              value={rejectReason}
              onChange={(e) => setRejectReason(e.target.value)}
            />
          </div>
          {detailError && (
            <div className="rounded-lg border border-status-danger-line bg-status-danger-soft px-3 py-2 text-[11px] leading-relaxed text-status-danger">
              {detailError}
            </div>
          )}
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => {
                setRejectTarget(null);
                setRejectReason('');
                setDetailError(null);
              }}
              className="rounded-lg border border-line px-3 py-1.5 text-xs font-semibold text-ink-secondary"
            >
              Huỷ
            </button>
            <button
              type="button"
              disabled={!rejectReason.trim() || busyId === rejectTarget?.id}
              onClick={submitReject}
              className="inline-flex items-center gap-1.5 rounded-lg bg-status-danger px-3 py-1.5 text-xs font-semibold text-on-danger disabled:opacity-50"
            >
              <X className="h-3.5 w-3.5" />
              Từ chối yêu cầu
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
