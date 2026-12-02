import React, { useCallback, useEffect, useState } from 'react';
import {
  Bot,
  Save,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  CheckCircle2,
  AlertCircle,
  KeyRound,
  Wifi,
  Database,
  Clock,
  Sparkles,
} from 'lucide-react';
import { useAuth } from '../../../context/AuthContext';
import { isHrLike } from '../../../utils/roles';
import { Button } from '../../../components/common/Button';
import { Badge } from '../../../components/common/Badge';
import { Panel } from '../../../components/common/Panel';

interface LlmConfigData {
  enabled: boolean;
  configured: boolean;
  baseUrl: string;
  model: string;
  timeoutSeconds: number;
  apiKeyMasked: string;
  source?: string;
  updatedBy?: string;
  updatedAt?: string;
}

const getAuthHeaders = (): Record<string, string> => {
  try {
    const u = JSON.parse(localStorage.getItem('pulse_auth_user') || '{}');
    return u?.accessToken
      ? { Authorization: `Bearer ${u.accessToken}`, 'Content-Type': 'application/json' }
      : { 'Content-Type': 'application/json' };
  } catch {
    return { 'Content-Type': 'application/json' };
  }
};

const fmtUpdated = (iso?: string): string => {
  if (!iso) return '';
  const d = new Date(iso);
  if (isNaN(d.getTime())) return iso;
  return d.toLocaleString('vi-VN');
};

