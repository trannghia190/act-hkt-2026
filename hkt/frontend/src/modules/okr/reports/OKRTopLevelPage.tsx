import React, { useCallback, useEffect, useState } from 'react';
import { Panel } from '../../../components/common/Panel';
import { Badge } from '../../../components/common/Badge';
import { Button } from '../../../components/common/Button';
import { Award, Download, Eye, UserX } from 'lucide-react';
import { OkrAssessmentDetailModal } from './OkrAssessmentDetailModal';

interface TopLevelRecord {
  reviewId: string;
  employeeCode: string;
  fullName: string;
  jobTitle?: string | null;
  department?: string | null;
  managerName?: string | null;
  status: string;
  submittedAt?: string | null;
  selfBusinessScore?: number | null;
  selfPeopleScore?: number | null;
  selfAverageScore?: number | null;
}

interface UnassignedEmployee {
  employeeCode: string;
  fullName: string;
  jobTitle?: string | null;
  department?: string | null;
  role?: string | null;
}

interface TopLevelData {
  year: number;
  cycleId?: string | null;
  records: TopLevelRecord[];
  unassigned: UnassignedEmployee[];
}

const statusMeta = (status: string) => {
  if (status === 'CHO_TRINH_CAP_CAO') return { label: 'Chờ trình cấp cao', variant: 'warn' as const };
  if (status === 'DA_HOAN_TAT') return { label: 'Đã chấm xong', variant: 'ok' as const };
  if (status === 'CHO_QL_CHAM') return { label: 'Chờ QL chấm', variant: 'info' as const };
  return { label: 'Chưa tự đánh giá', variant: 'gray' as const };
};

const roleLabel = (role?: string | null) =>
  role === 'EMPLOYEE' ? 'Nhân viên' : role === 'EXECUTIVE' ? 'Ban lãnh đạo' : (role || '—');

