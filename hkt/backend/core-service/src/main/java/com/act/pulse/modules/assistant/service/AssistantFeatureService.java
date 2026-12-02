package com.act.pulse.modules.assistant.service;

import com.act.pulse.common.entity.SystemConfig;
import com.act.pulse.common.repository.SystemConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cờ bật/tắt trợ lý ảo (tính năng thử nghiệm) cho toàn hệ thống.
 *
 * <p>HR/Admin bật/tắt trên UI → lưu ở {@code system_configs} key {@value #KEY_ENABLED}.
 * Precedence: DB &gt; env. Mặc định TẮT khi chưa cấu hình (fail-closed).</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssistantFeatureService {

    public static final String KEY_ENABLED = "ASSISTANT_ENABLED";
    public static final boolean DEFAULT_ENABLED = false;

    private final SystemConfigRepository repo;

    @Value("${ASSISTANT_ENABLED:false}")
    private boolean envEnabled;

    public boolean isEnabled() {
        String dbValue = repo.findByConfigKey(KEY_ENABLED)
                .map(SystemConfig::getConfigValue)
                .orElse(null);
        if (dbValue == null || dbValue.isBlank()) {
            return envEnabled;
        }
        return parseBool(dbValue.trim(), DEFAULT_ENABLED);
    }

    /** Dữ liệu an toàn để trả UI quản trị. */
    public Map<String, Object> view() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", isEnabled());
        m.put("defaultEnabled", DEFAULT_ENABLED);
        m.put("source", repo.findByConfigKey(KEY_ENABLED).isPresent() ? "database" : "env");
        repo.findByConfigKey(KEY_ENABLED).ifPresent(cfg -> {
            m.put("updatedBy", cfg.getUpdatedBy());
            m.put("updatedAt", cfg.getUpdatedAt());
        });
        return m;
    }

    public void update(Boolean enabled, String actor) {
        if (enabled == null) return;
        SystemConfig c = repo.findByConfigKey(KEY_ENABLED)
                .orElseGet(() -> SystemConfig.builder().configKey(KEY_ENABLED).build());
        c.setConfigValue(String.valueOf(enabled));
        if (c.getDescription() == null || c.getDescription().isBlank()) {
            c.setDescription("Bật/tắt trợ lý ảo (tính năng thử nghiệm)");
        }
        c.setUpdatedBy(actor);
        repo.save(c);
    }

    private static boolean parseBool(String value, boolean fallback) {
        if (value == null) return fallback;
        String v = value.trim().toLowerCase();
        if (v.equals("true") || v.equals("1") || v.equals("yes") || v.equals("on")) return true;
        if (v.equals("false") || v.equals("0") || v.equals("no") || v.equals("off")) return false;
        return fallback;
    }
}
