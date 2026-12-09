package com.sky.agent.service;

import com.sky.agent.entity.AgentRun;
import com.sky.agent.entity.AgentSchedule;
import com.sky.agent.mapper.AgentScheduleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentScheduleService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final AgentScheduleMapper mapper;
    private final AgentService agentService;

    @Transactional
    public AgentSchedule create(Long userId, String message, String runTime) {
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("请告诉我要定时做什么，例如：每天9点催单");
        }
        LocalTime time = parseTime(runTime);
        String intent = intent(text);
        LocalDateTime next = nextRun(time);
        AgentSchedule schedule = AgentSchedule.builder()
                .userId(userId)
                .title(title(intent, text))
                .intent(intent)
                .message(text)
                .runTime(time.format(TIME_FORMAT))
                .status("ACTIVE")
                .nextRunAt(next)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        mapper.insert(schedule);
        return schedule;
    }

    public List<AgentSchedule> list(Long userId) {
        return mapper.listByUser(userId);
    }

    public int cancel(Long userId, Long id) {
        return mapper.cancel(id, userId);
    }

    @Transactional
    public int runDue() {
        List<AgentSchedule> due = mapper.listDue(LocalDateTime.now());
        int executed = 0;
        for (AgentSchedule schedule : due) {
            try {
                AgentRun run = agentService.create(schedule.getUserId(), schedule.getMessage());
                LocalDateTime next = nextRun(LocalTime.parse(schedule.getRunTime(), TIME_FORMAT));
                mapper.updateAfterRun(schedule.getId(), run.getId(), next);
                executed++;
                log.info("agent schedule executed: scheduleId={}, runId={}", schedule.getId(), run.getId());
            } catch (Exception e) {
                // 失败也推进到下一次，避免每分钟重复失败；等用户修正购物车/订单后自然恢复
                LocalDateTime next = nextRun(LocalTime.parse(schedule.getRunTime(), TIME_FORMAT));
                mapper.updateAfterRun(schedule.getId(), null, next);
                log.warn("agent schedule failed: scheduleId={}, reason={}", schedule.getId(), e.getMessage());
            }
        }
        return executed;
    }

    private LocalTime parseTime(String runTime) {
        if (runTime == null || runTime.trim().isEmpty()) {
            return LocalTime.of(9, 0);
        }
        try {
            return LocalTime.parse(runTime.trim(), TIME_FORMAT);
        } catch (Exception e) {
            throw new IllegalArgumentException("时间格式应为 HH:mm，例如 09:00");
        }
    }

    private LocalDateTime nextRun(LocalTime time) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime today = LocalDate.now().atTime(time);
        return today.isAfter(now) ? today : today.plusDays(1);
    }

    private String intent(String text) {
        if (text.contains("退款")) return "REFUND";
        if (text.contains("下单")) return "CREATE_ORDER";
        if (text.contains("取消")) return "CANCEL_ORDER";
        if (text.contains("催")) return "URGE_ORDER";
        return "URGE_ORDER";
    }

    private String title(String intent, String text) {
        switch (intent) {
            case "REFUND": return "每日退款任务";
            case "CREATE_ORDER": return "每日购物车下单";
            case "CANCEL_ORDER": return "每日取消订单";
            default: return "每日催单";
        }
    }
}
