package com.act.pulse.modules.assistant.dto;

import lombok.Data;

/** Câu lệnh thô người dùng nói/gõ, khi bộ rule phía client không phân loại được. */
@Data
public class AssistantParseRequest {
    private String text;
}
