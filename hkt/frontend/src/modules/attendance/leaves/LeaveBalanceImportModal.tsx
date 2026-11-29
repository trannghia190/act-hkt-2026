import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AlertTriangle, CheckCircle2, Download, FileSpreadsheet, UploadCloud } from 'lucide-react';
import { Modal } from '../../../components/common/Modal';

/**
 * Nhập CSV số dư phép cho nhiều nhân viên.
 * Luồng 2 bước: tải file → xem trước (server so số hiện tại với file) → áp dụng.
 * Việc đọc/kiểm tra CSV nằm ở backend để bảng và sổ phép dùng chung một nguồn.
 */

interface RowResult {
  rowNumber: number;
  employeeCode: string;
  fullName: string;
  teamName?: string | null;
  currentUsed: number;
  currentCarried: number;
  currentRemaining: number;
  targetUsed: number;
  targetCarried: number;
  targetRemaining: number;
  targetAnnualRemaining: number;
  /** Ngày số dư có hiệu lực (ISO); trống trong file = ngày nhập. */
  cutoffDate?: string | null;
  nameMatches: boolean;
  warnings: string[];
}

interface RowError {
  rowNumber: number;
  employeeCode?: string;
  fullName?: string;
  message: string;
}

interface ImportResult {
  totalRows: number;
  successCount: number;
  errorCount: number;
  applied: boolean;
  rows: RowResult[];
  errors: RowError[];
}

interface Props {
  isOpen: boolean;
  onClose: () => void;
  /** Gọi khi áp dụng xong và không còn dòng lỗi: trang cha đóng modal, toast + tải lại bảng. */
  onImported: (message: string) => void;
  /** Gọi ngay sau khi ghi để tải lại bảng, dùng khi còn dòng lỗi nên phải giữ modal mở. */
  onRefresh?: () => void;
}

const authHeaders = (): Record<string, string> => {
  try {
    const user = JSON.parse(localStorage.getItem('pulse_auth_user') || '{}');
    return user?.accessToken ? { Authorization: `Bearer ${user.accessToken}` } : {};
  } catch {
    return {};
  }
};

const num = (v: number) => (Number.isInteger(v) ? String(v) : v.toFixed(1));

/** '2026-03-31' → '31/03/2026'; rỗng thì hiển thị "hôm nay" như backend. */
const fmtCutoff = (iso?: string | null) => {
  if (!iso) return 'Hôm nay';
  const [y, m, d] = iso.split('-');
  return d && m && y ? `${d}/${m}/${y}` : iso;
};

