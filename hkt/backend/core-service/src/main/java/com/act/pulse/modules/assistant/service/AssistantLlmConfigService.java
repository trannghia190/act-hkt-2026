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
 * Cấu hình LLM cho trợ lý ảo: đọc/ghi bảng {@code system_configs} (HR/Admin cấu hình
 * trên UI), fallback về biến môi trường. Precedence: DB &gt; env &gt; tắt.
 *
 * <p>API key KHÔNG bao giờ trả nguyên văn ra ngoài — chỉ trả dạng mask. Không log key.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssistantLlmConfigService {

    public static final String KEY_ENABLED = "LLM_ENABLED";
    public static final String KEY_BASE_URL = "LLM_BASE_URL";
    public static final String KEY_MODEL = "LLM_MODEL";
    public static final String KEY_API_KEY = "LLM_API_KEY";
    public static final String KEY_TIMEOUT = "LLM_TIMEOUT";

    private final SystemConfigRepository repo;

    @Value("${LLM_BASE_URL:}")
    private String envBaseUrl;
    @Value("${LLM_API_KEY:}")
    private String envApiKey;
    @Value("${LLM_MODEL:gpt-4o-mini}")
    private String envModel;
    @Value("${LLM_TIMEOUT_SECONDS:10}")
    private long envTimeout;
    @Value("${LLM_ENABLED:true}")
    private boolean envEnabled;

    public record LlmConfig(boolean enabled, String baseUrl, String apiKey, String model, long timeoutSeconds) {
        public boolean usable() {
            return enabled && baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
        }
    }

    public LlmConfig resolve() {
        boolean enabled = parseBool(orEnv(db(KEY_ENABLED), String.valueOf(envEnabled)), true);
        String base = orEnv(db(KEY_BASE_URL), envBaseUrl);
        String key = orEnv(db(KEY_API_KEY), envApiKey);
        String model = orEnv(db(KEY_MODEL), envModel);
        long timeout = parseLong(orEnv(db(KEY_TIMEOUT), String.valueOf(envTimeout)), envTimeout);
        return new LlmConfig(enabled, trim(base), trim(key), trim(model), Math.max(3, timeout));
    }

    public boolean isConfigured() {
        return resolve().usable();
    }

    public String maskKey(String key) {
        if (key == null || key.isBlank()) return "";
        String k = key.trim();
        if (k.length() <= 8) return "••••";
        return k.substring(0, 3) + "…" + k.substring(k.length() - 4);
    }

    /** Dữ liệu an toàn để trả UI: key đã mask, kèm nguồn + người/sửa lần cuối. */
    public Map<String, Object> maskedView() {
        LlmConfig c = resolve();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", c.enabled());
        // "configured" = đã có key (bất kể bật/tắt) để UI phản ánh đúng trạng thái lưu trữ.
        m.put("configured", c.apiKey() != null && !c.apiKey().isBlank());
        m.put("baseUrl", c.baseUrl());
        m.put("model", c.model());
        m.put("timeoutSeconds", c.timeoutSeconds());
        m.put("apiKeyMasked", maskKey(c.apiKey()));
        m.put("source", repo.findByConfigKey(KEY_BASE_URL).isPresent() ? "database" : "env");
        repo.findByConfigKey(KEY_API_KEY).ifPresent(cfg -> {
            m.put("updatedBy", cfg.getUpdatedBy());
            m.put("updatedAt", cfg.getUpdatedAt());
        });
        return m;
    }

    public record UpdateRequest(Boolean enabled, String baseUrl, String model, String apiKey,
                                Long timeoutSeconds, String reason) {
    }

    public void update(UpdateRequest req, String actor) {
        if (req == null) return;
        if (req.enabled() != null) {
            put(KEY_ENABLED, String.valueOf(req.enabled()), "Bật/tắt fallback LLM cho trợ lý ảo", actor);
        }
        if (req.baseUrl() != null) {
            put(KEY_BASE_URL, trim(req.baseUrl()), "Base URL OpenAI-compatible (vd https://api.openai.com/v1)", actor);
        }
        if (req.model() != null) {
            put(KEY_MODEL, trim(req.model()), "Tên model LLM", actor);
        }
        if (req.timeoutSeconds() != null) {
            put(KEY_TIMEOUT, String.valueOf(req.timeoutSeconds()), "Timeout gọi LLM (giây)", actor);
        }
        // Key: chỉ ghi khi client gửi giá trị mới thực sự (rỗng = giữ nguyên cái cũ).
        if (req.apiKey() != null && !req.apiKey().isBlank() && !req.apiKey().contains("…")) {
            put(KEY_API_KEY, req.apiKey().trim(), "API key LLM (bí mật, masked khi đọc)", actor);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void put(String key, String value, String description, String actor) {
        SystemConfig c = repo.findByConfigKey(key)
                .orElseGet(() -> SystemConfig.builder().configKey(key).build());
        c.setConfigValue(value);
        if (c.getDescription() == null || c.getDescription().isBlank()) c.setDescription(description);
        c.setUpdatedBy(actor);
        repo.save(c);
    }

    private String db(String key) {
        return repo.findByConfigKey(key).map(SystemConfig::getConfigValue).orElse(null);
    }

    private static String orEnv(String dbValue, String envValue) {
        return (dbValue != null && !dbValue.isBlank()) ? dbValue : envValue;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean parseBool(String s, boolean def) {
        if (s == null || s.isBlank()) return def;
        return "true".equalsIgnoreCase(s.trim()) || "1".equals(s.trim());
    }

    private static long parseLong(String s, long def) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }
}
