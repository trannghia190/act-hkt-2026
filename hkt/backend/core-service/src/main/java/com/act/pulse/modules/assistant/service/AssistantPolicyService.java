package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.attendance.entity.Rule;
import com.act.pulse.modules.attendance.repository.RuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tra cứu quy chế/nội quy **deterministic & grounded** — trả NGUYÊN VĂN mô tả + giá trị
 * đang áp dụng của rule khớp nhất trong Rule Engine. KHÔNG dùng LLM để sinh câu trả lời,
 * nên không thể bịa. Không khớp → rỗng (client báo "không tìm thấy").
 */
@Service
@RequiredArgsConstructor
public class AssistantPolicyService {

    private static final Set<String> STOPWORDS = Set.of(
            "la", "gi", "the", "nao", "bao", "nhieu", "cua", "ve", "toi", "minh", "duoc", "khong",
            "a", "nhi", "cho", "hoi", "nhu", "co", "va", "thi", "khi", "may", "ay", "vay", "z",
            "muon", "can", "biet", "xem", "tra", "cuu", "thong", "tin");

    private final RuleRepository ruleRepository;

    public record PolicyAnswer(String ruleKey, String question, String answer) {
    }

    /** Trả về answer dạng Map an toàn cho client; matched=false nếu không khớp rule nào. */
    public Map<String, Object> lookup(String query) {
        Map<String, Object> out = new LinkedHashMap<>();
        Optional<PolicyAnswer> hit = bestMatch(query);
        if (hit.isEmpty()) {
            out.put("matched", false);
            return out;
        }
        PolicyAnswer a = hit.get();
        out.put("matched", true);
        out.put("ruleKey", a.ruleKey());
        out.put("question", a.question());
        out.put("answer", a.answer());
        return out;
    }

    private Optional<PolicyAnswer> bestMatch(String query) {
        Set<String> qTokens = tokens(query);
        if (qTokens.isEmpty()) return Optional.empty();

        Rule best = null;
        int bestScore = 0;
        for (Rule r : ruleRepository.findAll()) {
            String haystack = safe(r.getRuleKey()).replace('_', ' ') + " "
                    + safe(r.getName()) + " " + safe(r.getDescription());
            Set<String> hTokens = tokens(haystack);
            int score = 0;
            for (String t : qTokens) {
                if (hTokens.contains(t)) score++;
            }
            if (score > bestScore) {
                bestScore = score;
                best = r;
            }
        }
        if (best == null || bestScore == 0) return Optional.empty();

        String desc = best.getDescription() == null ? "" : best.getDescription().trim();
        String answer = (desc.isEmpty() ? "" : desc + " ")
                + "Thông số áp dụng hiện tại: " + safe(best.getCurrentValue());
        return Optional.of(new PolicyAnswer(best.getRuleKey(), best.getName(), answer));
    }

    private static Set<String> tokens(String text) {
        String norm = deaccent(safe(text)).toLowerCase(Locale.ROOT);
        Set<String> out = new HashSet<>();
        for (String t : norm.split("[^a-z0-9]+")) {
            if (t.length() >= 3 && !STOPWORDS.contains(t)) out.add(t);
        }
        return out;
    }

    /** Bỏ dấu tiếng Việt để so khớp bền vững (có dấu / không dấu đều khớp). */
    static String deaccent(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}+", "");
        return n.replace('đ', 'd').replace('Đ', 'D');
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
