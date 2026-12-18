package com.sky.rider.controller;

import com.sky.result.Result;
import com.sky.rider.service.RiderAdminService;
import com.sky.security.RequirePermission;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/admin/rider-admin")
@RequirePermission("rider:manage")
public class RiderAdminController {

    @Autowired
    private RiderAdminService adminService;

    @GetMapping("/page")
    public Result<Object> riders(@RequestParam(required = false) String keyword,
                                 @RequestParam(required = false) String status,
                                 @RequestParam(required = false) Long storeId,
                                 @RequestParam(required = false) Integer page,
                                 @RequestParam(required = false) Integer pageSize) {
        return Result.success(adminService.riderPage(keyword, status, storeId, page, pageSize));
    }

    @PostMapping("/{id}/approve")
    public Result<Map<String, Object>> approve(@PathVariable Long id) {
        return Result.success(adminService.approve(id));
    }

    @PostMapping("/{id}/reject")
    public Result<Map<String, Object>> reject(@PathVariable Long id) {
        return Result.success(adminService.reject(id));
    }

    @PostMapping("/{id}/disable")
    public Result<Map<String, Object>> disable(@PathVariable Long id) {
        return Result.success(adminService.disable(id));
    }

    @GetMapping("/tasks/page")
    public Result<Object> tasks(@RequestParam(required = false) String status,
                                @RequestParam(required = false) Long storeId,
                                @RequestParam(required = false) String keyword,
                                @RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer pageSize) {
        return Result.success(adminService.taskPage(status, storeId, keyword, page, pageSize));
    }

    @PostMapping("/tasks/{id}/reassign")
    public Result<Map<String, Object>> reassign(@PathVariable Long id,
                                                @RequestBody(required = false) Map<String, Object> body) {
        Long riderId = null;
        if (body != null && body.get("riderId") != null) {
            riderId = Long.valueOf(String.valueOf(body.get("riderId")));
        }
        return Result.success(adminService.reassign(id, riderId));
    }

    @PostMapping("/tasks/{id}/cancel")
    public Result<Map<String, Object>> cancel(@PathVariable Long id,
                                              @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? null : body.get("reason");
        return Result.success(adminService.cancelTask(id, reason));
    }

    @GetMapping("/exceptions/page")
    public Result<Object> exceptions(@RequestParam(required = false) String status,
                                     @RequestParam(required = false) Integer page,
                                     @RequestParam(required = false) Integer pageSize) {
        return Result.success(adminService.exceptionPage(status, page, pageSize));
    }
}