export const SystemAssistantConfigPage: React.FC = () => {
  const { user } = useAuth();
  const isHrOrAdmin = isHrLike(user?.role);

  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [testing, setTesting] = useState(false);
  const [config, setConfig] = useState<LlmConfigData | null>(null);

  // form
  const [enabled, setEnabled] = useState(true);
  const [baseUrl, setBaseUrl] = useState('');
  const [model, setModel] = useState('gpt-4o-mini');
  const [apiKey, setApiKey] = useState('');
  const [timeoutSeconds, setTimeoutSeconds] = useState('10');
  const [reason, setReason] = useState('Cập nhật cấu hình LLM cho trợ lý ảo');

  const [toast, setToast] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);
  const [testResult, setTestResult] = useState<{ ok: boolean; message: string; latencyMs?: number } | null>(null);

  const showToast = (text: string, type: 'ok' | 'err') => {
    setToast({ type, text });
    window.setTimeout(() => setToast(null), 4000);
  };

  const applyConfig = (d: LlmConfigData) => {
    setConfig(d);
    setEnabled(Boolean(d.enabled));
    setBaseUrl(d.baseUrl || '');
    setModel(d.model || '');
    setTimeoutSeconds(String(d.timeoutSeconds ?? 10));
    setApiKey('');
  };

  const fetchConfig = useCallback(async () => {
    setLoading(true);
    setTestResult(null);
    try {
      const res = await fetch('/api/v1/admin/system-config/llm', { headers: getAuthHeaders() });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.success && data.data) {
        applyConfig(data.data);
      } else {
        showToast(data.message || 'Không thể nạp cấu hình LLM', 'err');
      }
    } catch {
      showToast('Lỗi kết nối tới máy chủ khi nạp cấu hình', 'err');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (isHrOrAdmin) void fetchConfig();
  }, [isHrOrAdmin, fetchConfig]);

  const handleSave = async (e?: React.FormEvent) => {
    e?.preventDefault();
    if (!isHrOrAdmin) {
      showToast('Chỉ Admin hoặc HR mới có quyền cấu hình LLM!', 'err');
      return;
    }
    const timeoutNum = Number(timeoutSeconds);
    if (!Number.isFinite(timeoutNum) || timeoutNum < 3 || timeoutNum > 120) {
      showToast('Timeout phải trong khoảng 3–120 giây', 'err');
      return;
    }
    if (enabled && baseUrl.trim() && !/^https?:\/\//i.test(baseUrl.trim())) {
      showToast('Base URL phải bắt đầu bằng http:// hoặc https://', 'err');
      return;
    }

    setSaving(true);
    setTestResult(null);
    try {
      const body: Record<string, unknown> = {
        enabled,
        baseUrl: baseUrl.trim(),
        model: model.trim(),
        timeoutSeconds: timeoutNum,
        reason: reason.trim() || 'Cập nhật cấu hình LLM cho trợ lý ảo',
      };
      // Chỉ gửi key khi người dùng nhập mới — để trống = giữ nguyên key cũ.
      if (apiKey.trim()) body.apiKey = apiKey.trim();

      const res = await fetch('/api/v1/admin/system-config/llm', {
        method: 'PUT',
        headers: getAuthHeaders(),
        body: JSON.stringify(body),
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.success && data.data) {
        applyConfig(data.data);
        showToast('Đã lưu cấu hình LLM', 'ok');
      } else {
        showToast(data.message || 'Lỗi khi lưu cấu hình LLM', 'err');
      }
    } catch {
      showToast('Lỗi kết nối máy chủ khi lưu cấu hình', 'err');
    } finally {
      setSaving(false);
    }
  };

  const handleTest = async () => {
    if (!isHrOrAdmin) return;
    setTesting(true);
    setTestResult(null);
    try {
      const res = await fetch('/api/v1/admin/system-config/llm/test', {
        method: 'POST',
        headers: getAuthHeaders(),
      });
      const data = await res.json().catch(() => ({}));
      const d = data?.data;
      if (res.ok && data.success && d) {
        setTestResult({ ok: Boolean(d.ok), message: d.message || '', latencyMs: d.latencyMs });
      } else {
        setTestResult({ ok: false, message: data.message || 'Không kiểm tra được kết nối' });
      }
    } catch {
      setTestResult({ ok: false, message: 'Lỗi kết nối tới máy chủ' });
    } finally {
      setTesting(false);
    }
  };

  if (!isHrOrAdmin) {
    return (
      <div className="mx-auto max-w-3xl pb-24">
        <Panel>
          <div className="flex items-start gap-3">
            <ShieldAlert className="mt-0.5 h-5 w-5 text-danger" />
            <div>
              <div className="font-semibold text-ink">Không có quyền truy cập</div>
              <p className="mt-1 text-sm text-ink-muted">
                Chỉ Quản trị viên (Admin) hoặc HR mới được cấu hình LLM cho trợ lý ảo.
              </p>
            </div>
          </div>
        </Panel>
      </div>
    );
  }

  const configured = Boolean(config?.configured);

  return (
    <div className="mx-auto max-w-4xl space-y-4 pb-24">
      {/* Toast */}
      {toast && (
        <div
          className={`fixed right-4 top-4 z-50 flex items-center gap-2 rounded-xl border p-3 text-xs font-semibold shadow-lg ${
            toast.type === 'ok'
              ? 'border-status-ok-line bg-status-ok-soft text-status-ok'
              : 'border-status-danger-line bg-status-danger-soft text-status-danger'
          }`}
        >
          {toast.type === 'ok' ? <CheckCircle2 className="h-4 w-4" /> : <AlertCircle className="h-4 w-4" />}
          <span>{toast.text}</span>
        </div>
      )}

      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-accent-soft text-accent">
            <Bot className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-display text-lg font-extrabold text-ink">Trợ lý ảo &amp; LLM</h1>
            <p className="text-xs text-ink-muted">
              Cấu hình nhà cung cấp LLM cho fallback phân loại câu lệnh. Bật/tắt trợ lý ảo tại
              “Cấu hình hệ thống”. Dữ liệu nghiệp vụ luôn lấy từ endpoint có phân quyền — LLM không tự
              tạo dữ liệu.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => void fetchConfig()} disabled={loading} className="gap-1.5 text-xs">
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            <span>Nạp lại</span>
          </Button>
          <Button variant="outline" size="sm" onClick={() => void handleTest()} disabled={testing} className="gap-1.5 text-xs">
            <Wifi className={`h-3.5 w-3.5 ${testing ? 'animate-pulse' : ''}`} />
            <span>Kiểm tra kết nối</span>
          </Button>
        </div>
      </div>

      {/* Cover tổng quan */}
      <div className="overflow-hidden rounded-[16px] border border-line bg-ink px-5 py-4 text-canvas">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <div className="text-[10.5px] font-extrabold uppercase tracking-[0.08em] text-canvas/60">
              Trí tuệ hỗ trợ
            </div>
            <div className="mt-1 flex items-center gap-2 font-display text-lg font-extrabold">
              <Sparkles className="h-5 w-5" />
              {configured ? 'LLM đang hoạt động' : 'LLM chưa sẵn sàng'}
            </div>
            <p className="mt-1 max-w-lg text-xs leading-relaxed text-canvas/75">
              Khi bật, câu lệnh chưa khớp rule sẽ được LLM phân loại (chỉ trả intent + tháng, không trả văn
              bản tự do). Tắt LLM thì trợ lý vẫn chạy các tra cứu rule-first.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Badge variant={config?.enabled ? 'ok' : 'gray'}>{config?.enabled ? 'Đang bật' : 'Đang tắt'}</Badge>
            <Badge variant={configured ? 'ok' : 'warn'}>{configured ? 'Đủ cấu hình' : 'Thiếu cấu hình'}</Badge>
            <Badge variant="gray">{config?.source === 'database' ? 'Nguồn: Database' : 'Nguồn: Env'}</Badge>
          </div>
        </div>
      </div>

      {/* Test result */}
      {testResult && (
        <div
          className={`flex items-start gap-2 rounded-xl border p-3 text-xs font-semibold ${
            testResult.ok
              ? 'border-status-ok-line bg-status-ok-soft text-status-ok'
              : 'border-status-danger-line bg-status-danger-soft text-status-danger'
          }`}
        >
          {testResult.ok ? <CheckCircle2 className="mt-0.5 h-4 w-4" /> : <AlertCircle className="mt-0.5 h-4 w-4" />}
          <div>
            <div>{testResult.message}</div>
            {typeof testResult.latencyMs === 'number' && (
              <div className="mt-0.5 text-[11px] font-normal opacity-80">Độ trễ: {testResult.latencyMs} ms</div>
            )}
          </div>
        </div>
      )}

      {/* Form */}
      <Panel>
        <form onSubmit={handleSave} className="space-y-4">
          <div className="flex items-center justify-between gap-3 rounded-xl border border-line bg-surface-secondary px-3 py-2.5">
            <div className="flex items-center gap-2">
              <ShieldCheck className="h-4 w-4 text-accent" />
              <div>
                <div className="text-sm font-semibold text-ink">Bật fallback LLM</div>
                <div className="text-[11px] text-ink-muted">Tắt để trợ lý chỉ dùng bộ rule (không gọi ra ngoài).</div>
              </div>
            </div>
            <label className="inline-flex cursor-pointer items-center gap-2">
              <input
                type="checkbox"
                checked={enabled}
                onChange={(e) => setEnabled(e.target.checked)}
                className="h-4 w-4 accent-[var(--accent)]"
              />
              <span className="text-xs font-semibold text-ink">{enabled ? 'Bật' : 'Tắt'}</span>
            </label>
          </div>

          <div className="grid gap-3 md:grid-cols-2">
            <label className="block">
              <span className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-ink">
                <Database className="h-3.5 w-3.5" /> Base URL
              </span>
              <input
                type="text"
                value={baseUrl}
                onChange={(e) => setBaseUrl(e.target.value)}
                placeholder="https://api.openai.com/v1"
                className="w-full rounded-lg border border-line bg-surface px-3 py-2 text-sm text-ink outline-none focus:border-accent"
              />
              <span className="mt-1 block text-[11px] text-ink-muted">OpenAI-compatible, vd .../v1</span>
            </label>

            <label className="block">
              <span className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-ink">
                <Sparkles className="h-3.5 w-3.5" /> Model
              </span>
              <input
                type="text"
                value={model}
                onChange={(e) => setModel(e.target.value)}
                placeholder="gpt-4o-mini"
                className="w-full rounded-lg border border-line bg-surface px-3 py-2 text-sm text-ink outline-none focus:border-accent"
              />
            </label>

            <label className="block md:col-span-2">
              <span className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-ink">
                <KeyRound className="h-3.5 w-3.5" /> API key
              </span>
              <input
                type="password"
                value={apiKey}
                onChange={(e) => setApiKey(e.target.value)}
                placeholder={config?.apiKeyMasked ? `Đang lưu: ${config.apiKeyMasked} — để trống nếu không đổi` : 'sk-...'}
                autoComplete="new-password"
                className="w-full rounded-lg border border-line bg-surface px-3 py-2 text-sm text-ink outline-none focus:border-accent"
              />
              <span className="mt-1 block text-[11px] text-ink-muted">
                Key được lưu bí mật và chỉ hiển thị dạng mask. Để trống để giữ nguyên key hiện tại.
              </span>
            </label>

            <label className="block">
              <span className="mb-1 flex items-center gap-1.5 text-xs font-semibold text-ink">
                <Clock className="h-3.5 w-3.5" /> Timeout (giây)
              </span>
              <input
                type="number"
                min={3}
                max={120}
                value={timeoutSeconds}
                onChange={(e) => setTimeoutSeconds(e.target.value)}
                className="w-full rounded-lg border border-line bg-surface px-3 py-2 text-sm text-ink outline-none focus:border-accent"
              />
            </label>

            <label className="block">
              <span className="mb-1 text-xs font-semibold text-ink">Lý do thay đổi (audit)</span>
              <input
                type="text"
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                className="w-full rounded-lg border border-line bg-surface px-3 py-2 text-sm text-ink outline-none focus:border-accent"
              />
            </label>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 border-t border-line pt-3">
            <div className="text-[11px] text-ink-muted">
              {config?.updatedBy ? (
                <>
                  Cập nhật bởi <span className="font-semibold text-ink">{config.updatedBy}</span>
                  {config.updatedAt ? ` · ${fmtUpdated(config.updatedAt)}` : ''}
                </>
              ) : (
                'Chưa có cấu hình lưu trong Database'
              )}
            </div>
            <div className="flex items-center gap-2">
              <span className="text-[11px] text-ink-muted">“Kiểm tra kết nối” dùng cấu hình đã lưu.</span>
              <Button type="submit" variant="primary" size="sm" disabled={saving} className="gap-1.5 text-xs">
                <Save className="h-3.5 w-3.5" />
                <span>{saving ? 'Đang lưu…' : 'Lưu cấu hình'}</span>
              </Button>
            </div>
          </div>
        </form>
      </Panel>

      <div className="rounded-xl border border-line bg-surface-secondary p-3 text-[11px] leading-relaxed text-ink-muted">
        <span className="font-semibold text-ink">Nguyên tắc an toàn:</span> LLM chỉ phân loại câu lệnh (trả
        intent/tháng) và bị giới hạn schema + rate-limit; mọi dữ liệu tra cứu lấy từ endpoint có phân quyền.
        Quy chế trả nguyên văn từ Rule Engine, không do LLM viết.
      </div>
    </div>
  );
};
