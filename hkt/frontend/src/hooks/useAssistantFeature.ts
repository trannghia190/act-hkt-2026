import { useEffect, useState } from 'react';

/**
 * Cờ tính năng "Trợ lý ảo" (thử nghiệm) do HR/Admin bật/tắt.
 *
 * - Fail-closed: chưa biết trạng thái thì coi như TẮT.
 * - Dùng chung cache + sự kiện trong tab để mọi nơi (Sidebar, AssistantSheet,
 *   trang Cấu hình hệ thống) đồng bộ ngay khi HR gạt công tắc, không cần tải lại.
 */
const EVENT = 'assistant-feature-changed';
let cached: boolean | null = null;

/** Gọi sau khi lưu trạng thái mới để phát sự kiện cho các nơi đang dùng hook. */
export function setAssistantFeatureCache(enabled: boolean): void {
  cached = enabled;
  window.dispatchEvent(new Event(EVENT));
}

export function useAssistantFeature(accessToken?: string): boolean {
  const [enabled, setEnabled] = useState<boolean>(cached ?? false);

  useEffect(() => {
    let alive = true;
    const load = () => {
      if (!accessToken) {
        setEnabled(false);
        return;
      }
      fetch('/api/v1/assistant/features', {
        headers: { Authorization: `Bearer ${accessToken}` },
      })
        .then((r) => (r.ok ? r.json() : null))
        .then((j) => {
          if (!alive) return;
          const value = Boolean(j?.data?.enabled);
          cached = value;
          setEnabled(value);
        })
        .catch(() => undefined);
    };

    load();
    const onChanged = () => {
      if (cached !== null) setEnabled(cached);
    };
    window.addEventListener(EVENT, onChanged);
    return () => {
      alive = false;
      window.removeEventListener(EVENT, onChanged);
    };
  }, [accessToken]);

  return enabled;
}
