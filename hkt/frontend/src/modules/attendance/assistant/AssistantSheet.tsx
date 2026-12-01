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
import type { HalfDayPeriod, ParsedLeave } from './intent';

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

interface DraftLeave {
  startDate: string;
  endDate: string;
  leaveType: string;
  halfDay: boolean;
  halfDayPeriod: HalfDayPeriod;
  reason: string;
}

const authHeaders = (): Record<string, string> => {
  try {
    const u = JSON.parse(localStorage.getItem('pulse_auth_user') || '{}');
    return u?.accessToken
      ? { Authorization: `Bearer ${u.accessToken}`, 'Content-Type': 'application/json' }
      : { 'Content-Type': 'application/json' };
  } catch {
    return { 'Content-Type': 'application/json' };
  }
};

const FALLBACK_LEAVE_TYPES = [
  { code: 'AL', name: 'Phép năm' },
  { code: 'S', name: 'Nghỉ ốm' },
  { code: 'CL', name: 'Việc riêng' },
  { code: 'ML', name: 'Thai sản nữ (hưởng BHXH)' },
  { code: 'NL', name: 'Nghỉ lễ, tết' },
];

const WEEKDAY = ['Chủ nhật', 'Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy'];

const formatVnDate = (iso: string): string => {
  const d = new Date(iso + 'T00:00:00');
  if (isNaN(d.getTime())) return iso;
  return `${WEEKDAY[d.getDay()]}, ${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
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
  const [submitting, setSubmitting] = useState(false);
  const [thinking, setThinking] = useState(false);
  const [leaveTypes, setLeaveTypes] = useState<{ code: string; name: string }[]>(FALLBACK_LEAVE_TYPES);
  const [speakEnabled, setSpeakEnabled] = useState(true);

  const idRef = useRef(0);
  const recRef = useRef<SpeechRecognition | null>(null);
  const finalTextRef = useRef('');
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

  const leaveTypeName = useCallback(
    (code: string) => leaveTypes.find((t) => t.code === code)?.name || FALLBACK_LEAVE_TYPES.find((t) => t.code === code)?.name || code,
    [leaveTypes],
  );

  // Nạp loại nghỉ một lần khi mở lần đầu (để tên loại hiển thị đúng như cấu hình).
  useEffect(() => {
    if (!open || typesLoadedRef.current) return;
    typesLoadedRef.current = true;
    fetch('/api/v1/leave-types', { headers: authHeaders() })
      .then((r) => r.json())
      .then((j) => {
        if (Array.isArray(j?.data) && j.data.length > 0) {
          setLeaveTypes(j.data.map((lt: any) => ({ code: lt.code, name: lt.name })));
        }
      })
      .catch(() => undefined);
  }, [open]);

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [messages, draft, interim, open]);

  const stopListening = useCallback(() => {
    try {
      recRef.current?.stop();
    } catch {
      /* ignore */
    }
  }, []);

  const startListening = useCallback(() => {
    setSpeechError('');
    const Ctor = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Ctor) {
      setSpeechError('Trình duyệt này chưa hỗ trợ nhận giọng nói. Bạn gõ lệnh bên dưới nhé.');
      return;
    }
    if (listening) return;

    finalTextRef.current = '';
    handledRef.current = false;
    setInterim('');

    const rec = new Ctor();
    rec.lang = 'vi-VN';
    rec.interimResults = true;
    rec.continuous = false;
    rec.maxAlternatives = 1;

    rec.onresult = (event: SpeechRecognitionEvent) => {
      let interimStr = '';
      for (let i = event.resultIndex; i < event.results.length; i += 1) {
        const res = event.results[i];
        const txt = res[0]?.transcript ?? '';
        if (res.isFinal) finalTextRef.current += txt;
        else interimStr += txt;
      }
      setInterim(interimStr);
    };
    rec.onerror = (event: SpeechRecognitionErrorEvent) => {
      const msg = speakErrorMap[event.error];
      if (msg) setSpeechError(msg);
      setListening(false);
    };
    rec.onend = () => {
      setListening(false);
      setInterim('');
      const txt = finalTextRef.current.trim();
      if (txt && !handledRef.current) {
        handledRef.current = true;
        runCommandRef.current?.(txt);
      }
    };

    recRef.current = rec;
    try {
      rec.start();
      setListening(true);
    } catch {
      setListening(false);
      setSpeechError('Không khởi động được micro. Thử lại hoặc gõ lệnh.');
    }
  }, [listening]);

  // ── Hành động theo intent ────────────────────────────────────────────────

  const actBalance = useCallback(async () => {
    try {
      const res = await fetch('/api/v1/leaves/my-balance', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      if (!res.ok || !j?.data) {
        push('assistant', 'Mình chưa lấy được số phép. Bạn thử lại sau nhé.');
        return;
      }
      const b = j.data;
      const remaining = Number(b.remaining ?? 0);
      const available = Number(b.availableForLeave ?? b.remaining ?? 0);
      const pending = Number(b.pendingLeaveDays ?? 0);
      let text = `Bạn còn ${remaining} ngày phép năm`;
      if (available !== remaining) text += ` (khả dụng để gửi đơn: ${available} ngày)`;
      if (pending > 0) text += `, đang chờ duyệt ${pending} ngày`;
      text += '.';
      push('assistant', text);
      speak(text);
    } catch {
      push('assistant', 'Mình chưa lấy được số phép — kiểm tra kết nối giúp mình nhé.');
    }
  }, [push, speak]);

  const actLeave = useCallback(
    (leave: ParsedLeave) => {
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

  // ── Tra cứu (read-only, dữ liệu từ endpoint có sẵn + phân quyền) ──────────────

  const actLeaveTypes = useCallback(async () => {
    try {
      const res = await fetch('/api/v1/leave-types', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const list: any[] = Array.isArray(j?.data) ? j.data : [];
      if (!res.ok || list.length === 0) {
        push('assistant', 'Mình chưa lấy được danh mục loại nghỉ. Bạn xem trang Quy chế nhé.', {
          href: '/attendance/policy-doc',
          label: 'Mở trang Quy chế',
        });
        return;
      }
      const lines = list.map((lt) => {
        const days = num(lt.defaultDays) > 0 ? ` — ${num(lt.defaultDays)} ngày/năm` : '';
        const attach = lt.requiresAttachment ? ' — cần giấy tờ' : '';
        return `• ${lt.name} (${lt.code})${days}${attach}`;
      });
      const msg = `Công ty có các loại nghỉ:\n${lines.join('\n')}`;
      push('assistant', msg, { href: '/attendance/policy-doc', label: 'Xem quy chế chi tiết' });
      speak('Công ty có các loại nghỉ sau. Chi tiết bạn xem trong trang Quy chế nhé.');
    } catch {
      push('assistant', 'Mình chưa lấy được danh mục loại nghỉ.');
    }
  }, [push, speak]);

  const actPolicy = useCallback(
    async (text: string) => {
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
          const msg = `${d.question}\n${d.answer}`;
          push('assistant', msg, { href: '/attendance/policy-doc', label: 'Mở trang Quy chế' });
          speak(`${d.question} ${d.answer}`);
          return;
        }
        const msg =
          'Mình không tìm thấy quy định này trong quy chế công ty. Bạn xem trang Quy chế hoặc liên hệ HR nhé.';
        push('assistant', msg, { href: '/attendance/policy-doc', label: 'Mở trang Quy chế' });
        speak(msg);
      } catch {
        push('assistant', 'Mình chưa tra được quy chế — kiểm tra kết nối giúp mình nhé.');
      } finally {
        setThinking(false);
      }
    },
    [push, speak],
  );

  const actMyStatus = useCallback(async () => {
    try {
      const res = await fetch('/api/v1/attendance/today-status', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const t = j?.data?.today;
      if (!res.ok || !t) {
        push('assistant', 'Mình chưa lấy được trạng thái chấm công.');
        return;
      }
      let msg: string;
      if (!t.hasCheckedIn) {
        msg = 'Hôm nay bạn chưa chấm công vào. Nhớ chấm công khi tới văn phòng nhé.';
      } else if (!t.hasCheckedOut) {
        msg = `Hôm nay bạn đã chấm công vào lúc ${fmtTime(t.checkInAt)}, chưa chấm công ra.`;
      } else {
        msg = `Hôm nay bạn đã chấm công vào lúc ${fmtTime(t.checkInAt)} và ra lúc ${fmtTime(t.checkOutAt)}.`;
      }
      push('assistant', msg, { href: '/attendance/checkin', label: 'Mở Chấm công' });
      speak(msg);
    } catch {
      push('assistant', 'Mình chưa lấy được trạng thái chấm công.');
    }
  }, [push, speak]);

  const actMyShift = useCallback(async () => {
    try {
      const res = await fetch('/api/v1/attendance/my-shift', { headers: authHeaders() });
      const j = await res.json().catch(() => ({}));
      const d = j?.data;
      if (!res.ok || !d || !d.name) {
        push('assistant', 'Bạn chưa được gán ca làm việc. Liên hệ HR để được cấu hình ca nhé.', {
          href: '/attendance/checkin',
          label: 'Mở Chấm công',
        });
        return;
      }
      const hours = num(d.requiredWorkHours) > 0 ? `, ${num(d.requiredWorkHours)} giờ/ngày` : '';
      const msg = `Ca của bạn: ${d.name} — vào ${d.checkInStart}–${d.checkInEnd}, tan ${d.checkOutStart}–${d.checkOutEnd}${hours}.`;
      push('assistant', msg, { href: '/attendance/checkin', label: 'Mở Chấm công' });
      speak(msg);
    } catch {
      push('assistant', 'Mình chưa lấy được ca làm của bạn.');
    }
  }, [push, speak]);

  const actMyTimesheet = useCallback(
    async (month?: string) => {
      try {
        const q = month ? `?month=${encodeURIComponent(month)}` : '';
        const res = await fetch(`/api/v1/attendance/my-timesheet${q}`, { headers: authHeaders() });
        const j = await res.json().catch(() => ({}));
        const d = j?.data;
        if (!res.ok || !d) {
          push('assistant', 'Mình chưa lấy được bảng công.');
          return;
        }
        const m = d.month || month || 'tháng này';
        let msg = `Bảng công ${m}: đi làm ${num(d.actualDays)} ngày`;
        if (num(d.wfhDays) > 0) msg += `, WFH ${num(d.wfhDays)} ngày`;
        if (num(d.leaveDays) > 0) msg += `, nghỉ phép ${num(d.leaveDays)} ngày`;
        if (num(d.lateCount) > 0) msg += `, đi muộn ${num(d.lateCount)} lần`;
        msg += `, còn ${num(d.remainingLeave)} ngày phép.`;
        const href = month ? `/attendance/my-timesheet?month=${encodeURIComponent(month)}` : '/attendance/my-timesheet';
        push('assistant', msg, { href, label: 'Mở Bảng công' });
        speak(msg);
      } catch {
        push('assistant', 'Mình chưa lấy được bảng công.');
      }
    },
    [push, speak],
  );

  const actTeamSchedule = useCallback(
    async (month?: string) => {
      try {
        const q = month ? `?month=${encodeURIComponent(month)}` : '';
        const res = await fetch(`/api/v1/attendance/team-schedule${q}`, { headers: authHeaders() });
        const j = await res.json().catch(() => ({}));
        const d = j?.data;
        if (!res.ok || !d) {
          push('assistant', 'Mình chưa lấy được lịch nhóm. Có thể bạn chưa có quyền xem.', {
            href: '/attendance/team-schedule',
            label: 'Mở Lịch nhóm',
          });
          return;
        }
        let msg = `Lịch nhóm ${d.month || ''} (${d.scope || 'nhóm của bạn'}, ${num(d.teamSize)} người).`;
        const conflicts: any[] = Array.isArray(d.conflicts) ? d.conflicts : [];
        if (conflicts.length > 0) {
          const dates = conflicts.slice(0, 5).map((c) => c.date).join(', ');
          msg += ` Cần chú ý các ngày vắng nhiều: ${dates}.`;
        } else {
          msg += ' Chưa có cảnh báo vắng nhiều.';
        }
        push('assistant', msg, { href: '/attendance/team-schedule', label: 'Mở Lịch nhóm' });
        speak(msg);
      } catch {
        push('assistant', 'Mình chưa lấy được lịch nhóm.');
      }
    },
    [push, speak],
  );

  // Rule không nhận ra → hỏi backend (fallback LLM, schema chặt). LLM chỉ trả intent,
  // không trả văn bản tự do; ngoài phạm vi thì hiện câu TỪ CHỐI soạn sẵn.
  const actLlmFallback = useCallback(
    async (text: string) => {
      const HELP_SUGGESTION =
        'Mình chưa hiểu ý này. Bạn thử: “phép còn lại”, “nghỉ phép hôm nay”, “bảng công tháng này”, “quy định nghỉ phép”, “lịch nhóm” — hoặc bấm gợi ý bên dưới.';
      setThinking(true);
      try {
        const res = await fetch('/api/v1/assistant/parse-intent', {
          method: 'POST',
          headers: authHeaders(),
          body: JSON.stringify({ text }),
        });
        const json = await res.json().catch(() => ({}));
        const data = json?.data;
        if (res.ok && data?.intent === 'BALANCE') {
          await actBalance();
          return;
        }
        if (res.ok && data?.intent === 'LEAVE' && data.leave) {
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
        if (res.ok && data?.intent) {
          switch (data.intent) {
            case 'LEAVE_TYPES':
              await actLeaveTypes();
              return;
            case 'POLICY':
              await actPolicy(text);
              return;
            case 'MY_STATUS':
              await actMyStatus();
              return;
            case 'MY_SHIFT':
              await actMyShift();
              return;
            case 'MY_TIMESHEET':
              await actMyTimesheet(data.month);
              return;
            case 'TEAM_SCHEDULE':
              await actTeamSchedule(data.month);
              return;
          }
        }
        if (res.ok && data?.intent === 'OUT_OF_SCOPE') {
          const msg =
            'Mình chỉ hỗ trợ việc nghỉ phép và tra cứu của công ty thôi (phép còn lại, loại nghỉ, quy chế, bảng công, lịch nhóm…). Bạn thử lại nhé.';
          push('assistant', msg);
          speak(msg);
          return;
        }
        // UNAVAILABLE / lỗi / không rõ → gợi ý mặc định
        push('assistant', HELP_SUGGESTION);
      } catch {
        push('assistant', HELP_SUGGESTION);
      } finally {
        setThinking(false);
      }
    },
    [actBalance, actLeave, actLeaveTypes, actPolicy, actMyStatus, actMyShift, actMyTimesheet, actTeamSchedule, push, speak],
  );

  const runCommand = useCallback(
    (text: string) => {
      const parsed = parseCommand(text);
      if (parsed.intent === 'BALANCE') {
        push('user', text);
        void actBalance();
      } else if (parsed.intent === 'NAME') {
        // Xưng danh DUY NHẤT khi được hỏi tên.
        push('user', text);
        const nameMsg = 'Mình là Tiểu Quyên, trợ lý của bạn.';
        push('assistant', nameMsg);
        speak(nameMsg);
      } else if (parsed.intent === 'LEAVE' && parsed.leave) {
        push('user', text);
        actLeave(parsed.leave);
      } else if (parsed.intent === 'LEAVE_TYPES') {
        push('user', text);
        void actLeaveTypes();
      } else if (parsed.intent === 'POLICY') {
        push('user', text);
        void actPolicy(text);
      } else if (parsed.intent === 'MY_STATUS') {
        push('user', text);
        void actMyStatus();
      } else if (parsed.intent === 'MY_SHIFT') {
        push('user', text);
        void actMyShift();
      } else if (parsed.intent === 'MY_TIMESHEET') {
        push('user', text);
        void actMyTimesheet(parsed.month);
      } else if (parsed.intent === 'TEAM_SCHEDULE') {
        push('user', text);
        void actTeamSchedule(parsed.month);
      } else {
        push('user', text);
        void actLlmFallback(text);
      }
    },
    [
      actBalance,
      actLlmFallback,
      actLeave,
      actLeaveTypes,
      actPolicy,
      actMyStatus,
      actMyShift,
      actMyTimesheet,
      actTeamSchedule,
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
        const okMsg = `Đã gửi đơn ${leaveTypeName(draft.leaveType)} cho ${formatVnDate(draft.startDate)} tới quản lý trực tiếp.`;
        push('assistant', okMsg);
        speak(okMsg);
        setDraft(null);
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
  }, [draft, submitting, push, speak, leaveTypeName]);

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
        'Chào bạn! Giữ nút micro và nói, ví dụ: “phép còn lại”, “nghỉ phép hôm nay”, “nghỉ ốm ngày mai”.',
      );
    }
  };

  // ── Render ───────────────────────────────────────────────────────────────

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
            <div className="flex-1 space-y-3 overflow-y-auto px-4 py-3">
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

                  <div className="mt-3 flex items-center gap-2">
                    <button
                      type="button"
                      onClick={submitDraft}
                      disabled={submitting}
                      className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-accent px-3 py-2 text-[13px] font-semibold text-on-accent transition hover:bg-accent-hover disabled:opacity-60"
                    >
                      {submitting ? <Loader2 className="h-4 w-4 animate-spin" /> : <CheckCircle2 className="h-4 w-4" />}
                      {submitting ? 'Đang gửi…' : 'Gửi đơn'}
                    </button>
                    <button
                      type="button"
                      onClick={() => setDraft(null)}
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
                { label: 'Phép còn lại', cmd: 'phép còn lại bao nhiêu' },
                { label: 'Nghỉ phép hôm nay', cmd: 'tạo đơn nghỉ phép hôm nay' },
                { label: 'Nghỉ ốm ngày mai', cmd: 'tạo đơn nghỉ ốm ngày mai' },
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
                  startListening();
                }}
                onPointerUp={(e) => {
                  e.preventDefault();
                  stopListening();
                }}
                onPointerLeave={() => {
                  if (listening) stopListening();
                }}
                onContextMenu={(e) => e.preventDefault()}
                disabled={submitting}
                title={speechSupported ? 'Giữ để nói' : 'Thiết bị chưa hỗ trợ micro'}
                style={{ touchAction: 'none' }}
                className={`relative flex h-10 w-10 shrink-0 select-none items-center justify-center rounded-full transition active:scale-95 disabled:opacity-40 ${
                  listening ? 'bg-status-danger text-on-danger' : 'bg-accent text-on-accent hover:bg-accent-hover'
                }`}
              >
                {listening && <span className="absolute inset-0 animate-ping rounded-full bg-status-danger/40" />}
                <Mic className="h-4 w-4" />
              </button>
            </div>
            {listening && (
              <div className="px-4 pb-2 text-center text-[11px] text-ink-muted">
                {interim ? `“${interim}”` : 'Đang nghe — thả nút để gửi lệnh'}
              </div>
            )}
            {thinking && !listening && (
              <div className="px-4 pb-2 text-center text-[11px] text-ink-muted">Đang xử lý…</div>
            )}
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
