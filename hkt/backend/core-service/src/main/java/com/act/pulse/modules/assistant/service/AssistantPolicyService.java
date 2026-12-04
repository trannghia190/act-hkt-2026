package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.entity.Rule;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.attendance.repository.RuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tra cứu quy chế/nội quy **deterministic & grounded**.
 *
 * <p>Luồng: {@link AssistantRuleMatcher} chọn các rule_key theo chủ đề → {@link AssistantRuleRenderer}
 * render câu trả lời tiếng Việt từ giá trị đang áp dụng. KHÔNG dùng LLM ở đây và KHÔNG
 * bao giờ trả JSON thô. Câu hỏi về một loại nghỉ cụ thể (nghỉ ốm, lễ tết…) được ghép
 * thêm thông tin loại nghỉ từ bảng {@code leave_types}.</p>
 */
@Service
@RequiredArgsConstructor
public class AssistantPolicyService {

    private final RuleRepository ruleRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final AssistantRuleMatcher matcher;
    private final AssistantRuleRenderer renderer;

    private static final List<String> SUGGESTIONS = List.of(
            "Một tuần tôi được WFH mấy ngày?",
            "Hạn mức bổ sung chấm công mỗi tháng?",
            "Quy định về nghỉ ốm như thế nào?",
            "Bán kính chấm công là bao nhiêu?");

    public Map<String, Object> lookup(String query) {
        Map<String, Object> out = new LinkedHashMap<>();
        AssistantRuleMatcher.Match match = matcher.match(query);
        if (!match.matched()) {
            out.put("matched", false);
            out.put("suggestions", SUGGESTIONS);
            return out;
        }

        List<Map<String, Object>> fields = new ArrayList<>();
        List<String> answers = new ArrayList<>();

        for (String ruleKey : match.ruleKeys()) {
            Rule rule = ruleRepository.findByRuleKey(ruleKey).orElse(null);
            if (rule == null) continue;
            AssistantRuleRenderer.RenderedRule rr = renderer.render(rule);
            if (rr.answer() != null && !rr.answer().isBlank()) {
                answers.add(rr.answer());
            }
            for (AssistantRuleRenderer.FieldView f : rr.fields()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("ruleKey", ruleKey);
                m.put("key", f.key());
                m.put("label", f.label());
                m.put("value", f.value());
                m.put("unit", f.unit());
                fields.add(m);
            }
        }

        List<Map<String, Object>> leaveTypes = new ArrayList<>();
        for (String code : match.leaveTypeCodes()) {
            leaveTypeRepository.findByCode(code)
                    .filter(lt -> !Boolean.FALSE.equals(lt.getIsActive()))
                    .ifPresent(lt -> {
                        leaveTypes.add(leaveTypeItem(lt));
                        answers.add(leaveTypeSentence(lt));
                    });
        }

        out.put("matched", true);
        out.put("ruleKeys", match.ruleKeys());
        out.put("leaveTypeCodes", match.leaveTypeCodes());
        out.put("answer", String.join("\n", answers));
        out.put("fields", fields);
        out.put("leaveTypes", leaveTypes);
        return out;
    }

    /** Toàn bộ rule đang sống đã render — cho câu "tổng hợp/liệt kê quy định" và tool LLM. */
    public Map<String, Object> listAll() {
        List<Map<String, Object>> rules = new ArrayList<>();
        for (String key : AssistantRuleMatcher.ALL_RULE_KEYS) {
            ruleRepository.findByRuleKey(key).ifPresent(rule -> {
                AssistantRuleRenderer.RenderedRule rr = renderer.render(rule);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("ruleKey", key);
                m.put("title", rr.title());
                m.put("answer", rr.answer());
                rules.add(m);
            });
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", rules.size());
        out.put("rules", rules);
        return out;
    }

    private Map<String, Object> leaveTypeItem(LeaveType lt) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", lt.getCode());
        m.put("name", lt.getName());
        m.put("defaultDays", lt.getDefaultDays());
        m.put("requiresAttachment", Boolean.TRUE.equals(lt.getRequiresAttachment()));
        m.put("isPaid", Boolean.TRUE.equals(lt.getIsPaid()));
        m.put("deductsAnnualLeave", Boolean.TRUE.equals(lt.getDeductsAnnualLeave()));
        m.put("submitWithinDays", lt.getSubmitWithinDays());
        return m;
    }

    /** Câu mô tả một loại nghỉ: trừ phép hay không, lương, giấy tờ, hạn nộp, hạn mức. */
    private String leaveTypeSentence(LeaveType lt) {
        String deduct = Boolean.TRUE.equals(lt.getDeductsAnnualLeave()) ? "trừ phép năm" : "không trừ phép năm";
        String paid = Boolean.TRUE.equals(lt.getIsPaid()) ? "có hưởng lương" : "không hưởng lương";
        String attach = Boolean.TRUE.equals(lt.getRequiresAttachment()) ? "cần giấy tờ" : "không cần giấy tờ";
        StringBuilder sb = new StringBuilder();
        sb.append(lt.getName()).append(" (").append(lt.getCode()).append(") — ")
                .append(deduct).append(", ").append(paid).append(", ").append(attach);
        if (lt.getSubmitWithinDays() != null && lt.getSubmitWithinDays() > 0) {
            sb.append("; hạn nộp trong vòng ").append(lt.getSubmitWithinDays()).append(" ngày");
        }
        BigDecimal days = lt.getDefaultDays();
        if (days != null && days.signum() > 0) {
            sb.append(", hạn mức ").append(days.stripTrailingZeros().toPlainString()).append(" ngày/năm");
        }
        return sb.append('.').toString();
    }
}