export const LeaveBalanceImportModal: React.FC<Props> = ({ isOpen, onClose, onImported, onRefresh }) => {
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState<ImportResult | null>(null);
  const [loading, setLoading] = useState(false);
  const [applying, setApplying] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [downloading, setDownloading] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!isOpen) {
      setFile(null);
      setPreview(null);
      setError(null);
      setLoading(false);
      setApplying(false);
      if (inputRef.current) inputRef.current.value = '';
    }
  }, [isOpen]);

  const downloadTemplate = async () => {
    setDownloading(true);
    setError(null);
    try {
      const res = await fetch('/api/v1/leaves/import-template', { headers: authHeaders() });
      if (!res.ok) throw new Error('Không tải được file mẫu');
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'Pulse_Mau_Nhap_So_Du_Phep.csv';
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Không tải được file mẫu');
    } finally {
      setDownloading(false);
    }
  };

  const upload = useCallback(async (apply: boolean) => {
    if (!file) {
      setError('Vui lòng chọn file CSV');
      return;
    }
    if (apply) setApplying(true); else setLoading(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('file', file);
      const res = await fetch(`/api/v1/leaves/import-balances?apply=${apply}`, {
        method: 'POST',
        headers: authHeaders(),
        body: form,
      });
      const json = await res.json().catch(() => null);
      if (!res.ok || !json?.success) {
        throw new Error(json?.message || 'Không đọc được file CSV');
      }
      const result = json.data as ImportResult;
      if (apply) {
        // Đã ghi vào DB → tải lại bảng ngay. Nếu còn dòng lỗi thì GIỮ modal mở để HR thấy
        // đích danh dòng nào chưa nhập kèm lý do, thay vì đóng đi kèm một câu tóm tắt.
        onRefresh?.();
        setPreview(result);
        if (result.errorCount === 0) {
          onImported(`Đã nhập số dư phép cho ${result.successCount} nhân viên`);
        }
      } else {
        setPreview(result);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Có lỗi khi xử lý file');
    } finally {
      setLoading(false);
      setApplying(false);
    }
  }, [file, onImported, onRefresh]);

  return (
    <Modal isOpen={isOpen} onClose={onClose} title="Nhập CSV số dư phép" maxWidth="4xl">
      <div className="space-y-4">
        <div className="rounded-lg border border-line bg-canvas px-3.5 py-3 text-[11.5px] leading-relaxed text-ink-secondary">
          File gồm 5 cột: <b>Mã NV</b>, <b>Tên NV</b>, <b>Phép còn lại có thể sử dụng</b>,
          <b> Phép tồn năm cũ</b> (ghi <b>số tồn còn lại</b> đã trừ các đơn đã nghỉ, không phải số
          được cấp đầu năm), <b>Phép đã sử dụng đăng ký nghỉ năm nay</b>. Cột thứ 6
          <b> Ngày chốt số dư</b> là tùy chọn (định dạng <b>dd/mm/yyyy</b>): số dư trong file tính
          đến hết ngày đó, để trống thì coi như chốt đến hôm nay — nên điền đúng ngày lấy số nếu
          file được xuất từ trước.
          File mẫu đã có sẵn <b>mã và tên của tất cả nhân viên</b> — HR chỉ cần điền tham số cho
          người cần nhập, dòng nào để trống số liệu sẽ được <b>bỏ qua</b> khi nhập.
          Số trong file là <b>giá trị tuyệt đối</b> và sẽ <b>ghi đè</b> số dư hiện tại; các đơn nghỉ
          phát sinh sau ngày chốt vẫn được trừ tiếp và cuối năm tự kết chuyển sang năm sau.
          Phép tồn năm cũ vẫn chịu quy định bảo lưu hiện hành (giới hạn/hết hạn theo ngày),
          file nào vượt quy định sẽ được cảnh báo ở bước xem trước.
          <button
            type="button"
            onClick={downloadTemplate}
            disabled={downloading}
            className="ml-1 inline-flex items-center gap-1 font-semibold text-accent-dark underline-offset-2 hover:underline disabled:opacity-60"
          >
            <Download className="h-3 w-3" />
            {downloading ? 'Đang tải…' : 'Tải file mẫu'}
          </button>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-line bg-surface px-3 py-1.5 text-xs font-semibold text-ink-secondary hover:border-line-hover">
            <FileSpreadsheet className="h-3.5 w-3.5" />
            {file ? file.name : 'Chọn file CSV'}
            <input
              ref={inputRef}
              type="file"
              accept=".csv,text/csv"
              className="hidden"
              onChange={(e) => {
                setFile(e.target.files?.[0] || null);
                setPreview(null);
                setError(null);
              }}
            />
          </label>
          <button
            type="button"
            onClick={() => upload(false)}
            disabled={!file || loading}
            className="inline-flex items-center gap-1.5 rounded-lg bg-ink px-3 py-1.5 text-xs font-semibold text-canvas disabled:opacity-50"
          >
            <UploadCloud className="h-3.5 w-3.5" />
            {loading ? 'Đang đọc…' : 'Xem trước'}
          </button>
          {preview && (
            <button
              type="button"
              onClick={() => { setPreview(null); setFile(null); if (inputRef.current) inputRef.current.value = ''; }}
              className="rounded-lg border border-line px-3 py-1.5 text-xs font-semibold text-ink-secondary"
            >
              Chọn file khác
            </button>
          )}
        </div>

        {error && (
          <div className="flex items-start gap-1.5 rounded-lg border border-status-danger/30 bg-status-danger/5 px-3 py-2 text-xs text-status-danger">
            <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
            {error}
          </div>
        )}

        {preview && (
          <div className="space-y-3">
            {preview.applied && (
              <div className="flex items-start gap-1.5 rounded-lg border border-status-warn/30 bg-status-warn/10 px-3 py-2 text-xs text-status-warn">
                <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                <span>
                  Đã ghi <b>{preview.successCount}</b> dòng vào hệ thống.
                  {preview.errorCount > 0 && (
                    <> Còn <b>{preview.errorCount}</b> dòng lỗi chưa nhập — xem chi tiết bên dưới,
                      sửa đúng các dòng đó trong file rồi nhập lại.</>
                  )}
                </span>
              </div>
            )}

            <div className="flex flex-wrap items-center gap-2 text-xs">
              <span className="inline-flex items-center gap-1 rounded-full bg-status-ok/10 px-2.5 py-1 font-semibold text-status-ok">
                <CheckCircle2 className="h-3 w-3" />
                {preview.successCount} dòng hợp lệ
              </span>
              {preview.errorCount > 0 && (
                <span className="inline-flex items-center gap-1 rounded-full bg-status-danger/10 px-2.5 py-1 font-semibold text-status-danger">
                  <AlertTriangle className="h-3 w-3" />
                  {preview.errorCount} dòng lỗi ({preview.applied ? 'chưa nhập' : 'bỏ qua'})
                </span>
              )}
              <span className="text-ink-muted">/ {preview.totalRows} dòng dữ liệu</span>
            </div>

            {preview.errors.length > 0 && (
              <div className="max-h-56 overflow-y-auto rounded-lg border border-status-danger/20">
                <table className="w-full min-w-[560px] text-[11px]">
                  <thead className="sticky top-0 bg-status-danger/10 text-[9.5px] font-extrabold uppercase tracking-[0.06em] text-status-danger">
                    <tr>
                      <th className="px-2 py-1.5 text-left w-16">Dòng #</th>
                      <th className="px-2 py-1.5 text-left w-28">Mã NV</th>
                      <th className="px-2 py-1.5 text-left">Họ tên</th>
                      <th className="px-2 py-1.5 text-left">Lý do lỗi</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-status-danger/15 bg-status-danger/5 text-status-danger">
                    {preview.errors.map((e) => (
                      <tr key={`${e.rowNumber}-${e.employeeCode}-${e.message}`}>
                        <td className="px-2 py-1.5 font-mono font-bold">#{e.rowNumber}</td>
                        <td className="px-2 py-1.5 font-mono">{e.employeeCode || '—'}</td>
                        <td className="px-2 py-1.5">{e.fullName || '—'}</td>
                        <td className="px-2 py-1.5">{e.message}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            <div className="max-h-72 overflow-auto rounded-lg border border-line">
              <table className="w-full min-w-[780px] text-[11px]">
                <thead className="sticky top-0 bg-canvas text-[9.5px] font-extrabold uppercase tracking-[0.06em] text-ink-muted">
                  <tr>
                    <th className="px-2 py-1.5 text-left">Mã / Tên</th>
                    <th className="px-2 py-1.5 text-right">Tổng còn</th>
                    <th className="px-2 py-1.5 text-right">Tồn cũ</th>
                    <th className="px-2 py-1.5 text-right">Đã dùng</th>
                    <th className="px-2 py-1.5 text-left">Chốt đến</th>
                    <th className="px-2 py-1.5 text-left">Ghi chú</th>
                  </tr>
                </thead>
                <tbody>
                  {preview.rows.map((r) => (
                    <tr key={`${r.rowNumber}-${r.employeeCode}`} className="border-t border-line/70">
                      <td className="px-2 py-1.5">
                        <span className="font-mono text-[10px] text-ink-muted">{r.employeeCode}</span>
                        <div className="font-semibold text-ink">{r.fullName}</div>
                        {r.teamName && <div className="text-[10px] text-ink-muted">{r.teamName}</div>}
                      </td>
                      <td className="px-2 py-1.5 text-right font-mono tabular-nums">
                        <span className="text-ink-muted">{num(r.currentRemaining)}</span>
                        <span className="mx-1 text-ink-muted">→</span>
                        <b className="text-ink">{num(r.targetRemaining)}</b>
                      </td>
                      <td className="px-2 py-1.5 text-right font-mono tabular-nums text-ink-secondary">
                        {num(r.targetCarried)}
                      </td>
                      <td className="px-2 py-1.5 text-right font-mono tabular-nums text-ink-secondary">
                        {num(r.targetUsed)}
                      </td>
                      <td className="px-2 py-1.5 font-mono text-[10px] tabular-nums text-ink-secondary">
                        {fmtCutoff(r.cutoffDate)}
                      </td>
                      <td className="px-2 py-1.5">
                        {r.warnings.length === 0 ? (
                          <span className="text-status-ok">Khớp</span>
                        ) : (
                          <span className="text-status-warn">{r.warnings.join('; ')}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="flex items-center justify-between gap-2">
              <span className="text-[11px] text-ink-muted">
                “Tổng còn” trong file là tổng phép năm + phép tồn còn lại.
              </span>
              {preview.applied ? (
                <button
                  type="button"
                  onClick={onClose}
                  className="rounded-lg bg-accent px-3.5 py-1.5 text-xs font-semibold text-on-accent"
                >
                  Đóng
                </button>
              ) : (
                <button
                  type="button"
                  onClick={() => upload(true)}
                  disabled={preview.successCount === 0 || applying}
                  className="rounded-lg bg-accent px-3.5 py-1.5 text-xs font-semibold text-on-accent disabled:opacity-50"
                >
                  {applying ? 'Đang ghi…' : `Áp dụng ${preview.successCount} dòng`}
                </button>
              )}
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
