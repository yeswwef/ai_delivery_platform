package com.sky.rider.service;

import com.alibaba.fastjson.JSON;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.exception.OrderBusinessException;
import com.sky.result.PageResult;
import com.sky.rider.entity.DeliveryTask;
import com.sky.rider.entity.DeliveryTaskEvent;
import com.sky.rider.entity.Rider;
import com.sky.rider.util.RiderTime;
import java.time.LocalDateTime;
import com.sky.rider.mapper.DeliveryExceptionMapper;
import com.sky.rider.mapper.DeliveryTaskEventMapper;
import com.sky.rider.mapper.DeliveryTaskMapper;
import com.sky.rider.mapper.RiderMapper;
import com.sky.service.AuditLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台/商户管理端：骑手审核、任务改派/取消、异常列表。
 */
@Service
public class RiderAdminService {

    @Autowired
    private RiderMapper riderMapper;
    @Autowired
    private DeliveryTaskMapper taskMapper;
    @Autowired
    private DeliveryTaskEventMapper eventMapper;
    @Autowired
    private DeliveryExceptionMapper exceptionMapper;
    @Autowired
    private AuditLogService auditLogService;

    public PageResult riderPage(String keyword, String status, Long storeId, Integer page, Integer pageSize) {
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 100);
        PageHelper.startPage(p, ps);
        List<Rider> list = riderMapper.listForAdmin(keyword, status, storeId);
        long total = list instanceof Page ? ((Page<Rider>) list).getTotal() : list.size();
        List<Map<String, Object>> records = new ArrayList<>();
        for (Rider r : list) {
            records.add(RiderAuthService.safeRider(r));
        }
        return new PageResult(total, records);
    }

    public Map<String, Object> approve(Long id) {
        requireRider(id);
        riderMapper.approve(id);
        auditLogService.log("RIDER_APPROVE", "rider", String.valueOf(id), "SUCCESS");
        return RiderAuthService.safeRider(riderMapper.getById(id));
    }

    public Map<String, Object> reject(Long id) {
        requireRider(id);
        riderMapper.reject(id);
        auditLogService.log("RIDER_REJECT", "rider", String.valueOf(id), "SUCCESS");
        return RiderAuthService.safeRider(riderMapper.getById(id));
    }

    public Map<String, Object> disable(Long id) {
        requireRider(id);
        riderMapper.disable(id);
        auditLogService.log("RIDER_DISABLE", "rider", String.valueOf(id), "SUCCESS");
        return RiderAuthService.safeRider(riderMapper.getById(id));
    }

    public PageResult taskPage(String status, Long storeId, String keyword, Integer page, Integer pageSize) {
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 100);
        PageHelper.startPage(p, ps);
        List<Map<String, Object>> list = taskMapper.pageAdmin(status, storeId, keyword);
        long total = list instanceof Page ? ((Page<Map<String, Object>>) list).getTotal() : list.size();
        return new PageResult(total, list);
    }

    @Transactional
    public Map<String, Object> reassign(Long taskId, Long riderId) {
        DeliveryTask task = taskMapper.getById(taskId);
        if (task == null) {
            throw new OrderBusinessException("任务不存在");
        }
        if (!"PENDING".equals(task.getStatus()) && !"ACCEPTED".equals(task.getStatus())
                && !"ARRIVED_STORE".equals(task.getStatus())) {
            throw new OrderBusinessException("当前任务状态不可改派");
        }
        Long oldRider = task.getRiderId();
        if (oldRider != null) {
            int unassigned = taskMapper.unassign(taskId);
            if (unassigned != 1) {
                throw new OrderBusinessException("任务状态已变化，请刷新");
            }
            riderMapper.decreaseActiveTasks(oldRider, 0);
        }
        if (riderId != null) {
            Rider target = riderMapper.getById(riderId);
            if (target == null || target.getEnabled() == null || target.getEnabled() != 1) {
                throw new OrderBusinessException("目标骑手不存在或已禁用");
            }
            if ("OFFLINE".equals(target.getStatus())) {
                throw new OrderBusinessException("目标骑手当前未上线，无法改派");
            }
            if (target.getStoreId() != null && !target.getStoreId().equals(task.getStoreId())) {
                throw new OrderBusinessException("目标骑手不属于该门店");
            }
            int increased = riderMapper.increaseActiveTasks(riderId, "BUSY");
            if (increased != 1) {
                throw new OrderBusinessException("目标骑手已达接单上限");
            }
            int assigned = taskMapper.assignToRider(taskId, riderId);
            if (assigned != 1) {
                throw new OrderBusinessException("任务状态已变化，请刷新");
            }
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("fromRiderId", oldRider);
        payload.put("toRiderId", riderId);
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("REASSIGN")
                .riderId(riderId).payloadJson(JSON.toJSONString(payload)).build());
        auditLogService.log("RIDER_TASK_REASSIGN", "delivery_task", String.valueOf(taskId),
                riderId == null ? "TO_PENDING" : "TO_RIDER_" + riderId);
        return taskMapper.pageAdmin(null, null, null).stream()
                .filter(m -> String.valueOf(m.get("id")).equals(String.valueOf(taskId)))
                .findFirst().orElseGet(() -> {
                    Map<String, Object> fallback = new HashMap<>();
                    fallback.put("id", taskId);
                    return fallback;
                });
    }

    @Transactional
    public Map<String, Object> cancelTask(Long taskId, String reason) {
        DeliveryTask task = taskMapper.getById(taskId);
        if (task == null) {
            throw new OrderBusinessException("任务不存在");
        }
        if ("DELIVERED".equals(task.getStatus()) || "CANCELLED".equals(task.getStatus())) {
            throw new OrderBusinessException("任务已结束，不能取消");
        }
        int rows = taskMapper.cancelById(taskId, reason == null || reason.isEmpty() ? "平台取消任务" : reason);
        if (rows != 1) {
            throw new OrderBusinessException("任务状态已变化，请刷新");
        }
        if (task.getRiderId() != null) {
            riderMapper.decreaseActiveTasks(task.getRiderId(), 0);
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("CANCEL")
                .riderId(task.getRiderId()).payloadJson(JSON.toJSONString(java.util.Collections.singletonMap("reason", reason))).build());
        auditLogService.log("RIDER_TASK_CANCEL", "delivery_task", String.valueOf(taskId), "SUCCESS");
        Map<String, Object> data = new HashMap<>();
        data.put("id", taskId);
        data.put("status", "CANCELLED");
        return data;
    }

    public PageResult exceptionPage(String status, Integer page, Integer pageSize) {
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 100);
        PageHelper.startPage(p, ps);
        List<Map<String, Object>> list = exceptionMapper.pageAdmin(status);
        if (list != null) {
            for (Map<String, Object> row : list) {
                for (Map.Entry<String, Object> e : row.entrySet()) {
                    if (e.getValue() instanceof LocalDateTime) {
                        e.setValue(RiderTime.fmt((LocalDateTime) e.getValue()));
                    }
                }
            }
        }
        long total = list instanceof Page ? ((Page<Map<String, Object>>) list).getTotal() : list.size();
        return new PageResult(total, list);
    }

    private Rider requireRider(Long id) {
        Rider rider = riderMapper.getById(id);
        if (rider == null) {
            throw new OrderBusinessException("骑手不存在");
        }
        return rider;
    }
}
