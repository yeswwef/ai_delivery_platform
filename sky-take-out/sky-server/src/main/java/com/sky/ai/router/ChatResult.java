package com.sky.ai.router;

import lombok.Builder;
import com.sky.ai.util.AnswerSanitizer;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class ChatResult {
    private String answer;
    private List<Map<String, Object>> products;
    private List<Map<String, Object>> sources;
    private List<Map<String, Object>> traces;
    private Map<String, Object> meta;
    private String handler;
    private String route;

    /** 出口统一清洗 markdown（## / 表格 / **），避免小程序气泡出现原始符号。 */
    public String getAnswer() {
        return AnswerSanitizer.sanitize(answer);
    }
}
