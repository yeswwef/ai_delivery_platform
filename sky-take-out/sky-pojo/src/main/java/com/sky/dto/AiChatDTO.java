package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 对话请求。
 */
@Data
public class AiChatDTO implements Serializable {
    private Long conversationId;
    private String message;
    private Long storeId;
}
