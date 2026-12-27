package com.sky.Task;

import com.sky.service.HandoffService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class HandoffTimeoutTask {
    private final HandoffService handoffService;

    @Scheduled(fixedDelay = 30000)
    public void expireAgents() {
        try {
            int requeued = handoffService.expireAgentsAndReassign();
            if (requeued > 0) {
                log.info("handoff heartbeat timeout: requeued {} tickets", requeued);
            }
        } catch (Exception e) {
            log.error("expire handoff agents failed", e);
        }
        try {
            int closed = handoffService.processTimeouts();
            if (closed > 0) {
                log.info("handoff idle timeout: auto closed {} tickets", closed);
            }
        } catch (Exception e) {
            log.error("process handoff timeouts failed", e);
        }
    }
}
