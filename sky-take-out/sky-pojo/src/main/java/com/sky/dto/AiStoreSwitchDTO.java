package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class AiStoreSwitchDTO implements Serializable {
    private Long conversationId;
    private Long storeId;
    private Boolean confirm;
}
