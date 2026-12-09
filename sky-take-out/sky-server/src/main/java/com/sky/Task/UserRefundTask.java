package com.sky.Task;

import com.sky.agent.service.UserRefundService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class UserRefundTask {
    private final UserRefundService userRefundService;

    @Scheduled(cron = "0 * * * * ?")
    public void autoApproveExpiredRefunds() {
        try {
            int count = userRefundService.autoApproveExpired();
            if (count > 0) log.info("auto approved {} refund requests", count);
        } catch (Exception e) {
            log.error("auto approve refund failed", e);
        }
    }
}
