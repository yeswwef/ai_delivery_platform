package com.sky.Task;

import com.sky.service.GroupService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 团购券过期任务
 */
@Component
@Slf4j
public class GroupVoucherTask {

    @Autowired
    private GroupService groupService;

    @Scheduled(cron = "0 0/10 * * * ?")
    public void expireVouchers() {
        int count = groupService.expireVouchers();
        if (count > 0) {
            log.info("团购券过期处理：{} 张", count);
        }
    }
}
