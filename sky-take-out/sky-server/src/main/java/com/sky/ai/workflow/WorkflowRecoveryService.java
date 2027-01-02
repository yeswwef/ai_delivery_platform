package com.sky.ai.workflow;

import com.sky.ai.workflow.entity.AgentWorkflowRun;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Phase 4 Step 5：工作流崩溃恢复扫描。
 *
 * <p>进程崩溃/重启后，旧的 RUNNING 记录可能永远停在 RUNNING。本服务在启动及定时扫描时
 * 把最后更新时间早于阈值的 RUNNING 记录 CAS 标记为 FAILED（error 提示可从最近 checkpoint
 * 手动 resume），避免出现“僵尸运行”；不会自动重跑任何 run，也不会删除 checkpoint。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowRecoveryService {

    public static final String STALE_ERROR =
            "恢复扫描：工作流执行超时或进程中断，已标记 FAILED；可从最近 checkpoint 手动恢复";

    private final WorkflowRepository workflowRepository;
    private final WorkflowProperties properties;

    /**
     * 扫描并标记超时 RUNNING 工作流。
     *
     * @return 本次成功标记为 FAILED 的运行数量
     */
    public int scanStaleRuns() {
        if (!properties.isRecoveryScanEnabled()) {
            return 0;
        }
        int timeoutSeconds = Math.max(1, properties.getStaleTimeoutSeconds());
        LocalDateTime before = LocalDateTime.now().minusSeconds(timeoutSeconds);
        int limit = Math.max(1, Math.min(properties.getRecoveryScanLimit(), 500));
        List<AgentWorkflowRun> staleRuns = workflowRepository.listStaleRunningRuns(before, limit);
        if (staleRuns == null || staleRuns.isEmpty()) {
            return 0;
        }
        int recovered = 0;
        for (AgentWorkflowRun run : staleRuns) {
            if (run == null || run.getId() == null) {
                continue;
            }
            boolean changed = workflowRepository.casStatus(run.getId(),
                    WorkflowRepository.STATUS_RUNNING, WorkflowRepository.STATUS_FAILED, STALE_ERROR);
            if (changed) {
                recovered++;
                log.warn("workflow recovery scan marked stale run failed runId={} userId={} currentNode={}",
                        run.getId(), run.getUserId(), run.getCurrentNode());
            }
        }
        return recovered;
    }

    @Scheduled(fixedDelayString = "${sky.ai.workflow.recovery-scan-interval-ms:60000}",
            initialDelayString = "${sky.ai.workflow.recovery-scan-initial-delay-ms:15000}")
    public void scheduledScan() {
        try {
            int recovered = scanStaleRuns();
            if (recovered > 0) {
                log.warn("workflow recovery scheduled scan finished recovered={}", recovered);
            }
        } catch (Exception e) {
            log.warn("workflow recovery scheduled scan failed: {}", e.getMessage());
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void scanOnStartup() {
        try {
            int recovered = scanStaleRuns();
            if (recovered > 0) {
                log.warn("workflow recovery startup scan finished recovered={}", recovered);
            }
        } catch (Exception e) {
            log.warn("workflow recovery startup scan failed: {}", e.getMessage());
        }
    }
}
