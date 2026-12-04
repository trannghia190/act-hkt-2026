import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CalendarDays,
  CheckCircle2,
  Loader2,
  Mic,
  Send,
  Sparkles,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import {
  parseCommand,
  toLocalIso,
  workingDaysBetween,
} from './intent';
import type { HalfDayPeriod, ParsedLeave, ParsedRequest, QuotaScope } from './intent';
import { useAuth } from '../../../context/AuthContext';
import { useAssistantFeature } from '../../../hooks/useAssistantFeature';
import { hasManagerMenu, isHrLike } from '../../../utils/roles';

/**
 * Trợ lý ảo — lớp hội thoại gọn trên giao diện web.
 *
 * NGUYÊN TẮC:
 *  - Lệnh giọng nói/gõ được phân loại bằng RULE (intent.ts), KHÔNG dùng LLM.
 *  - Không bao giờ tự gửi đơn: luôn mở FORM điền sẵn để người dùng xem/sửa rồi bấm Gửi.
 *  - Số phép còn lại lấy thẳng từ /leaves/my-balance; quota/duyệt vẫn do backend quyết.
 */

type Role = 'user' | 'assistant';

interface Message {
  id: number;
  role: Role;
  text: string;
  link?: { href: string; label: string };
}

/** Kết quả một tra cứu: text để hiển thị/đọc + link gợi ý (nếu có). */
interface Reply {
  text: string;
  link?: { href: string; label: string };
  /** Nhãn ngắn của nguồn dữ liệu — dùng khi LLM tổng hợp nhiều tra cứu. */
  label?: string;
}

interface DraftLeave {
  startDate: string;
  endDate: string;
  leaveType: string;
  halfDay: boolean;
  halfDayPeriod: HalfDayPeriod;
  reason: string;
}

/** Đơn WFH / đi muộn / bổ sung công — điền sẵn, người dùng sửa rồi gửi. */
interface DraftRequest {
  type: 'WFH' | 'LATE_EARLY' | 'ADJUST';
  startDate: string;
  endDate: string;
  halfDay: boolean;
  halfDayPeriod: HalfDayPeriod;
  minutes: number;
  kind: 'LATE' | 'EARLY' | 'IN' | 'OUT';
  time: string;
  reason: string;
}

let assistantAuthToken: string | undefined;

/** Cập nhật token từ AuthContext — ưu tiên hơn bản trong localStorage (tránh session cũ). */
export function setAssistantAuthToken(token?: string): void {
  assistantAuthToken = token;
}

const authHeaders = (): Record<string, string> => {
  try {
    const token =
      assistantAuthToken || JSON.parse(localStorage.getItem('pulse_auth_user') || '{}')?.accessToken;
    return token
      ? { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }
      : { 'Content-Type': 'application/json' };
  } catch {
    return { 'Content-Type': 'application/json' };
  }
};

/** Header cho multipart: KHÔNG set Content-Type để trình duyệt tự thêm boundary. */
const authTokenOnly = (): Record<string, string> => {
  try {
    const token =
      assistantAuthToken || JSON.parse(localStorage.getItem('pulse_auth_user') || '{}')?.accessToken;
    return token ? { Authorization: `Bearer ${token}` } : {};
  } catch {
    return {};
  }
};

const FALLBACK_LEAVE_TYPES = [
  { code: 'AL', name: 'Phép năm', requiresAttachment: false },
  { code: 'S', name: 'Nghỉ ốm', requiresAttachment: true },
  { code: 'NL', name: 'Nghỉ lễ tết', requiresAttachment: false },
  { code: 'RO', name: 'Nghỉ bù', requiresAttachment: false },
  { code: 'CL', name: 'Nghỉ việc riêng có lương', requiresAttachment: false },
  { code: 'ML', name: 'Thai sản nữ (hưởng BHXH)', requiresAttachment: true },
  { code: 'PL', name: 'Nghỉ khi có vợ sinh', requiresAttachment: true },
  { code: 'UP', name: 'Nghỉ không lương', requiresAttachment: false },
  { code: 'HIEU', name: 'Hiếu hỉ', requiresAttachment: false },
  { code: 'TANG', name: 'Tang gia', requiresAttachment: false },
];

const WEEKDAY = ['Chủ nhật', 'Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy'];

