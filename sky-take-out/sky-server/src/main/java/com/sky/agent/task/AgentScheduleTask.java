package com.sky.agent.task;

import com.sky.agent.service.AgentScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AgentScheduleTask {

    private final AgentScheduleService scheduleService;

    @Scheduled(cron = "0 * * * * ?")
    public void runDue() {
        scheduleService.runDue();
    }
}
