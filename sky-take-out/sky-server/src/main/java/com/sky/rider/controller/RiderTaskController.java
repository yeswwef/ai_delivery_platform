package com.sky.rider.controller;

import com.sky.result.Result;
import com.sky.rider.service.RiderTaskService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/rider/tasks")
public class RiderTaskController {

    @Autowired
    private RiderTaskService taskService;

    @GetMapping("/available")
    public Result<Object> available(@RequestParam(required = false) Integer page,
                                    @RequestParam(required = false) Integer pageSize) {
        return Result.success(taskService.available(page, pageSize));
    }

    @GetMapping("/mine")
    public Result<List<Map<String, Object>>> mine() {
        return Result.success(taskService.myTasks());
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(taskService.detail(id));
    }

    @PostMapping("/{id}/accept")
    public Result<Map<String, Object>> accept(@PathVariable Long id) {
        return Result.success(taskService.accept(id));
    }

    @PostMapping("/{id}/arrive")
    public Result<Map<String, Object>> arrive(@PathVariable Long id) {
        return Result.success(taskService.arrive(id));
    }

    @PostMapping("/{id}/pickup")
    public Result<Map<String, Object>> pickup(@PathVariable Long id) {
        return Result.success(taskService.pickup(id));
    }

    @PostMapping("/{id}/deliver")
    public Result<Map<String, Object>> deliver(@PathVariable Long id) {
        return Result.success(taskService.deliver(id));
    }

    @PostMapping("/{id}/exception")
    public Result<Map<String, Object>> exception(@PathVariable Long id,
                                                 @RequestBody Map<String, String> body) {
        String type = body == null ? null : body.get("type");
        String remark = body == null ? null : body.get("remark");
        return Result.success(taskService.reportException(id, type, remark));
    }
}