const formatVnDate = (iso: string): string => {
  const d = new Date(iso + 'T00:00:00');
  if (isNaN(d.getTime())) return iso;
  return `${WEEKDAY[d.getDay()]}, ${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
};

/** "2026-12-02" → "02/12" (gọn cho nhãn tuần). */
const formatShortDate = (iso: string): string => {
  const d = new Date(iso + 'T00:00:00');
  if (isNaN(d.getTime())) return iso;
  return `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}`;
};

const num = (v: unknown): number => {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
};

/** HH:mm từ ISO datetime (hoặc chuỗi "HH:mm[:ss]"). */
const fmtTime = (iso?: string | null): string => {
  if (!iso) return '--';
  const d = new Date(iso);
  if (!isNaN(d.getTime())) {
    return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  }
  const m = String(iso).match(/(\d{1,2}):(\d{2})/);
  return m ? `${m[1].padStart(2, '0')}:${m[2]}` : String(iso);
};

const speakErrorMap: Record<string, string> = {
  'not-allowed': 'Chưa được cấp quyền micro. Hãy bật micro cho trang này, hoặc gõ lệnh bên dưới.',
  'service-not-allowed': 'Trình duyệt chặn micro trên trang này. Bạn gõ lệnh bên dưới nhé.',
  'no-speech': 'Mình chưa nghe rõ. Giữ nút và nói lại, hoặc gõ lệnh.',
  'audio-capture': 'Không tìm thấy micro trên thiết bị.',
  network: 'Không kết nối được dịch vụ nhận giọng nói. Thử lại hoặc gõ lệnh.',
  aborted: '',
};

export const AssistantSheet: React.FC = () => {
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<Message[]>([]);
  const [input, setInput] = useState('');
  const [listening, setListening] = useState(false);
  const [interim, setInterim] = useState('');
  const [speechError, setSpeechError] = useState('');
  const [draft, setDraft] = useState<DraftLeave | null>(null);
  const [draftFiles, setDraftFiles] = useState<File[]>([]);
  const [reqDraft, setReqDraft] = useState<DraftRequest | null>(null);
  // Xác nhận hàng loạt (duyệt/từ chối) — chỉ tải lên khi người dùng bấm Xác nhận.
  const [bulkDraft, setBulkDraft] = useState<{
    action: 'APPROVE' | 'REJECT';
    ids: string[];
    breakdown: { label: string; count: number }[];
    reason: string;
  } | null>(null);
  const [bulkBusy, setBulkBusy] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [thinking, setThinking] = useState(false);
  const [leaveTypes, setLeaveTypes] = useState<
    { code: string; name: string; requiresAttachment?: boolean; defaultDays?: number; submitWithinDays?: number }[]
  >(FALLBACK_LEAVE_TYPES);
  const [speakEnabled, setSpeakEnabled] = useState(true);

  const { user } = useAuth();
  // Đồng bộ token mới nhất cho authHeaders (tránh đọc phải token cũ trong localStorage).
  useEffect(() => {
    setAssistantAuthToken(user?.accessToken);
  }, [user?.accessToken]);
  // Cờ tính năng thử nghiệm do HR/Admin bật/tắt (fail-closed: mặc định ẩn).
  const featureEnabled = useAssistantFeature(user?.accessToken);
  // Duyệt/từ chối hàng loạt chỉ dành cho quản lý (kể cả trưởng nhóm có managerScope) hoặc HR.
  // Backend vẫn kiểm tra lại quyền từng đơn.
  const canBulk = isHrLike(user?.role) || hasManagerMenu(user?.role, user?.managerScope);

  const idRef = useRef(0);
  const recRef = useRef<SpeechRecognition | null>(null);
  // Chốt an toàn: nếu engine không bắn onend sau khi thả nút, tự kết thúc để không kẹt.
  const stopWatchRef = useRef<number | null>(null);
  const finalTextRef = useRef('');
  // Phần chữ tạm (interim) mới nhất — dùng làm fallback khi trình duyệt không kịp
  // chốt đoạn cuối thành "final" trước khi onend sau khi người dùng thả nút.
  const partialRef = useRef('');
  // Người dùng còn đang giữ nút mic? Có → onend do trình duyệt tự ngắt giữa chừng
  // (im lặng) thì nghe tiếp; không → người dùng đã thả nút, chốt và gửi lệnh.
  const pressingRef = useRef(false);
  const erroredRef = useRef(false);
  const handledRef = useRef(false);
  const endRef = useRef<HTMLDivElement | null>(null);
  const typesLoadedRef = useRef(false);
  // Giữ tham chiếu runCommand mới nhất — rec.onend (closure) gọi qua ref này.
  const runCommandRef = useRef<(t: string) => void>(() => {});

  const speechSupported = useMemo(
    () => typeof window !== 'undefined' && !!(window.SpeechRecognition || window.webkitSpeechRecognition),
    [],
  );
  const ttsSupported = typeof window !== 'undefined' && 'speechSynthesis' in window;

  const push = useCallback((role: Role, text: string, link?: { href: string; label: string }) => {
    setMessages((prev) => [...prev, { id: ++idRef.current, role, text, link }]);
  }, []);

  const speak = useCallback(
    (text: string) => {
      if (!speakEnabled || !ttsSupported || !text) return;
      try {
        window.speechSynthesis.cancel();
        const utter = new SpeechSynthesisUtterance(text);
        utter.lang = 'vi-VN';
        utter.rate = 1;
        window.speechSynthesis.speak(utter);
      } catch {
        /* TTS là phần thưởng, lỗi thì bỏ qua */
      }
    },
    [speakEnabled, ttsSupported],
  );

  /** Hiển thị + đọc một kết quả tra cứu. */
  const deliver = useCallback(
    (r: Reply) => {
      push('assistant', r.text, r.link);
      speak(r.text);
    },
    [push, speak],
  );

  const leaveTypeName = useCallback(
    (code: string) => leaveTypes.find((t) => t.code === code)?.name || FALLBACK_LEAVE_TYPES.find((t) => t.code === code)?.name || code,
    [leaveTypes],
  );

  // Loại nghỉ đang chọn bắt buộc giấy tờ → chặn gửi trong chat, hướng người dùng mở trang Đơn.
  const draftNeedsAttachment = Boolean(
    draft && leaveTypes.find((t) => t.code === draft.leaveType)?.requiresAttachment,
  );

  // Nạp loại nghỉ một lần khi mở lần đầu (để tên loại hiển thị đúng như cấu hình).
  useEffect(() => {
    if (!open || typesLoadedRef.current) return;
    typesLoadedRef.current = true;
    fetch('/api/v1/leave-types', { headers: authHeaders() })
      .then((r) => r.json())
      .then((j) => {
        if (Array.isArray(j?.data) && j.data.length > 0) {
          setLeaveTypes(
            j.data.map((lt: any) => ({
              code: lt.code,
              name: lt.name,
              requiresAttachment: Boolean(lt.requiresAttachment),
              defaultDays: num(lt.defaultDays),
              submitWithinDays: num(lt.submitWithinDays),
            })),
          );
        }
      })
      .catch(() => undefined);
  }, [open]);

  // KHÔNG phụ thuộc `interim`: mỗi ký tự nhận giọng nói không được kéo panel nhảy.
  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [messages, draft, reqDraft, bulkDraft, open]);

  const stopListening = useCallback(() => {
    pressingRef.current = false;
    try {
      recRef.current?.stop();
    } catch {
      /* ignore */
    }
    // Watchdog: nhỡ trình duyệt không bắn onend (thường gặp khi layout đổi/focus mất),
    // vẫn phải nhả trạng thái và chốt câu đã nghe thay vì kẹt "đang nghe".
    if (stopWatchRef.current) window.clearTimeout(stopWatchRef.current);
    stopWatchRef.current = window.setTimeout(() => {
      pressingRef.current = false;
      setListening(false);
      setInterim('');
      if (!handledRef.current) {
        const txt = `${finalTextRef.current} ${partialRef.current}`.trim();
        if (txt) {
          handledRef.current = true;
          runCommandRef.current?.(txt);
        }
      }
    }, 2000);
  }, []);

  // Escape đóng hội thoại + khoá cuộn nền khi mở (giống Modal của dự án).
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (listening) stopListening();
        setOpen(false);
      }
    };
    document.body.style.overflow = 'hidden';
    window.addEventListener('keydown', onKey);
    return () => {
      document.body.style.overflow = '';
      window.removeEventListener('keydown', onKey);
    };
  }, [open, listening, stopListening]);

  const startListening = useCallback(() => {
    setSpeechError('');
    const Ctor = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Ctor) {
      setSpeechError('Trình duyệt này chưa hỗ trợ nhận giọng nói. Bạn gõ lệnh bên dưới nhé.');
      return;
    }
    if (pressingRef.current) return;
    if (stopWatchRef.current) {
      window.clearTimeout(stopWatchRef.current);
      stopWatchRef.current = null;
    }

    pressingRef.current = true;
    erroredRef.current = false;
    handledRef.current = false;
    finalTextRef.current = '';
    partialRef.current = '';
    setInterim('');

    // Push-to-talk: `continuous = true` để trình duyệt KHÔNG tự cắt câu khi người
    // nói ngừng nghỉ giữa chừng — chỉ chốt khi ta gọi stop() lúc thả nút.
    const createRecognition = (): SpeechRecognition => {
      const rec = new Ctor();
      rec.lang = 'vi-VN';
      rec.interimResults = true;
      rec.continuous = true;
      rec.maxAlternatives = 1;

      rec.onresult = (event: SpeechRecognitionEvent) => {
        let interimStr = '';
        for (let i = event.resultIndex; i < event.results.length; i += 1) {
          const res = event.results[i];
          const txt = res[0]?.transcript ?? '';
          if (res.isFinal) finalTextRef.current += txt;
          else interimStr += txt;
        }
        partialRef.current = interimStr.trim();
        setInterim(`${finalTextRef.current}${interimStr}`.trim());
      };
      rec.onerror = (event: SpeechRecognitionErrorEvent) => {
        // 'aborted'/'no-speech' khi ta chủ động stop hoặc im lặng — không phải lỗi thật.
        if (event.error !== 'aborted' && event.error !== 'no-speech') {
          erroredRef.current = true;
          const msg = speakErrorMap[event.error];
          if (msg) setSpeechError(msg);
        }
      };
      rec.onend = () => {
        // Trình duyệt tự ngắt (im lặng kéo dài / hết giờ) trong khi người dùng vẫn
        // đang giữ nút → khởi động lại và giữ nguyên chữ đã nghe, không gửi sớm.
        if (pressingRef.current && !erroredRef.current) {
          try {
            const next = createRecognition();
            recRef.current = next;
            next.start();
            return;
          } catch {
            /* rơi xuống chốt lệnh */
          }
        }
        pressingRef.current = false;
        if (stopWatchRef.current) {
          window.clearTimeout(stopWatchRef.current);
          stopWatchRef.current = null;
        }
        recRef.current = null;
        setListening(false);
        setInterim('');
        if (erroredRef.current) return;
        const txt = `${finalTextRef.current} ${partialRef.current}`.trim();
        if (txt && !handledRef.current) {
          handledRef.current = true;
          runCommandRef.current?.(txt);
        }
      };

      return rec;
    };

    const rec = createRecognition();
    recRef.current = rec;
    try {
      rec.start();
      setListening(true);
    } catch {
      pressingRef.current = false;
      setListening(false);
      setSpeechError('Không khởi động được micro. Thử lại hoặc gõ lệnh.');
    }
  }, []);

  // ── Hành động theo intent ────────────────────────────────────────────────

  const actBalance = useCallback(async (): Promise<Reply> => {
    try {
      const res = await fetch('/api/v1/leaves/my-balance', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      if (!res.ok || !j?.data) {
        return { text: 'Mình chưa lấy được số phép. Bạn thử lại sau nhé.' };
      }
      const b = j.data;
      const remaining = Number(b.remaining ?? 0);
      const available = Number(b.availableForLeave ?? b.remaining ?? 0);
      const pending = Number(b.pendingLeaveDays ?? 0);
      let text = `Bạn còn ${remaining} ngày phép năm`;
      if (available !== remaining) text += ` (khả dụng để gửi đơn: ${available} ngày)`;
      if (pending > 0) text += `, đang chờ duyệt ${pending} ngày`;
      text += '.';
      return { text, label: 'Số dư phép' };
    } catch {
      return { text: 'Mình chưa lấy được số phép — kiểm tra kết nối giúp mình nhé.' };
    }
  }, []);

  const actLeave = useCallback(
    (leave: ParsedLeave) => {
      setReqDraft(null);
      setDraftFiles([]);
      const next: DraftLeave = {
        startDate: leave.startDate,
        endDate: leave.endDate,
        leaveType: leave.leaveType,
        halfDay: leave.halfDay,
        halfDayPeriod: leave.halfDayPeriod,
        reason: leave.reason,
      };
      setDraft(next);
      const period = leave.halfDay ? (leave.halfDayPeriod === 'MORNING' ? 'buổi sáng' : 'buổi chiều') : '';
      const when = formatVnDate(leave.startDate);
      const msg = `Mình điền sẵn đơn ${leaveTypeName(leave.leaveType)}${leave.halfDay ? ` (${period})` : ''} cho ${when}. Bạn kiểm tra lại rồi bấm “Gửi đơn” nhé.`;
      push('assistant', msg);
      speak(msg);
    },
    [leaveTypeName, push, speak],
  );

  // Đơn WFH / đi muộn / bổ sung công — mở form điền sẵn (không tự gửi).
  const actRequest = useCallback(
    (req: ParsedRequest) => {
      setDraft(null);
      setDraftFiles([]);
      setReqDraft({
        type: req.type,
        startDate: req.startDate,
        endDate: req.endDate,
        halfDay: req.halfDay,
        halfDayPeriod: req.halfDayPeriod,
        minutes: req.minutes > 0 ? req.minutes : 15,
        kind: req.kind,
        time: req.time,
        reason: req.reason,
      });
      const label =
        req.type === 'WFH'
          ? 'WFH'
          : req.type === 'LATE_EARLY'
            ? req.kind === 'LATE'
              ? 'đi muộn'
              : 'về sớm'
            : 'bổ sung chấm công';
      const range =
        req.type === 'WFH' && req.startDate !== req.endDate
          ? `${formatVnDate(req.startDate)} → ${formatVnDate(req.endDate)}`
          : formatVnDate(req.startDate);
      const msg = `Mình điền sẵn đơn ${label} cho ${range}. Bạn kiểm tra lại rồi bấm “Gửi đơn” nhé.`;
      push('assistant', msg);
      speak(msg);
    },
    [push, speak],
  );

  // Liệt kê khả năng + câu lệnh mẫu (theo vai trò) — deterministic, không gọi LLM.
  const actCapabilities = useCallback(() => {
    const lines: string[] = [
      'Mình có thể hỗ trợ:',
      '',
      'HẠN MỨC & PHÉP',
      '• "phép còn lại" · "tôi còn bao nhiêu ngày nghỉ"',
      '• "còn WFH được mấy ngày" · "còn mấy lần bổ sung chấm công"',
      '• "tháng này đi muộn mấy lần"',
      '',
      'QUY CHẾ',
      '• "quy định nghỉ ốm như thế nào" · "hạn nộp đơn nghỉ phép"',
      '• "bán kính chấm công bao nhiêu" · "tổng hợp quy định về chấm công"',
      '• "liệt kê toàn bộ quy định"',
      '',
      'TẠO ĐƠN (điền sẵn — bạn xác nhận mới gửi)',
      '• "nghỉ phép ngày mai" · "nghỉ ốm 2 ngày"',
      '• "tạo đơn WFH ngày mai" · "đi muộn 20 phút hôm nay"',
      '• "bổ sung chấm công hôm qua"',
      '',
      'TRA CỨU',
      '• "bảng công tháng này" · "ca làm của tôi" · "hôm nay tôi chấm công chưa"',
      '• "loại nghỉ của công ty" · "lịch nhóm tuần này" · "ngày lễ năm nay"',
      '• "thông báo mới" · "việc cần làm" · "OKR của tôi"',
      '• "đơn của tôi duyệt chưa"',
    ];
    if (canBulk) {
      lines.push(
        '',
        'QUẢN LÝ / HR',
        '• "có đơn nào chờ duyệt không"',
        '• "duyệt tất cả đơn" · "hủy tất cả đơn" (luôn hỏi xác nhận)',
        '• "review OKR nhóm tôi"',
      );
    }
    if (isHrLike(user?.role)) lines.push('• "tổng hợp OKR công ty"');
    push('assistant', lines.join('\n'));
    speak('Mình có thể tra hạn mức, quy chế, tạo đơn và tra cứu. Xem danh sách câu mẫu trong khung chat nhé.');
  }, [canBulk, push, speak, user?.role]);

  // ── Tra cứu (read-only, dữ liệu từ endpoint có sẵn + phân quyền) ──────────────

  const actLeaveTypes = useCallback(async (): Promise<Reply> => {
    try {
      const res = await fetch('/api/v1/leave-types', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const list: any[] = Array.isArray(j?.data) ? j.data : [];
      if (!res.ok || list.length === 0) {
        return {
          text: 'Mình chưa lấy được danh mục loại nghỉ. Bạn xem trang Quy chế nhé.',
          link: { href: '/attendance/policy-doc', label: 'Mở trang Quy chế' },
          label: 'Loại nghỉ',
        };
      }
      const lines = list.map((lt) => {
        const days = num(lt.defaultDays) > 0 ? ` — hạn mức ${num(lt.defaultDays)} ngày/năm` : '';
        const attach = lt.requiresAttachment ? ' — cần giấy tờ' : '';
        const submit = num(lt.submitWithinDays) > 0 ? ` — nộp trong ${num(lt.submitWithinDays)} ngày` : '';
        return `• ${lt.name} (${lt.code})${days}${attach}${submit}`;
      });
      return {
        text: `Công ty có các loại nghỉ:\n${lines.join('\n')}`,
        link: { href: '/attendance/policy-doc', label: 'Xem quy chế chi tiết' },
        label: 'Loại nghỉ',
      };
    } catch {
      return { text: 'Mình chưa lấy được danh mục loại nghỉ.' };
    }
  }, []);

  const actPolicy = useCallback(
    async (text: string): Promise<Reply> => {
      setThinking(true);
      try {
        const res = await fetch('/api/v1/assistant/policy', {
          method: 'POST',
          headers: authHeaders(),
          body: JSON.stringify({ text }),
        });
        const j = await res.json().catch(() => ({}));
        const d = j?.data;
        if (res.ok && d?.matched) {
          // Backend trả câu trả lời đã render từ giá trị đang áp dụng (grounded).
          const answer =
            typeof d.answer === 'string' && d.answer.trim()
              ? d.answer.trim()
              : Array.isArray(d.fields)
                ? d.fields.map((f: any) => `• ${f.label}: ${f.value}`).join('\n')
                : '';
          return {
            text: answer || 'Mình chưa có thông tin cho câu này.',
            link: { href: '/attendance/policy-doc', label: 'Mở trang Quy chế' },
            label: 'Quy chế',
          };
        }
        const suggestions: string[] = Array.isArray(d?.suggestions) ? d.suggestions : [];
        const hint = suggestions.length ? `\nBạn thử hỏi: ${suggestions.slice(0, 3).join(' · ')}` : '';
        return {
          text: 'Mình chưa tìm thấy quy định phù hợp. Bạn xem trang Quy chế hoặc liên hệ HR nhé.' + hint,
          link: { href: '/attendance/policy-doc', label: 'Mở trang Quy chế' },
          label: 'Quy chế',
        };
      } catch {
        return { text: 'Mình chưa tra được quy chế — kiểm tra kết nối giúp mình nhé.' };
      } finally {
        setThinking(false);
      }
    },
    [],
  );

  const actMyStatus = useCallback(async (): Promise<Reply> => {
    try {
      const res = await fetch('/api/v1/attendance/today-status', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const t = j?.data?.today;
      if (!res.ok || !t) {
        return { text: 'Mình chưa lấy được trạng thái chấm công.' };
      }
      let msg: string;
      if (!t.hasCheckedIn) {
        msg = 'Hôm nay bạn chưa chấm công vào. Nhớ chấm công khi tới văn phòng nhé.';
      } else if (!t.hasCheckedOut) {
        msg = `Hôm nay bạn đã chấm công vào lúc ${fmtTime(t.checkInAt)}, chưa chấm công ra.`;
      } else {
        msg = `Hôm nay bạn đã chấm công vào lúc ${fmtTime(t.checkInAt)} và ra lúc ${fmtTime(t.checkOutAt)}.`;
      }
      return { text: msg, link: { href: '/attendance/checkin', label: 'Mở Chấm công' }, label: 'Chấm công hôm nay' };
    } catch {
      return { text: 'Mình chưa lấy được trạng thái chấm công.' };
    }
  }, []);

  const actMyShift = useCallback(async (): Promise<Reply> => {
    try {
      const res = await fetch('/api/v1/attendance/my-shift', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const d = j?.data;
      if (!res.ok || !d || !d.name) {
        return {
          text: 'Bạn chưa được gán ca làm việc. Liên hệ HR để được cấu hình ca nhé.',
          link: { href: '/attendance/checkin', label: 'Mở Chấm công' },
          label: 'Ca làm',
        };
      }
      const hours = num(d.requiredWorkHours) > 0 ? `, ${num(d.requiredWorkHours)} giờ/ngày` : '';
      return {
        text: `Ca của bạn: ${d.name} — vào ${d.checkInStart}–${d.checkInEnd}, tan ${d.checkOutStart}–${d.checkOutEnd}${hours}.`,
        link: { href: '/attendance/checkin', label: 'Mở Chấm công' },
        label: 'Ca làm',
      };
    } catch {
      return { text: 'Mình chưa lấy được ca làm của bạn.' };
    }
  }, []);

  const actMyTimesheet = useCallback(
    async (month?: string): Promise<Reply> => {
      try {
        const q = month ? `?month=${encodeURIComponent(month)}` : '';
        const res = await fetch(`/api/v1/attendance/my-timesheet${q}`, { headers: authHeaders() });
        const j = await res.json().catch(() => ({}));
        const d = j?.data;
        if (!res.ok || !d) {
          return { text: 'Mình chưa lấy được bảng công.' };
        }
        const m = d.month || month || 'tháng này';
        let msg = `Bảng công ${m}: đi làm ${num(d.actualDays)} ngày`;
        if (num(d.wfhDays) > 0) msg += `, WFH ${num(d.wfhDays)} ngày`;
        if (num(d.leaveDays) > 0) msg += `, nghỉ phép ${num(d.leaveDays)} ngày`;
        if (num(d.lateCount) > 0) msg += `, đi muộn ${num(d.lateCount)} lần`;
        msg += `, còn ${num(d.remainingLeave)} ngày phép.`;
        const href = month ? `/attendance/my-timesheet?month=${encodeURIComponent(month)}` : '/attendance/my-timesheet';
        return { text: msg, link: { href, label: 'Mở Bảng công' }, label: 'Bảng công' };
      } catch {
        return { text: 'Mình chưa lấy được bảng công.' };
      }
    },
    [],
  );

  const actTeamSchedule = useCallback(
    async (month?: string): Promise<Reply> => {
      try {
        const q = month ? `?month=${encodeURIComponent(month)}` : '';
        const res = await fetch(`/api/v1/attendance/team-schedule${q}`, { headers: authHeaders() });
        const j = await res.json().catch(() => ({}));
        const d = j?.data;
        if (!res.ok || !d) {
          return {
            text: 'Mình chưa lấy được lịch nhóm. Có thể bạn chưa có quyền xem.',
            link: { href: '/attendance/team-schedule', label: 'Mở Lịch nhóm' },
            label: 'Lịch nhóm',
          };
        }
        let msg = `Lịch nhóm ${d.month || ''} (${d.scope || 'nhóm của bạn'}, ${num(d.teamSize)} người).`;
        const conflicts: any[] = Array.isArray(d.conflicts) ? d.conflicts : [];
        if (conflicts.length > 0) {
          const dates = conflicts.slice(0, 5).map((c) => c.date).join(', ');
          msg += ` Cần chú ý các ngày vắng nhiều: ${dates}.`;
        } else {
          msg += ' Chưa có cảnh báo vắng nhiều.';
        }
        return { text: msg, link: { href: '/attendance/team-schedule', label: 'Mở Lịch nhóm' }, label: 'Lịch nhóm' };
      } catch {
        return { text: 'Mình chưa lấy được lịch nhóm.' };
      }
    },
    [],
  );

  // Hạn mức của tôi (WFH tuần này / đi muộn & bổ sung công tháng này) — số liệu real-time.
  const actQuota = useCallback(async (scope: QuotaScope, remainingOnly = false): Promise<Reply> => {
    try {
      const res = await fetch('/api/v1/requests/my-quota', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const d = j?.data;
      if (!res.ok || !d) {
        return { text: 'Mình chưa lấy được hạn mức. Bạn thử lại sau nhé.' };
      }
      const fmt = (v: unknown) => {
        const n = num(v);
        return Number.isInteger(n) ? String(n) : n.toFixed(1);
      };
      const weekLabel =
        d.weekStart && d.weekEnd ? ` (${formatShortDate(d.weekStart)}–${formatShortDate(d.weekEnd)})` : '';
      const wfhUsed = fmt(d.wfhWeekUsed), wfhMax = fmt(d.wfhMax), wfhRem = fmt(d.wfhRemaining);
      const lateUsed = fmt(d.lateUsed), lateMax = fmt(d.lateMax), lateRem = fmt(d.lateRemaining);
      const adjUsed = fmt(d.adjustUsed), adjMax = fmt(d.adjustMax), adjRem = fmt(d.adjustRemaining);
      let text: string;
      if (scope === 'WFH') {
        text = remainingOnly
          ? `Tuần này${weekLabel} bạn còn được WFH ${wfhRem} ngày (đã dùng ${wfhUsed}/${wfhMax}).`
          : `Tuần này${weekLabel} bạn đã WFH ${wfhUsed}/${wfhMax} ngày — còn được WFH ${wfhRem} ngày nữa.`;
      } else if (scope === 'LATE_EARLY') {
        text = remainingOnly
          ? `Tháng này bạn còn được ${lateRem} lần đi muộn/về sớm (đã dùng ${lateUsed}/${lateMax}).`
          : `Tháng này bạn đã dùng ${lateUsed}/${lateMax} lần đi muộn/về sớm — còn được ${lateRem} lần.`;
      } else if (scope === 'ADJUST') {
        text = remainingOnly
          ? `Tháng này bạn còn được ${adjRem} lần bổ sung chấm công (đã gửi ${adjUsed}/${adjMax}).`
          : `Tháng này bạn đã gửi ${adjUsed}/${adjMax} đơn bổ sung chấm công — còn được ${adjRem} lần.`;
      } else {
        text =
          `Tuần này${weekLabel} bạn đã WFH ${wfhUsed}/${wfhMax} ngày (còn ${wfhRem}). ` +
          `Tháng này: đi muộn/về sớm ${lateUsed}/${lateMax} lần (còn ${lateRem}); ` +
          `bổ sung chấm công ${adjUsed}/${adjMax} lần (còn ${adjRem}).`;
      }
      return { text, link: { href: '/attendance/requests', label: 'Mở Đơn của tôi' }, label: 'Hạn mức' };
    } catch {
      return { text: 'Mình chưa lấy được hạn mức — kiểm tra kết nối giúp mình nhé.' };
    }
  }, []);

  // Chạy 1 intent tra cứu → trả kết quả (không push), tái dùng cho cả rule lẫn LLM.
  const collectRead = useCallback(
    async (intent: string, opts: { month?: string; quota?: string; text: string }): Promise<Reply | null> => {
      switch (intent) {
        case 'BALANCE':
          return actBalance();
        case 'LEAVE_TYPES':
          return actLeaveTypes();
        case 'POLICY':
          return actPolicy(opts.text);
        case 'MY_STATUS':
          return actMyStatus();
        case 'MY_SHIFT':
          return actMyShift();
        case 'MY_TIMESHEET':
          return actMyTimesheet(opts.month);
        case 'TEAM_SCHEDULE':
          return actTeamSchedule(opts.month);
        case 'MY_QUOTA': {
          const q = opts.quota === 'WFH' || opts.quota === 'LATE_EARLY' || opts.quota === 'ADJUST' ? opts.quota : 'ALL';
          return actQuota(q as QuotaScope);
        }
        default:
          return null;
      }
    },
    [actBalance, actLeaveTypes, actPolicy, actMyStatus, actMyShift, actMyTimesheet, actTeamSchedule, actQuota],
  );

  // LLM tổng hợp câu trả lời từ dữ liệu đã lấy (grounded). Lỗi/không cấu hình → nối văn bản.
  const composeReply = useCallback(async (question: string, replies: Reply[]): Promise<Reply> => {
    const link = replies.find((r) => r.link)?.link;
    const fallbackText = replies.map((r) => r.text).join('\n');
    try {
      const res = await fetch('/api/v1/assistant/compose', {
        method: 'POST',
        headers: authHeaders(),
        body: JSON.stringify({
          question,
          snippets: replies.map((r) => ({ label: r.label || '', text: r.text })),
        }),
      });
      const j = await res.json().catch(() => ({}));
      const reply = j?.data?.reply;
      if (res.ok && typeof reply === 'string' && reply.trim()) {
        return { text: reply.trim(), link, label: 'Tổng hợp' };
      }
    } catch {
      /* rơi về nối văn bản */
    }
    return { text: fallbackText, link, label: 'Tổng hợp' };
  }, []);

  // Agent read-only: LLM chọn tool trong catalog server để trả lời tính năng chưa có intent.
  // Chỉ chấp nhận khi LLM THỰC SỰ gọi tool (toolsUsed>0) — tránh trả lời lan man.
  const actAgent = useCallback(
    async (text: string): Promise<boolean> => {
      try {
        const res = await fetch('/api/v1/assistant/chat', {
          method: 'POST',
          headers: authHeaders(),
          body: JSON.stringify({ text }),
        });
        const j = await res.json().catch(() => ({}));
        const d = j?.data;
        const answer = typeof d?.answer === 'string' ? d.answer.trim() : '';
        const toolsUsed: string[] = Array.isArray(d?.toolsUsed) ? d.toolsUsed : [];
        if (res.ok && answer && toolsUsed.length > 0) {
          deliver({ text: answer, label: 'Tổng hợp' });
          return true;
        }
        // Ghi lý do để chẩn đoán (LLM_NOT_CONFIGURED / NO_TOOL_USED / RATE_LIMITED…).
        if (d?.reason) console.debug('[assistant] agent không trả lời:', d.reason, toolsUsed);
      } catch {
        /* rơi về luồng intent cũ */
      }
      return false;
    },
    [deliver],
  );

  // Rule không nhận ra → hỏi backend (fallback LLM, schema chặt). LLM chọn các nguồn cần
  // query (1..n intent) + tham số; dữ liệu do client lấy từ endpoint có sẵn. Nhiều nguồn thì
  // LLM tổng hợp câu trả lời từ dữ liệu đã lấy (không bịa số). Ngoài phạm vi → câu TỪ CHỐI.
  const actLlmFallback = useCallback(
    async (text: string) => {
      const HELP_SUGGESTION =
        'Mình chưa hiểu ý này. Bạn thử: “phép còn lại”, “WFH tuần này mấy ngày”, “tháng này đi muộn mấy lần”, “bảng công tháng này”, “quy định nghỉ phép” — hoặc bấm gợi ý bên dưới.';
      setThinking(true);
      try {
        // Ưu tiên agent tool read-only cho tính năng chưa có intent riêng.
        if (await actAgent(text)) return;
        const res = await fetch('/api/v1/assistant/parse-intent', {
          method: 'POST',
          headers: authHeaders(),
          body: JSON.stringify({ text }),
        });
        const json = await res.json().catch(() => ({}));
        const data = json?.data;

        // LEAVE là HÀNH ĐỘNG (mở form điền sẵn) — ưu tiên xử lý trước.
        if (res.ok && (data?.intent === 'LEAVE' || data?.intents?.some?.((p: any) => p.intent === 'LEAVE')) && data.leave) {
          actLeave({
            startDate: data.leave.startDate,
            endDate: data.leave.endDate,
            leaveType: data.leave.leaveType,
            halfDay: Boolean(data.leave.halfDay),
            halfDayPeriod: data.leave.halfDayPeriod === 'AFTERNOON' ? 'AFTERNOON' : 'MORNING',
            reason: data.leave.reason || 'Việc cá nhân',
          });
          return;
        }

        // LLM chỉ chọn rule_key (POLICY_RULES) → tra quy chế grounded qua endpoint policy.
        if (res.ok && (data?.intent === 'POLICY_RULES' || (Array.isArray(data?.ruleKeys) && data.ruleKeys.length))) {
          deliver(await actPolicy(text));
          return;
        }

        // Chuẩn hoá danh sách intent (mới: intents[]; cũ: intent đơn).
        const plan: { intent: string; month?: string; quota?: string }[] =
          Array.isArray(data?.intents) && data.intents.length
            ? data.intents
            : data?.intent
              ? [{ intent: data.intent, month: data.month, quota: data.quota }]
              : [];

        const reads = plan.filter((p) => p.intent && p.intent !== 'OUT_OF_SCOPE').slice(0, 4);
        if (reads.length === 0) {
          if (res.ok && plan.some((p) => p.intent === 'OUT_OF_SCOPE')) {
            // LLM có thể phân loại nhầm là ngoài phạm vi → thử tra quy chế trực tiếp trước khi từ chối.
            try {
              const pr = await fetch('/api/v1/assistant/policy', {
                method: 'POST',
                headers: authHeaders(),
                body: JSON.stringify({ text }),
              });
              const pj = await pr.json().catch(() => ({}));
              const pd = pj?.data;
              if (pr.ok && pd?.matched && typeof pd.answer === 'string' && pd.answer.trim()) {
                deliver({
                  text: pd.answer.trim(),
                  link: { href: '/attendance/policy-doc', label: 'Mở trang Quy chế' },
                  label: 'Quy chế',
                });
                return;
              }
            } catch {
              /* bỏ qua, hiện câu từ chối */
            }
            const msg =
              'Mình chỉ hỗ trợ việc nghỉ phép và tra cứu của công ty thôi (phép còn lại, WFH, đi muộn, hạn mức, quy chế, bảng công, lịch nhóm…). Bạn thử lại nhé.';
            push('assistant', msg);
            speak(msg);
            return;
          }
          // UNAVAILABLE / lỗi / không rõ → gợi ý mặc định
          push('assistant', HELP_SUGGESTION);
          return;
        }

        const replies: Reply[] = [];
        for (const item of reads) {
          const r = await collectRead(item.intent, { month: item.month, quota: item.quota, text });
          if (r) replies.push(r);
        }
        if (replies.length === 0) {
          push('assistant', HELP_SUGGESTION);
          return;
        }
        if (replies.length === 1) {
          deliver(replies[0]);
          return;
        }
        deliver(await composeReply(text, replies));
      } catch {
        push('assistant', HELP_SUGGESTION);
      } finally {
        setThinking(false);
      }
    },
    [actAgent, actLeave, actPolicy, collectRead, composeReply, deliver, push, speak],
  );

  // ── Hành động HÀNG LOẠT cho quản lý/HR (duyệt / từ chối toàn bộ hộp duyệt) ──
  const BULK_TYPE_LABELS: Record<string, string> = {
    LEAVE: 'Nghỉ phép',
    WFH: 'WFH',
    LATE_EARLY: 'Đi muộn/về sớm',
    ADJUST: 'Bổ sung chấm công',
  };

  /** Tải hộp duyệt và dựng THẺ XÁC NHẬN — chưa gọi API thay đổi nào. */
  const prepareBulk = useCallback(
    async (action: 'APPROVE' | 'REJECT', reason?: string) => {
      if (!canBulk) {
        const m = 'Chức năng duyệt/hủy hàng loạt chỉ dành cho quản lý hoặc HR.';
        push('assistant', m);
        speak(m);
        return;
      }
      setThinking(true);
      try {
        const res = await fetch('/api/v1/requests/inbox', { headers: authHeaders() });
        const j = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(j?.message || 'Không tải được hộp duyệt');
        const list: any[] = Array.isArray(j?.data) ? j.data : [];
        const pending = list.filter((r) => (r.status || '') === 'PENDING_APPROVAL');
        if (pending.length === 0) {
          const m = 'Hộp duyệt của bạn hiện không có đơn nào đang chờ.';
          push('assistant', m);
          speak(m);
          return;
        }
        const counts: Record<string, number> = {};
        for (const r of pending) counts[r.requestType || 'KHAC'] = (counts[r.requestType || 'KHAC'] || 0) + 1;
        const breakdown = Object.entries(counts).map(([k, v]) => ({ label: BULK_TYPE_LABELS[k] || k, count: v }));
        setBulkDraft({
          action,
          ids: pending.map((r) => String(r.id)),
          breakdown,
          reason: reason || 'Quản lý từ chối hàng loạt',
        });
        const verb = action === 'APPROVE' ? 'duyệt' : 'từ chối';
        push('assistant', `Mình thấy ${pending.length} đơn đang chờ trong hộp duyệt. Xác nhận ${verb} bên dưới nhé.`);
      } catch (e: any) {
        push('assistant', e?.message || 'Không tải được hộp duyệt.');
      } finally {
        setThinking(false);
      }
    },
    [canBulk, push, speak],
  );

  /** Chỉ chạy sau khi người dùng bấm Xác nhận trong thẻ. Xử lý từng đơn, báo kết quả. */
  const confirmBulk = useCallback(async () => {
    if (!bulkDraft || bulkBusy) return;
    if (bulkDraft.action === 'REJECT' && !bulkDraft.reason.trim()) {
      setSpeechError('Vui lòng nhập lý do từ chối.');
      return;
    }
    setBulkBusy(true);
    setSpeechError('');
    const verbPath = bulkDraft.action === 'APPROVE' ? 'approve' : 'reject';
    let ok = 0;
    const errors: string[] = [];
    for (const id of bulkDraft.ids) {
      try {
        const body =
          bulkDraft.action === 'APPROVE'
            ? { comment: 'Duyệt hàng loạt qua trợ lý' }
            : { comment: bulkDraft.reason.trim() };
        const res = await fetch(`/api/v1/requests/${id}/${verbPath}`, {
          method: 'POST',
          headers: authHeaders(),
          body: JSON.stringify(body),
        });
        if (res.ok) {
          ok += 1;
        } else {
          const j = await res.json().catch(() => ({}));
          if (errors.length < 3 && j?.message) errors.push(String(j.message));
        }
      } catch {
        /* đếm là lỗi */
      }
    }
    const total = bulkDraft.ids.length;
    const verb = bulkDraft.action === 'APPROVE' ? 'duyệt' : 'từ chối';
    let msg = `Đã ${verb} ${ok}/${total} đơn.`;
    if (ok < total) {
      const reason = Array.from(new Set(errors)).join('; ');
      msg += ` ${total - ok} đơn chưa xử lý được` + (reason ? `: ${reason}` : '.');
    }
    push('assistant', msg);
    speak(`Đã ${verb} ${ok} trên ${total} đơn.`);
    setBulkDraft(null);
    setBulkBusy(false);
  }, [bulkDraft, bulkBusy, push, speak]);

  /** Xem có đơn nào đang chờ duyệt: nhân viên → đơn của tôi; quản lý/HR → hộp duyệt. */
  const actPending = useCallback(
    async (scope?: 'MY' | 'INBOX'): Promise<Reply> => {
      const mode: 'MY' | 'INBOX' = scope === 'MY' || !canBulk ? 'MY' : 'INBOX';
      try {
        if (mode === 'INBOX') {
          const res = await fetch('/api/v1/requests/inbox', { headers: authHeaders() });
          const j = await res.json().catch(() => ({}));
          if (!res.ok) return { text: 'Mình chưa tải được hộp duyệt. Bạn thử lại sau nhé.' };
          const list: any[] = Array.isArray(j?.data) ? j.data : [];
          const pending = list.filter((r) => (r.status || '') === 'PENDING_APPROVAL');
          if (pending.length === 0) {
            return {
              text: 'Hộp duyệt của bạn hiện không có đơn nào đang chờ.',
              link: { href: '/attendance/approvals', label: 'Mở Duyệt đơn' },
              label: 'Chờ duyệt',
            };
          }
          const counts: Record<string, number> = {};
          for (const r of pending) counts[r.requestType || 'KHAC'] = (counts[r.requestType || 'KHAC'] || 0) + 1;
          const lines = Object.entries(counts).map(([k, v]) => `• ${BULK_TYPE_LABELS[k] || k}: ${v}`);
          return {
            text: `Hộp duyệt của bạn có ${pending.length} đơn đang chờ:\n${lines.join('\n')}\nBạn có thể nói “duyệt tất cả đơn” hoặc mở trang Duyệt đơn để xem chi tiết.`,
            link: { href: '/attendance/approvals', label: 'Mở Duyệt đơn' },
            label: 'Chờ duyệt',
          };
        }
        const res = await fetch('/api/v1/requests/my-requests?page=0&size=50&status=PENDING', {
          headers: authHeaders(),
        });
        const j = await res.json().catch(() => ({}));
        if (!res.ok) return { text: 'Mình chưa tải được đơn của bạn. Bạn thử lại sau nhé.' };
        const content: any[] = Array.isArray(j?.data?.content) ? j.data.content : [];
        const pending = content.filter((r) => (r.status || '') === 'PENDING_APPROVAL');
        if (pending.length === 0) {
          return {
            text: 'Bạn hiện không có đơn nào đang chờ duyệt.',
            link: { href: '/attendance/requests', label: 'Mở Đơn của tôi' },
            label: 'Chờ duyệt',
          };
        }
        const fmtItem = (r: any) => {
          const t = BULK_TYPE_LABELS[r.requestType] || r.requestType || 'Đơn';
          const s = r.workDate ? formatShortDate(r.workDate) : '';
          const e = r.endDate && r.endDate !== r.workDate ? `→${formatShortDate(r.endDate)}` : '';
          return `• ${t} — ${s}${e}`;
        };
        const shown = pending.slice(0, 5).map(fmtItem);
        const more = pending.length > 5 ? `\n… và ${pending.length - 5} đơn khác.` : '';
        return {
          text: `Bạn có ${pending.length} đơn đang chờ duyệt:\n${shown.join('\n')}${more}\nBạn có thể nhờ quản lý trực tiếp duyệt giúp.`,
          link: { href: '/attendance/requests', label: 'Mở Đơn của tôi' },
          label: 'Chờ duyệt',
        };
      } catch {
        return { text: 'Mình chưa tải được danh sách đơn chờ duyệt.' };
      }
    },
    [canBulk],
  );

  const runCommand = useCallback(
    async (text: string) => {
      const parsed = parseCommand(text);
      if (parsed.intent === 'BALANCE') {
        push('user', text);
        deliver(await actBalance());
      } else if (parsed.intent === 'NAME') {
        // Xưng danh DUY NHẤT khi được hỏi tên.
        push('user', text);
        const nameMsg = 'Mình là Tiểu Quyên, trợ lý của bạn.';
        push('assistant', nameMsg);
        speak(nameMsg);
      } else if (parsed.intent === 'CAPABILITIES') {
        push('user', text);
        actCapabilities();
      } else if (parsed.intent === 'BULK_APPROVE') {
        push('user', text);
        await prepareBulk('APPROVE');
      } else if (parsed.intent === 'BULK_REJECT') {
        push('user', text);
        await prepareBulk('REJECT', parsed.reason);
      } else if (parsed.intent === 'PENDING') {
        push('user', text);
        deliver(await actPending(parsed.scope));
      } else if (parsed.intent === 'LEAVE' && parsed.leave) {
        push('user', text);
        actLeave(parsed.leave);
      } else if (parsed.intent === 'WFH' && parsed.request) {
        push('user', text);
        actRequest(parsed.request);
      } else if (parsed.intent === 'LATE_EARLY' && parsed.request) {
        push('user', text);
        actRequest(parsed.request);
      } else if (parsed.intent === 'ADJUST' && parsed.request) {
        push('user', text);
        actRequest(parsed.request);
      } else if (parsed.intent === 'LEAVE_TYPES') {
        push('user', text);
        deliver(await actLeaveTypes());
      } else if (parsed.intent === 'POLICY') {
        push('user', text);
        deliver(await actPolicy(text));
      } else if (parsed.intent === 'MY_STATUS') {
        push('user', text);
        deliver(await actMyStatus());
      } else if (parsed.intent === 'MY_SHIFT') {
        push('user', text);
        deliver(await actMyShift());
      } else if (parsed.intent === 'MY_QUOTA') {
        push('user', text);
        deliver(await actQuota(parsed.quota ?? 'ALL', Boolean(parsed.remaining)));
      } else if (parsed.intent === 'MY_TIMESHEET') {
        push('user', text);
        deliver(await actMyTimesheet(parsed.month));
      } else if (parsed.intent === 'TEAM_SCHEDULE') {
        push('user', text);
        deliver(await actTeamSchedule(parsed.month));
      } else {
        push('user', text);
        await actLlmFallback(text);
      }
    },
    [
      actBalance,
      actLlmFallback,
      actLeave,
      actRequest,
      actCapabilities,
      prepareBulk,
      actPending,
      actLeaveTypes,
      actPolicy,
      actMyStatus,
      actMyShift,
      actQuota,
      actMyTimesheet,
      actTeamSchedule,
      deliver,
      push,
      speak,
    ],
  );

  // runCommand được gọi trong rec.onend (closure) → giữ tham chiếu mới nhất.
  useEffect(() => {
    runCommandRef.current = runCommand;
  }, [runCommand]);

  const submitDraft = useCallback(async () => {
    if (!draft || submitting) return;
    const reason = draft.reason.trim();
    if (!reason) {
      setSpeechError('Vui lòng nhập lý do nghỉ trước khi gửi.');
      return;
    }
    if (draftNeedsAttachment && draftFiles.length === 0) {
      setSpeechError('Loại nghỉ này cần giấy tờ — hãy chọn file (ảnh/PDF) bên dưới rồi gửi.');
      return;
    }
    setSpeechError('');
    setSubmitting(true);

    const duration = draft.halfDay
      ? `0.5 ngày — ${draft.halfDayPeriod === 'MORNING' ? 'buổi sáng' : 'buổi chiều'}`
      : `${workingDaysBetween(draft.startDate, draft.endDate)} ngày làm việc`;
    const payload = JSON.stringify({
      duration,
      unit: draft.halfDay ? 'HALF_DAY' : 'DAY',
      urgent: false,
      ...(draft.halfDay ? { half_day_period: draft.halfDayPeriod } : {}),
    });
    const baseBody = {
      type: 'LEAVE',
      leaveType: draft.leaveType,
      payload,
      workDate: draft.startDate,
      endDate: draft.endDate,
      reason,
      draft: false,
    };

    try {
      let res = await fetch('/api/v1/requests', {
        method: 'POST',
        headers: authHeaders(),
        body: JSON.stringify(baseBody),
      });
      let json = await res.json().catch(() => ({}));

      // Trùng ngày → hỏi người dùng có muốn thay đơn cũ không (giống RequestsPage).
      if (!res.ok && /trùng ngày/.test(json?.message || '')) {
        const ok = window.confirm(`${json.message}\n\nHủy đơn cũ và tạo đơn mới?`);
        if (ok) {
          res = await fetch('/api/v1/requests', {
            method: 'POST',
            headers: authHeaders(),
            body: JSON.stringify({ ...baseBody, replaceConflicts: true }),
          });
          json = await res.json().catch(() => ({}));
        } else {
          push('assistant', 'Đã giữ đơn cũ — đơn mới chưa được tạo.');
          setSubmitting(false);
          return;
        }
      }

      if (res.ok) {
        // Đơn đã tạo → tải giấy tờ đính kèm lên (cùng endpoint với trang Đơn).
        let uploadFailed = false;
        const createdId = json?.data?.id;
        if (createdId && draftFiles.length > 0) {
          for (const file of draftFiles) {
            try {
              const fd = new FormData();
              fd.append('file', file);
              const up = await fetch(`/api/v1/requests/${createdId}/attachments`, {
                method: 'POST',
                headers: authTokenOnly(),
                body: fd,
              });
              if (!up.ok) {
                uploadFailed = true;
                break;
              }
            } catch {
              uploadFailed = true;
              break;
            }
          }
        }
        const baseMsg = `Đã gửi đơn ${leaveTypeName(draft.leaveType)} cho ${formatVnDate(draft.startDate)} tới quản lý trực tiếp.`;
        const okMsg = uploadFailed
          ? `${baseMsg} Tuy nhiên tải giấy tờ thất bại — mở chi tiết đơn để đính kèm lại.`
          : baseMsg;
        push('assistant', okMsg);
        speak(okMsg);
        setDraft(null);
        setDraftFiles([]);
      } else {
        const errMsg = json?.message || 'Gửi đơn thất bại. Bạn thử lại nhé.';
        push('assistant', errMsg);
        setSpeechError(errMsg);
      }
    } catch {
      setSpeechError('Gửi đơn thất bại — kiểm tra kết nối.');
    } finally {
      setSubmitting(false);
    }
  }, [draft, draftNeedsAttachment, draftFiles, submitting, push, speak, leaveTypeName]);

  // Gửi đơn WFH / đi muộn / bổ sung công — payload khớp trang Đơn của tôi.
  const submitRequest = useCallback(async () => {
    if (!reqDraft || submitting) return;
    setSpeechError('');
    setSubmitting(true);
    const { type } = reqDraft;
    const halfDay = type === 'WFH' && reqDraft.halfDay;
    const days = workingDaysBetween(reqDraft.startDate, reqDraft.endDate);
    const duration =
      type === 'WFH'
        ? halfDay
          ? `0.5 ngày — WFH buổi ${reqDraft.halfDayPeriod === 'MORNING' ? 'sáng' : 'chiều'}`
          : `${days} ngày làm việc`
        : type === 'LATE_EARLY'
          ? `${reqDraft.kind === 'LATE' ? 'Đi muộn' : 'Về sớm'} ${reqDraft.minutes} phút (${reqDraft.time})`
          : `Bổ sung giờ ${reqDraft.kind === 'IN' ? 'vào' : 'ra'} (${reqDraft.time})`;
    const payloadObj: Record<string, unknown> = { duration, urgent: false };
    if (type === 'WFH') payloadObj.unit = halfDay ? 'HALF_DAY' : 'DAY';
    if (halfDay) payloadObj.half_day_period = reqDraft.halfDayPeriod;
    if (type === 'LATE_EARLY') {
      payloadObj.late_early = reqDraft.kind;
      payloadObj.time = reqDraft.time;
    }
    if (type === 'ADJUST') {
      payloadObj.adjust_kind = reqDraft.kind;
      payloadObj.time = reqDraft.time;
    }
    const baseBody: Record<string, unknown> = {
      type,
      payload: JSON.stringify(payloadObj),
      workDate: reqDraft.startDate,
      endDate: type === 'WFH' && !halfDay ? reqDraft.endDate : reqDraft.startDate,
      reason: reqDraft.reason.trim() || duration,
      draft: false,
    };
    if (type === 'LATE_EARLY') baseBody.minutes = reqDraft.minutes;

    try {
      let res = await fetch('/api/v1/requests', {
        method: 'POST',
        headers: authHeaders(),
        body: JSON.stringify(baseBody),
      });
      let json = await res.json().catch(() => ({}));
      if (!res.ok && /trùng ngày/.test(json?.message || '')) {
        const ok = window.confirm(`${json.message}\n\nHủy đơn cũ và tạo đơn mới?`);
        if (!ok) {
          push('assistant', 'Đã giữ đơn cũ — đơn mới chưa được tạo.');
          setSubmitting(false);
          return;
        }
        res = await fetch('/api/v1/requests', {
          method: 'POST',
          headers: authHeaders(),
          body: JSON.stringify({ ...baseBody, replaceConflicts: true }),
        });
        json = await res.json().catch(() => ({}));
      }
      if (res.ok) {
        const label =
          type === 'WFH'
            ? 'WFH'
            : type === 'LATE_EARLY'
              ? reqDraft.kind === 'LATE'
                ? 'đi muộn'
                : 'về sớm'
              : 'bổ sung chấm công';
        const okMsg = `Đã gửi đơn ${label} cho ${formatVnDate(reqDraft.startDate)} tới quản lý trực tiếp.`;
        push('assistant', okMsg);
        speak(okMsg);
        setReqDraft(null);
      } else {
        const errMsg = json?.message || 'Gửi đơn thất bại. Bạn thử lại nhé.';
        push('assistant', errMsg);
        setSpeechError(errMsg);
      }
    } catch {
      setSpeechError('Gửi đơn thất bại — kiểm tra kết nối.');
    } finally {
      setSubmitting(false);
    }
  }, [reqDraft, submitting, push, speak]);

  const handleSendInput = () => {
    const text = input.trim();
    if (!text) return;
    setInput('');
    runCommand(text);
  };

  const toggleOpen = (next: boolean) => {
    if (!next && listening) stopListening();
    setOpen(next);
    if (next && messages.length === 0) {
      push(
        'assistant',
        'Chào bạn! Giữ nút micro và nói, ví dụ: “phép còn lại”, “tạo đơn WFH ngày mai”, “nghỉ ốm ngày mai”, “bổ sung chấm công hôm qua”. Hỏi “bạn có thể làm gì” để xem hướng dẫn.',
      );
    }
  };

  // ── Render ───────────────────────────────────────────────────────────────

  // Ẩn hẳn trợ lý khi HR/Admin tắt tính năng thử nghiệm.
  if (!featureEnabled) return null;

  return (
    <>
      {/* Nút nổi */}
      {!open && (
        <button
          type="button"
          onClick={() => toggleOpen(true)}
          title="Trợ lý giọng nói"
          aria-label="Mở trợ lý giọng nói"
          className="fixed right-4 bottom-[calc(4.75rem+env(safe-area-inset-bottom,0px))] z-40 flex h-12 w-12 items-center justify-center rounded-full bg-accent text-on-accent shadow-lg transition hover:bg-accent-hover active:scale-95 lg:bottom-6"
        >
          <Sparkles className="h-5 w-5" />
        </button>
      )}

      {open && (
        <div
          className="fixed inset-0 z-50 flex items-end justify-center bg-black/40 backdrop-blur-xs sm:items-center"
          onClick={() => toggleOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Trợ lý ảo"
            onClick={(e) => e.stopPropagation()}
            className="flex max-h-[88vh] w-full flex-col overflow-hidden rounded-t-2xl border border-line bg-surface shadow-2xl sm:max-w-lg sm:rounded-2xl"
          >
            {/* Header */}
            <div className="flex items-center justify-between gap-2 border-b border-line bg-surface px-4 py-3">
              <div className="flex items-center gap-2.5">
                <span className="flex h-9 w-9 items-center justify-center rounded-full bg-accent-soft text-accent">
                  <Sparkles className="h-5 w-5" />
                </span>
                <div className="min-w-0">
                  <div className="font-display text-sm font-extrabold tracking-tight text-ink">Trợ lý ảo</div>
                  <div className="text-[11px] text-ink-muted">Tạo đơn · hỏi phép — chỉ điền sẵn, bạn xác nhận mới gửi</div>
                </div>
              </div>
              <div className="flex items-center gap-1">
                {ttsSupported && (
                  <button
                    type="button"
                    onClick={() => {
                      setSpeakEnabled((v) => !v);
                      if (speakEnabled) window.speechSynthesis?.cancel();
                    }}
                    title={speakEnabled ? 'Tắt đọc thành tiếng' : 'Bật đọc thành tiếng'}
                    className="rounded-lg p-2 text-ink-muted transition hover:bg-surface-secondary hover:text-ink"
                  >
                    {speakEnabled ? <Volume2 className="h-4 w-4" /> : <VolumeX className="h-4 w-4" />}
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => toggleOpen(false)}
                  title="Đóng"
                  className="rounded-lg p-2 text-ink-muted transition hover:bg-surface-secondary hover:text-ink"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
            </div>

            {/* Hội thoại */}
            <div role="log" aria-live="polite" aria-relevant="additions" className="flex-1 space-y-3 overflow-y-auto px-4 py-3">
              {messages.map((m) => (
                <div key={m.id} className={`flex ${m.role === 'user' ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[85%] whitespace-pre-line rounded-2xl px-3.5 py-2 text-[13px] leading-relaxed ${
                      m.role === 'user'
                        ? 'rounded-br-md bg-accent text-on-accent'
                        : 'rounded-bl-md border border-line bg-surface-secondary text-ink'
                    }`}
                  >
                    {m.text}
                    {m.link && (
                      <a
                        href={m.link.href}
                        onClick={() => setOpen(false)}
                        className="mt-1.5 inline-block text-[12px] font-semibold text-accent underline underline-offset-2"
                      >
                        {m.link.label} →
                      </a>
                    )}
                  </div>
                </div>
              ))}

              {/* Thẻ xác nhận hành động hàng loạt — chưa gọi API tới khi bấm Xác nhận */}
              {bulkDraft && (
                <div className="rounded-2xl border border-status-warn-line bg-status-warn-soft/50 p-3">
                  <div className="mb-2 flex items-center gap-1.5 text-[12px] font-semibold text-status-warn">
                    <AlertTriangle className="h-4 w-4" />
                    {bulkDraft.action === 'APPROVE' ? 'Xác nhận duyệt' : 'Xác nhận từ chối'} {bulkDraft.ids.length} đơn?
                  </div>
                  <ul className="mb-2 space-y-0.5 text-[12px] text-ink-secondary">
                    {bulkDraft.breakdown.map((b) => (
                      <li key={b.label}>
                        • {b.label}: {b.count}
                      </li>
                    ))}
                  </ul>
                  {bulkDraft.action === 'REJECT' && (
                    <label className="block text-[11px] text-ink-muted">
                      Lý do từ chối (gửi tới nhân viên)
                      <input
                        type="text"
                        value={bulkDraft.reason}
                        onChange={(e) => setBulkDraft((d) => (d ? { ...d, reason: e.target.value } : d))}
                        className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                      />
                    </label>
                  )}
                  <div className="mt-3 flex items-center gap-2">
                    <button
                      type="button"
                      onClick={confirmBulk}
                      disabled={bulkBusy || (bulkDraft.action === 'REJECT' && !bulkDraft.reason.trim())}
                      className={`inline-flex flex-1 items-center justify-center gap-1.5 rounded-lg px-3 py-2 text-[13px] font-semibold text-on-accent transition disabled:opacity-60 ${
                        bulkDraft.action === 'APPROVE' ? 'bg-accent hover:bg-accent-hover' : 'bg-status-danger hover:opacity-90'
                      }`}
                    >
                      {bulkBusy ? <Loader2 className="h-4 w-4 animate-spin" /> : <CheckCircle2 className="h-4 w-4" />}
                      {bulkBusy
                        ? 'Đang xử lý…'
                        : bulkDraft.action === 'APPROVE'
                          ? `Xác nhận duyệt ${bulkDraft.ids.length} đơn`
                          : `Xác nhận từ chối ${bulkDraft.ids.length} đơn`}
                    </button>
                    <button
                      type="button"
                      onClick={() => setBulkDraft(null)}
                      disabled={bulkBusy}
                      className="rounded-lg border border-line px-3 py-2 text-[13px] font-medium text-ink-secondary transition hover:bg-surface-secondary disabled:opacity-60"
                    >
                      Huỷ
                    </button>
                  </div>
                </div>
              )}

              {/* Form điền sẵn */}
              {draft && (
                <div className="rounded-2xl border border-accent-line bg-accent-soft/40 p-3">
                  <div className="mb-2 flex items-center gap-1.5 text-[12px] font-semibold text-accent">
                    <CalendarDays className="h-4 w-4" /> Đơn điền sẵn — kiểm tra rồi gửi
                  </div>
                  <div className="space-y-2">
                    <div className="grid grid-cols-2 gap-2">
                      <label className="col-span-1 block text-[11px] text-ink-muted">
                        Từ ngày
                        <input
                          type="date"
                          value={draft.startDate}
                          onChange={(e) => {
                            const v = e.target.value || toLocalIso(new Date());
                            setDraft((d) => (d ? { ...d, startDate: v, endDate: d.endDate < v ? v : d.endDate } : d));
                          }}
                          className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                        />
                      </label>
                      <label className="col-span-1 block text-[11px] text-ink-muted">
                        Đến ngày
                        <input
                          type="date"
                          value={draft.endDate}
                          min={draft.startDate}
                          disabled={draft.halfDay}
                          onChange={(e) => setDraft((d) => (d ? { ...d, endDate: e.target.value || d.startDate } : d))}
                          className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink disabled:opacity-60"
                        />
                      </label>
                    </div>

                    <label className="block text-[11px] text-ink-muted">
                      Loại nghỉ
                      <select
                        value={draft.leaveType}
                        onChange={(e) => setDraft((d) => (d ? { ...d, leaveType: e.target.value } : d))}
                        className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                      >
                        {leaveTypes.map((lt) => (
                          <option key={lt.code} value={lt.code}>{lt.name}</option>
                        ))}
                      </select>
                    </label>

                    <div className="flex items-center gap-3">
                      <label className="inline-flex items-center gap-1.5 text-[12px] text-ink-secondary">
                        <input
                          type="checkbox"
                          checked={draft.halfDay}
                          onChange={(e) => setDraft((d) => (d ? { ...d, halfDay: e.target.checked, endDate: e.target.checked ? d.startDate : d.endDate } : d))}
                        />
                        Nghỉ nửa ngày
                      </label>
                      {draft.halfDay && (
                        <select
                          value={draft.halfDayPeriod}
                          onChange={(e) => setDraft((d) => (d ? { ...d, halfDayPeriod: e.target.value as HalfDayPeriod } : d))}
                          className="rounded-lg border border-line bg-surface px-2 py-1 text-[12px] text-ink"
                        >
                          <option value="MORNING">Buổi sáng</option>
                          <option value="AFTERNOON">Buổi chiều</option>
                        </select>
                      )}
                    </div>

                    <label className="block text-[11px] text-ink-muted">
                      Lý do
                      <input
                        type="text"
                        value={draft.reason}
                        onChange={(e) => setDraft((d) => (d ? { ...d, reason: e.target.value } : d))}
                        className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                        placeholder="Việc cá nhân"
                      />
                    </label>
                  </div>

                  {draftNeedsAttachment && (
                    <div className="flex items-start gap-1.5 rounded-lg border border-status-warn-line bg-status-warn-soft px-2.5 py-2 text-[11.5px] text-status-warn">
                      <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                      <span>Loại nghỉ này cần giấy tờ đính kèm. Chọn ảnh/PDF bên dưới (≤ 10MB).</span>
                    </div>
                  )}

                  <label className="block text-[11px] text-ink-muted">
                    Giấy tờ đính kèm {draftNeedsAttachment ? '(bắt buộc)' : '(nếu có)'}
                    <input
                      type="file"
                      accept="image/*,application/pdf"
                      multiple
                      onChange={(e) => setDraftFiles(Array.from(e.target.files || []))}
                      className="mt-1 block w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[12px] text-ink"
                    />
                    {draftFiles.length > 0 && (
                      <span className="mt-1 block text-[11px] text-status-ok">
                        Đã chọn: {draftFiles.map((f) => f.name).join(', ')}
                      </span>
                    )}
                  </label>

                  <div className="mt-3 flex items-center gap-2">
                    <button
                      type="button"
                      onClick={submitDraft}
                      disabled={submitting || (draftNeedsAttachment && draftFiles.length === 0)}
                      className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-accent px-3 py-2 text-[13px] font-semibold text-on-accent transition hover:bg-accent-hover disabled:opacity-60"
                    >
                      {submitting ? <Loader2 className="h-4 w-4 animate-spin" /> : <CheckCircle2 className="h-4 w-4" />}
                      {submitting ? 'Đang gửi…' : 'Gửi đơn'}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setDraft(null);
                        setDraftFiles([]);
                      }}
                      disabled={submitting}
                      className="rounded-lg border border-line px-3 py-2 text-[13px] font-medium text-ink-secondary transition hover:bg-surface-secondary disabled:opacity-60"
                    >
                      Huỷ
                    </button>
                  </div>
                </div>
              )}

              {/* Đơn WFH / đi muộn / bổ sung công — điền sẵn */}
              {reqDraft && (
                <div className="rounded-2xl border border-accent-line bg-accent-soft/40 p-3">
                  <div className="mb-2 flex items-center gap-1.5 text-[12px] font-semibold text-accent">
                    <CalendarDays className="h-4 w-4" />
                    {reqDraft.type === 'WFH'
                      ? 'Đơn WFH điền sẵn'
                      : reqDraft.type === 'LATE_EARLY'
                        ? 'Đơn đi muộn/về sớm điền sẵn'
                        : 'Đơn bổ sung chấm công điền sẵn'}{' '}
                    — kiểm tra rồi gửi
                  </div>
                  <div className="space-y-2">
                    <div className="grid grid-cols-2 gap-2">
                      <label className="col-span-1 block text-[11px] text-ink-muted">
                        {reqDraft.type === 'WFH' ? 'Từ ngày' : 'Ngày'}
                        <input
                          type="date"
                          value={reqDraft.startDate}
                          onChange={(e) => {
                            const v = e.target.value || toLocalIso(new Date());
                            setReqDraft((d) => (d ? { ...d, startDate: v, endDate: d.endDate < v ? v : d.endDate } : d));
                          }}
                          className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                        />
                      </label>
                      {reqDraft.type === 'WFH' && !reqDraft.halfDay && (
                        <label className="col-span-1 block text-[11px] text-ink-muted">
                          Đến ngày
                          <input
                            type="date"
                            min={reqDraft.startDate}
                            value={reqDraft.endDate}
                            onChange={(e) => setReqDraft((d) => (d ? { ...d, endDate: e.target.value || d.startDate } : d))}
                            className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                          />
                        </label>
                      )}
                    </div>

                    {reqDraft.type === 'WFH' && (
                      <div className="flex items-center gap-3">
                        <label className="inline-flex items-center gap-1.5 text-[12px] text-ink-secondary">
                          <input
                            type="checkbox"
                            checked={reqDraft.halfDay}
                            onChange={(e) =>
                              setReqDraft((d) =>
                                d ? { ...d, halfDay: e.target.checked, endDate: e.target.checked ? d.startDate : d.endDate } : d,
                              )
                            }
                          />
                          Nghỉ nửa ngày
                        </label>
                        {reqDraft.halfDay && (
                          <select
                            value={reqDraft.halfDayPeriod}
                            onChange={(e) => setReqDraft((d) => (d ? { ...d, halfDayPeriod: e.target.value as HalfDayPeriod } : d))}
                            className="rounded-lg border border-line bg-surface px-2 py-1 text-[12px] text-ink"
                          >
                            <option value="MORNING">Buổi sáng</option>
                            <option value="AFTERNOON">Buổi chiều</option>
                          </select>
                        )}
                      </div>
                    )}

                    {reqDraft.type === 'LATE_EARLY' && (
                      <div className="grid grid-cols-3 gap-2">
                        <label className="block text-[11px] text-ink-muted">
                          Loại
                          <select
                            value={reqDraft.kind}
                            onChange={(e) =>
                              setReqDraft((d) => (d ? { ...d, kind: e.target.value as 'LATE' | 'EARLY' } : d))
                            }
                            className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                          >
                            <option value="LATE">Đi muộn</option>
                            <option value="EARLY">Về sớm</option>
                          </select>
                        </label>
                        <label className="block text-[11px] text-ink-muted">
                          Giờ
                          <input
                            type="time"
                            value={reqDraft.time}
                            onChange={(e) => setReqDraft((d) => (d ? { ...d, time: e.target.value } : d))}
                            className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                          />
                        </label>
                        <label className="block text-[11px] text-ink-muted">
                          Số phút
                          <input
                            type="number"
                            min={1}
                            max={480}
                            value={reqDraft.minutes}
                            onChange={(e) =>
                              setReqDraft((d) => (d ? { ...d, minutes: Math.max(1, Number(e.target.value) || 1) } : d))
                            }
                            className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                          />
                        </label>
                      </div>
                    )}

                    {reqDraft.type === 'ADJUST' && (
                      <div className="grid grid-cols-2 gap-2">
                        <label className="block text-[11px] text-ink-muted">
                          Bổ sung giờ
                          <select
                            value={reqDraft.kind}
                            onChange={(e) => setReqDraft((d) => (d ? { ...d, kind: e.target.value as 'IN' | 'OUT' } : d))}
                            className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                          >
                            <option value="OUT">Ra</option>
                            <option value="IN">Vào</option>
                          </select>
                        </label>
                        <label className="block text-[11px] text-ink-muted">
                          Giờ
                          <input
                            type="time"
                            value={reqDraft.time}
                            onChange={(e) => setReqDraft((d) => (d ? { ...d, time: e.target.value } : d))}
                            className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                          />
                        </label>
                      </div>
                    )}

                    <label className="block text-[11px] text-ink-muted">
                      Lý do
                      <input
                        type="text"
                        value={reqDraft.reason}
                        onChange={(e) => setReqDraft((d) => (d ? { ...d, reason: e.target.value } : d))}
                        className="mt-1 w-full rounded-lg border border-line bg-surface px-2 py-1.5 text-[13px] text-ink"
                      />
                    </label>
                  </div>

                  <div className="mt-3 flex items-center gap-2">
                    <button
                      type="button"
                      onClick={submitRequest}
                      disabled={submitting}
                      className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-accent px-3 py-2 text-[13px] font-semibold text-on-accent transition hover:bg-accent-hover disabled:opacity-60"
                    >
                      {submitting ? <Loader2 className="h-4 w-4 animate-spin" /> : <CheckCircle2 className="h-4 w-4" />}
                      {submitting ? 'Đang gửi…' : 'Gửi đơn'}
                    </button>
                    <button
                      type="button"
                      onClick={() => setReqDraft(null)}
                      disabled={submitting}
                      className="rounded-lg border border-line px-3 py-2 text-[13px] font-medium text-ink-secondary transition hover:bg-surface-secondary disabled:opacity-60"
                    >
                      Huỷ
                    </button>
                  </div>
                </div>
              )}

              {speechError && (
                <div className="flex items-start gap-1.5 rounded-xl border border-status-warn-line bg-status-warn-soft px-3 py-2 text-[12px] text-status-warn">
                  <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                  <span>{speechError}</span>
                </div>
              )}

              <div ref={endRef} />
            </div>

            {/* Gợi ý nhanh */}
            <div className="flex flex-wrap gap-1.5 border-t border-line px-4 pt-2.5">
              {[
                { label: 'Hướng dẫn', cmd: 'bạn có thể làm gì' },
                { label: 'Phép còn lại', cmd: 'phép còn lại bao nhiêu' },
                { label: 'WFH tuần này', cmd: 'wfh tuần này mấy ngày' },
                { label: 'Đi muộn tháng này', cmd: 'tháng này đi muộn mấy lần' },
                { label: 'Tạo đơn WFH', cmd: 'tạo đơn wfh ngày mai' },
                { label: 'Bổ sung công', cmd: 'bổ sung chấm công hôm qua' },
                { label: 'Đơn chờ duyệt', cmd: 'có đơn nào đang chờ duyệt không' },
                { label: 'Nghỉ ốm ngày mai', cmd: 'tạo đơn nghỉ ốm ngày mai' },
                ...(canBulk
                  ? [
                      { label: 'Duyệt tất cả', cmd: 'duyệt tất cả đơn đang chờ' },
                      { label: 'Từ chối tất cả', cmd: 'hủy tất cả đơn đang chờ' },
                    ]
                  : []),
              ].map((c) => (
                <button
                  key={c.label}
                  type="button"
                  onClick={() => runCommand(c.cmd)}
                  disabled={listening || submitting}
                  className="rounded-full border border-line bg-surface px-2.5 py-1 text-[11.5px] font-medium text-ink-secondary transition hover:border-accent-line hover:text-accent disabled:opacity-50"
                >
                  {c.label}
                </button>
              ))}
            </div>

            {/* Ô nhập + micro */}
            <div className="flex items-center gap-2 px-4 pb-[calc(0.75rem+env(safe-area-inset-bottom,0px))] pt-2.5">
              <input
                type="text"
                aria-label="Nhập lệnh cho trợ lý ảo"
                value={input}
                onChange={(e) => setInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    e.preventDefault();
                    handleSendInput();
                  }
                }}
                placeholder={listening ? 'Đang nghe…' : 'Gõ lệnh, vd: phép còn lại'}
                className="min-w-0 flex-1 rounded-xl border border-line bg-surface px-3 py-2 text-[13px] text-ink placeholder:text-ink-muted focus:border-line-focus focus:outline-none"
              />
              <button
                type="button"
                onClick={handleSendInput}
                disabled={!input.trim() || listening}
                title="Gửi lệnh"
                className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-line text-ink-secondary transition hover:bg-surface-secondary disabled:opacity-40"
              >
                <Send className="h-4 w-4" />
              </button>
              <button
                type="button"
                onPointerDown={(e) => {
                  e.preventDefault();
                  // Giữ con trỏ trên nút: ngón tay/kéo chuột lệch vẫn nhận đúng pointerup
                  // → không bị kẹt "đang nghe" khi panel co giãn/scroll.
                  try {
                    e.currentTarget.setPointerCapture(e.pointerId);
                  } catch {
                    /* trình duyệt cũ: bỏ qua */
                  }
                  startListening();
                }}
                onPointerUp={(e) => {
                  e.preventDefault();
                  stopListening();
                }}
                onPointerCancel={() => stopListening()}
                onLostPointerCapture={() => stopListening()}
                onContextMenu={(e) => e.preventDefault()}
                disabled={submitting}
                title={speechSupported ? 'Giữ để nói, thả để gửi' : 'Thiết bị chưa hỗ trợ micro'}
                style={{ touchAction: 'none' }}
                className={`relative flex h-10 w-10 shrink-0 select-none items-center justify-center rounded-full transition active:scale-95 disabled:opacity-40 ${
                  listening ? 'bg-status-danger text-on-danger' : 'bg-accent text-on-accent hover:bg-accent-hover'
                }`}
              >
                {listening && <span className="absolute inset-0 animate-ping rounded-full bg-status-danger/40" />}
                <Mic className="h-4 w-4" />
              </button>
            </div>
            {/* Dòng trạng thái LUÔN có chiều cao cố định → bấm mic không làm panel nhảy. */}
            <div className="min-h-[1.1rem] px-4 pb-2 text-center text-[11px] text-ink-muted">
              <span className="block truncate">
                {listening
                  ? interim
                    ? `“${interim}” — thả nút để gửi`
                    : 'Đang nghe — giữ nút và nói, thả ra để gửi'
                  : thinking
                    ? 'Đang xử lý…'
                    : ' '}
              </span>
            </div>
            {!speechSupported && (
              <div className="px-4 pb-2 text-center text-[11px] text-ink-muted">
                Trình duyệt chưa hỗ trợ giọng nói — bạn gõ lệnh hoặc bấm gợi ý bên trên.
              </div>
            )}
          </div>
        </div>
      )}
    </>
  );
};

export default AssistantSheet;
