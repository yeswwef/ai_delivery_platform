package com.sky.controller.admin;

import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.MerchantCopilotService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 商家 AI 参谋（只读）。
 */
@Slf4j
@RestController
@RequestMapping("/admin/copilot")
@RequirePermission("copilot:read")
public class MerchantCopilotController {

    @Autowired
    private MerchantCopilotService copilotService;

    @GetMapping("/brief")
    public Result<Map<String, Object>> brief(@RequestParam(defaultValue = "7") int days) {
        return Result.success(copilotService.brief(days));
    }

    @GetMapping("/menu-advice")
    public Result<Map<String, Object>> menuAdvice(@RequestParam(defaultValue = "7") int days) {
        return Result.success(copilotService.menuAdvice(days));
    }

    @GetMapping("/review-insights")
    public Result<Map<String, Object>> reviewInsights() {
        return Result.success(copilotService.reviewInsights());
    }

    @GetMapping("/campaign-advice")
    public Result<Map<String, Object>> campaignAdvice(@RequestParam(defaultValue = "7") int days) {
        return Result.success(copilotService.campaignAdvice(days));
    }
}
