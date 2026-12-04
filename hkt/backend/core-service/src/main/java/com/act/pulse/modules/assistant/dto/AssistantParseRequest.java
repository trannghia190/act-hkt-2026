package com.act.pulse.modules.assistant.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** Câu lệnh thô người dùng nói/gõ, khi bộ rule phía client không phân loại được. */
@Data
public class AssistantParseRequest {
    @Size(max = 500, message = "Câu lệnh tối đa 500 ký tự")
    private String text;
}
