package com.sky.agent.controller;

import com.sky.agent.entity.AgentSchedule;
import com.sky.agent.service.AgentScheduleService;
import com.sky.context.BaseContext;
import com.sky.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user/agent/schedules")
@RequiredArgsConstructor
public class AgentScheduleController {

    private final AgentScheduleService scheduleService;

    @GetMapping
    public Result<List<AgentSchedule>> list() {
        return Result.success(scheduleService.list(BaseContext.getCurrentId()));
    }

    @PostMapping
    public Result<AgentSchedule> create(@RequestBody Map<String, Object> body) {
        String message = String.valueOf(body.getOrDefault("message", ""));
        String time = String.valueOf(body.getOrDefault("time", "09:00"));
        return Result.success(scheduleService.create(BaseContext.getCurrentId(), message, time));
    }

    @DeleteMapping("/{id}")
    public Result<Integer> cancel(@PathVariable Long id) {
        return Result.success(scheduleService.cancel(BaseContext.getCurrentId(), id));
    }
}
