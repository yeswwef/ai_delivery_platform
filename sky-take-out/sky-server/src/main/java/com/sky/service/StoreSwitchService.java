package com.sky.service;

import com.sky.dto.AiStoreSwitchDTO;

import java.util.Map;

public interface StoreSwitchService {

    Map<String, Object> switchStore(Long userId, AiStoreSwitchDTO dto);
}
