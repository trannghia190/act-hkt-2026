package com.act.pulse.modules.auth.service;

import com.act.pulse.modules.auth.dto.response.FaceIdentityDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cầu nối Core → AI Face Service cho luồng đăng ký khuôn mặt.
 *
 * <p>Khác với luồng chấm công (browser → Core → AI mỗi lần verify), ở đây Core gọi
 * AI hai lần: <b>trích vector</b> khi nhân viên đăng ký và <b>kích hoạt danh tính</b>
 * sau khi HR duyệt. AI không còn tự ghi hồ sơ active trong lúc đăng ký, nên không ai
 * có thể tự kích hoạt khuôn mặt bằng cách gọi thẳng AI từ trình duyệt.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FaceAiClient {

    private final ObjectMapper objectMapper;

    @Value("${app.services.ai-face-service-url:http://localhost:8000}")
    private String aiFaceServiceUrl;

    @Value("${app.services.internal-token:act-pulse-internal-dev}")
    private String internalToken;

    /**
     * Trích vector đặc trưng từ ảnh đăng ký. AI kiểm tra chất lượng/khẩu trang và
     * ném lỗi 4xx kèm thông điệp tiếng Việt — chuyển nguyên văn cho UI.
     */
    public float[] extractEmbedding(String employeeCode, String fullName, String department,
                                    String frontalImage, String leftImage, String rightImage) {
        Map<String, Object> body = new HashMap<>();
        body.put("employee_code", employeeCode);
        body.put("full_name", fullName);
        body.put("department", department);
        body.put("frontal_image", frontalImage);
        if (leftImage != null && !leftImage.isBlank()) {
            body.put("left_image", leftImage);
        }
        if (rightImage != null && !rightImage.isBlank()) {
            body.put("right_image", rightImage);
        }

        // Trích vector là thao tác server-to-server → phải gửi token nội bộ; AI
        // service sẽ từ chối mọi request enroll không có chứng thực.
        JsonNode json = post(baseUrl() + "/api/v1/face/enroll-json", body, internalToken, 60);
        JsonNode emb = json.path("embedding");
        if (!emb.isArray() || emb.size() < 32) {
            throw new IllegalStateException("AI Face Service không trả về vector khuôn mặt hợp lệ.");
        }
        List<Float> values = new ArrayList<>(emb.size());
        for (JsonNode n : emb) {
            values.add((float) n.asDouble());
        }
        float[] out = new float[values.size()];
        for (int i = 0; i < values.size(); i++) {
            out[i] = values.get(i);
        }
        return out;
    }

    /** Ghi danh tính đã được HR duyệt thành hồ sơ active (idempotent — retry an toàn). */
    public void activateIdentity(String employeeCode, String fullName, String department,
                                 float[] embedding, LocalDateTime consentAt) {
        Map<String, Object> body = new HashMap<>();
        body.put("employee_code", employeeCode);
        body.put("full_name", fullName);
        body.put("department", department);
        body.put("embedding", embedding);
        if (consentAt != null) {
            body.put("consent_at", consentAt.toString());
        }
        post(baseUrl() + "/internal/face/identity/activate", body, internalToken, 30);
    }

    /**
     * Danh sách hồ sơ đang active — chỉ dùng cho màn quản lý HR/ADMIN.
     * AI chỉ trả metadata, không trả vector/ảnh.
     */
    public List<FaceIdentityDto> listIdentities() {
        JsonNode root = exchange(HttpMethod.GET, baseUrl() + "/internal/face/identities", 15);
        if (!root.isArray()) {
            return List.of();
        }
        List<FaceIdentityDto> out = new ArrayList<>(root.size());
        for (JsonNode n : root) {
            out.add(FaceIdentityDto.builder()
                    .employeeCode(n.path("employee_code").asText(null))
                    .fullName(n.path("full_name").asText(null))
                    .department(n.path("department").asText(null))
                    .hasFaceVector(n.path("has_face_vector").asBoolean(false))
                    .enrolledAt(n.path("enrolled_at").isNull() ? null : n.path("enrolled_at").asText(null))
                    .build());
        }
        return out;
    }

    /** Xoá hồ sơ khuôn mặt khỏi AI (idempotent — nhân viên chưa nạp vẫn trả thành công). */
    public void deleteIdentity(String employeeCode) {
        String code = URLEncoder.encode(employeeCode, StandardCharsets.UTF_8);
        exchange(HttpMethod.DELETE, baseUrl() + "/internal/face/identities/" + code, 30);
    }

    private JsonNode exchange(HttpMethod method, String url, int readTimeoutSeconds) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Internal-Token", internalToken);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));

        try {
            ResponseEntity<String> response = new RestTemplate(factory)
                    .exchange(url, method, new HttpEntity<>(headers), String.class);
            String body = response.getBody();
            return (body == null || body.isBlank()) ? objectMapper.createObjectNode() : objectMapper.readTree(body);
        } catch (HttpStatusCodeException e) {
            throw new IllegalStateException(extractDetail(e), e);
        } catch (Exception e) {
            throw new IllegalStateException("Không kết nối được AI Face Service: " + e.getMessage(), e);
        }
    }

    private String baseUrl() {
        return (aiFaceServiceUrl != null && !aiFaceServiceUrl.isBlank())
                ? aiFaceServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8000";
    }

    private JsonNode post(String url, Map<String, Object> body, String internalTokenHeader, int readTimeoutSeconds) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (internalTokenHeader != null) {
            headers.set("X-Internal-Token", internalTokenHeader);
        }
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));
        RestTemplate restTemplate = new RestTemplate(factory);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
            if (response.getBody() == null || response.getBody().isBlank()) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(response.getBody());
        } catch (HttpStatusCodeException e) {
            String detail = extractDetail(e);
            if (e.getStatusCode().is4xxClientError()) {
                throw new IllegalArgumentException(detail);
            }
            log.error("AI Face Service lỗi {} tại {}: {}", e.getStatusCode(), url, detail);
            throw new IllegalStateException("AI Face Service tạm thời không xử lý được yêu cầu. Vui lòng thử lại.");
        } catch (RestClientException e) {
            log.error("Không kết nối được AI Face Service tại {}: {}", url, e.getMessage());
            throw new IllegalStateException("Không kết nối được AI Face Service. Vui lòng thử lại sau.");
        } catch (Exception e) {
            log.error("Lỗi đọc phản hồi AI Face Service: {}", e.getMessage());
            throw new IllegalStateException("Phản hồi AI Face Service không hợp lệ.");
        }
    }

    private String extractDetail(HttpStatusCodeException e) {
        try {
            JsonNode json = objectMapper.readTree(e.getResponseBodyAsString());
            JsonNode detail = json.path("detail");
            if (detail.isTextual()) {
                return detail.asText();
            }
        } catch (Exception ignored) {
            // rơi xuống thông điệp mặc định
        }
        return "AI Face Service từ chối ảnh đăng ký (HTTP " + e.getStatusCode().value() + ").";
    }
}