export const OKRTopLevelPage: React.FC = () => {
  const [data, setData] = useState<TopLevelData | null>(null);
  const [loading, setLoading] = useState(true);
  const [toast, setToast] = useState('');
  const [view, setView] = useState<TopLevelRecord | null>(null);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(''), 3200);
  };

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await fetch('/api/v1/okr/admin/top-level');
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || 'Không tải được danh sách OKR cấp cao');
      setData(json.data);
    } catch (err: any) {
      showToast(err.message || 'Không tải được danh sách OKR cấp cao');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const exportExcel = async () => {
    try {
      const res = await fetch('/api/v1/okr/admin/top-level/export');
      if (!res.ok) throw new Error('Không xuất được file Excel');
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `OKR_Cap_Cao_${data?.year ?? ''}.xlsx`;
      a.click();
      URL.revokeObjectURL(url);
      showToast('Đã xuất file Excel OKR cấp cao');
    } catch (err: any) {
      showToast(err.message || 'Không xuất được file Excel');
    }
  };

  const records = data?.records || [];
  const unassigned = data?.unassigned || [];

  return (
    <div className="space-y-5 pb-12">
      {toast && (
        <div className="fixed top-16 right-6 z-[100] bg-ink text-canvas px-4 py-2.5 rounded-lg text-xs font-semibold shadow-lg">
          {toast}
        </div>
      )}

      <div className="flex flex-col gap-3 lg:flex-row lg:items-end lg:justify-between">
        <div className="min-w-0">
          <div className="inline-flex items-center gap-1.5 text-[10.5px] font-extrabold uppercase tracking-[0.08em] text-accent-dark">
            <Award className="h-3.5 w-3.5" />
            OKR cấp cao
          </div>
          <h1 className="mt-1.5 font-display text-xl font-extrabold tracking-tight text-ink sm:text-[23px]">
            OKR quản lý cấp cao — trình cấp trên
          </h1>
          <p className="mt-1 text-xs text-ink-muted">
            Các hồ sơ này không duyệt/chấm trong hệ thống. HR theo dõi, xem phiếu và xuất Excel trình cấp trên.
          </p>
        </div>
        <Button size="md" variant="outline" onClick={exportExcel}>
          <Download className="h-3.5 w-3.5" /> Xuất Excel trình cấp trên
        </Button>
      </div>

      <div className="grid grid-cols-2 gap-2.5 lg:grid-cols-4">
        <div className="rounded-[13px] border border-line bg-surface p-3.5 shadow-2xs">
          <div className="text-[10px] font-extrabold uppercase tracking-[0.06em] text-ink-muted">Hồ sơ cấp cao</div>
          <div className="mt-2 font-display text-[24px] font-extrabold leading-none tracking-[-0.035em] text-accent">
            {records.length}
          </div>
        </div>
        <div className="rounded-[13px] border border-line bg-surface p-3.5 shadow-2xs">
          <div className="text-[10px] font-extrabold uppercase tracking-[0.06em] text-ink-muted">Nhân sự chưa gán quản lý</div>
          <div className="mt-2 font-display text-[24px] font-extrabold leading-none tracking-[-0.035em] text-status-warn">
            {unassigned.length}
          </div>
        </div>
      </div>

      {loading ? (
        <Panel hideHeader bodyClassName="p-8">
          <div className="text-center text-xs text-ink-muted">Đang tải danh sách OKR cấp cao...</div>
        </Panel>
      ) : (
        <>
          {unassigned.length > 0 && (
            <div className="rounded-xl border border-status-warn/40 bg-status-warn-soft/40 p-3.5">
              <div className="flex items-start gap-2">
                <UserX className="mt-0.5 h-4 w-4 shrink-0 text-status-warn" />
                <div className="min-w-0">
                  <div className="text-xs font-bold text-ink">Nhân sự active chưa được gán quản lý trực tiếp</div>
                  <p className="mt-0.5 text-[11px] text-ink-muted">
                    Vào Cây quản lý hoặc Quản lý nhân viên để gán quản lý trực tiếp — nếu không, hồ sơ sẽ bị chặn khi gửi OKR.
                  </p>
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {unassigned.map((u) => (
                      <span
                        key={u.employeeCode}
                        className="rounded-md border border-line bg-surface px-2 py-1 text-[11px] text-ink-secondary"
                        title={`${u.jobTitle || ''} · ${u.department || ''} · ${roleLabel(u.role)}`}
                      >
                        {u.fullName} ({u.employeeCode})
                      </span>
                    ))}
                  </div>
                </div>
              </div>
            </div>
          )}

          <Panel title="Danh sách hồ sơ cấp cao" hideHeader={false}>
            {records.length === 0 ? (
              <div className="p-8 text-center text-xs text-ink-muted">
                Chưa có quản lý cấp cao nào gửi OKR trong năm {data?.year ?? ''}.
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full border-collapse text-left text-xs whitespace-nowrap">
                  <thead>
                    <tr className="border-b border-line bg-canvas">
                      <th className="px-3 py-3">STT</th>
                      <th className="px-3 py-3">Họ và tên</th>
                      <th className="px-3 py-3">Mã NV</th>
                      <th className="px-3 py-3">Vị trí</th>
                      <th className="px-3 py-3">Phòng ban</th>
                      <th className="px-3 py-3">Trạng thái</th>
                      <th className="px-3 py-3 text-right">Tự chấm B/P</th>
                      <th className="px-3 py-3 text-right">TB tự chấm</th>
                      <th className="px-3 py-3">Ngày gửi</th>
                      <th className="px-3 py-3 text-right">Thao tác</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-line">
                    {records.map((r, idx) => {
                      const meta = statusMeta(r.status);
                      return (
                        <tr key={r.reviewId} className="hover:bg-canvas/60">
                          <td className="px-3 py-2.5 font-mono text-[10.5px] text-ink-muted">{idx + 1}</td>
                          <td className="px-3 py-2.5 font-semibold text-ink">{r.fullName}</td>
                          <td className="px-3 py-2.5 font-mono text-[10.5px] text-ink-muted">{r.employeeCode}</td>
                          <td className="px-3 py-2.5 text-ink-secondary">{r.jobTitle || '—'}</td>
                          <td className="px-3 py-2.5 text-ink-secondary">{r.department || '—'}</td>
                          <td className="px-3 py-2.5">
                            <Badge variant={meta.variant}>{meta.label}</Badge>
                          </td>
                          <td className="px-3 py-2.5 text-right font-mono text-[10.5px]">
                            {r.selfBusinessScore ?? '—'}/{r.selfPeopleScore ?? '—'}
                          </td>
                          <td className="px-3 py-2.5 text-right font-mono font-semibold text-ink">
                            {r.selfAverageScore ?? '—'}
                          </td>
                          <td className="px-3 py-2.5 text-ink-muted">
                            {r.submittedAt ? new Date(r.submittedAt).toLocaleDateString('vi-VN') : '—'}
                          </td>
                          <td className="px-3 py-2.5 text-right">
                            <Button size="sm" variant="ghost" onClick={() => setView(r)}>
                              <Eye className="h-3.5 w-3.5" /> Xem phiếu
                            </Button>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </Panel>
        </>
      )}

      <OkrAssessmentDetailModal
        employeeCode={view?.employeeCode ?? null}
        employeeName={view?.fullName}
        onClose={() => setView(null)}
        onToast={showToast}
      />
    </div>
  );
};

export default OKRTopLevelPage;
