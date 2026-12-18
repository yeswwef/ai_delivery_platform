package com.sky.rider.service;

import com.alibaba.fastjson.JSON;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.agent.mapper.AgentRunMapper;
import com.sky.entity.AddressBook;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import com.sky.entity.Store;
import com.sky.exception.OrderBusinessException;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.StoreMapper;
import com.sky.result.PageResult;
import com.sky.rider.config.RiderProperties;
import com.sky.rider.entity.DeliveryException;
import com.sky.rider.entity.DeliveryTask;
import com.sky.rider.entity.DeliveryTaskEvent;
import com.sky.rider.entity.Rider;
import com.sky.rider.entity.RiderIncomeLedger;
import com.sky.rider.entity.RiderLocation;
import com.sky.rider.util.RiderTime;
import com.sky.rider.mapper.DeliveryExceptionMapper;
import com.sky.rider.mapper.DeliveryTaskEventMapper;
import com.sky.rider.mapper.DeliveryTaskMapper;
import com.sky.rider.mapper.RiderIncomeMapper;
import com.sky.rider.mapper.RiderLocationMapper;
import com.sky.rider.mapper.RiderMapper;
import com.sky.rider.mapper.RiderOrderMapper;
import com.sky.rider.websocket.RiderWebSocketServer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 配送任务生命周期：生成、抢单、到店、取餐、送达、取消、异常、进度查询。
 */
@Service
@Slf4j
public class RiderTaskService {

    private static final Set<String> EXCEPTION_TYPES = new HashSet<>(Arrays.asList(
            "OUT_OF_STOCK", "STORE_CLOSED", "CUSTOMER_UNREACHABLE", "WRONG_ADDRESS",
            "CUSTOMER_REFUSED", "VEHICLE_BREAKDOWN", "OTHER"));

    @Autowired
    private DeliveryTaskMapper taskMapper;
    @Autowired
    private DeliveryTaskEventMapper eventMapper;
    @Autowired
    private RiderMapper riderMapper;
    @Autowired
    private RiderOrderMapper riderOrderMapper;
    @Autowired
    private RiderLocationMapper locationMapper;
    @Autowired
    private DeliveryExceptionMapper exceptionMapper;
    @Autowired
    private RiderIncomeMapper incomeMapper;
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private AgentRunMapper agentRunMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private StoreMapper storeMapper;
    @Autowired
    private RiderAuthService authService;
    @Autowired
    private RiderProperties riderProperties;
    @Autowired
    private RiderWebSocketServer riderWebSocketServer;

    // ==================== 订单侧钩子 ====================

    /**
     * 商家接单后生成配送任务（在订单 confirm 的同一事务内调用）。
     */
    public DeliveryTask createTaskForOrder(Orders order) {
        DeliveryTask exists = taskMapper.getByOrderId(order.getId());
        if (exists != null) {
            return exists;
        }
        Store store = order.getStoreId() == null ? null : storeMapper.getById(order.getStoreId());
        AddressBook addressBook = order.getAddressBookId() == null
                ? null : addressBookMapper.getById(order.getAddressBookId());

        String pickupAddr = store == null ? "门店地址" : (store.getAddress() == null ? store.getName() : store.getAddress());
        String dropAddr = buildAddress(addressBook, order);
        String customerName = addressBook != null && addressBook.getConsignee() != null
                ? addressBook.getConsignee() : order.getConsignee();
        String customerPhone = addressBook != null && addressBook.getPhone() != null
                ? addressBook.getPhone() : order.getPhone();

        BigDecimal pickupLat = store == null ? null : store.getLat();
        BigDecimal pickupLng = store == null ? null : store.getLng();
        BigDecimal dropLat = pickupLat == null ? null : pickupLat.add(offsetFor(order.getId(), 37, 21));
        BigDecimal dropLng = pickupLng == null ? null : pickupLng.add(offsetFor(order.getId(), 53, 17));
        int distanceM = distanceMeters(pickupLat, pickupLng, dropLat, dropLng);
        if (distanceM < 500) {
            distanceM = 500;
        }
        int etaMinutes = etaMinutes(distanceM);
        BigDecimal deliveryFee = store == null || store.getDeliveryFee() == null
                ? BigDecimal.ZERO : store.getDeliveryFee();

        DeliveryTask task = DeliveryTask.builder()
                .orderId(order.getId())
                .orderNumber(order.getNumber())
                .storeId(order.getStoreId())
                .pickupAddr(pickupAddr)
                .pickupLat(pickupLat)
                .pickupLng(pickupLng)
                .dropAddr(dropAddr)
                .dropLat(dropLat)
                .dropLng(dropLng)
                .customerName(customerName)
                .customerPhone(customerPhone)
                .remark(order.getRemark())
                .itemsSummary(itemsSummary(order.getId()))
                .distanceM(distanceM)
                .etaMinutes(etaMinutes)
                .deliveryFee(deliveryFee)
                .status(DeliveryTask.WAIT_CALL)
                .build();
        taskMapper.insert(task);
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(task.getId()).orderId(task.getOrderId()).event("CREATE")
                .riderId(null).payloadJson(JSON.toJSONString(simplePayload("status", DeliveryTask.WAIT_CALL))).build());
        // WAIT_CALL 阶段只给商家看，不通知骑手；商家主动呼叫后才进入 PENDING 抢单大厅
        return task;
    }

    /**
     * 商家主动呼叫骑手：WAIT_CALL → PENDING，记录 called_at，推送本店在线骑手。
     * 订单必须处于已接单(3)、已支付(1)且没有待审核退款。
     */
    @Transactional
    public DeliveryTask callRider(Long orderId) {
        Orders order = orderMapper.getById(orderId);
        if (order == null) {
            throw new OrderBusinessException("订单不存在");
        }
        if (order.getStatus() == null || order.getStatus() != Orders.CONFIRMED) {
            throw new OrderBusinessException("订单当前状态不可呼叫骑手");
        }
        if (order.getPayStatus() == null || order.getPayStatus() != Orders.PAID) {
            throw new OrderBusinessException("订单未支付，无法呼叫骑手");
        }
        if (agentRunMapper.countPendingRefundByOrder(orderId) > 0) {
            throw new OrderBusinessException("订单有退款审核中，暂不可呼叫骑手");
        }
        DeliveryTask task = taskMapper.getByOrderId(orderId);
        if (task == null) {
            throw new OrderBusinessException("配送任务不存在");
        }
        if ("PENDING".equals(task.getStatus())) {
            return task;
        }
        if (!"WAIT_CALL".equals(task.getStatus())) {
            throw new OrderBusinessException("骑手已接单或任务已结束，无法重复呼叫");
        }
        int rows = taskMapper.markCalled(task.getId());
        if (rows != 1) {
            DeliveryTask now = taskMapper.getByOrderId(orderId);
            if (now != null && "PENDING".equals(now.getStatus())) {
                return now;
            }
            throw new OrderBusinessException("任务状态已变化，请刷新");
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(task.getId()).orderId(orderId).event("CALL_RIDER")
                .riderId(null).payloadJson(null).build());
        DeliveryTask updated = taskMapper.getById(task.getId());
        Store store = updated.getStoreId() == null ? null : storeMapper.getById(updated.getStoreId());
        notifyNearbyRiders(updated, store);
        return updated;
    }

    /**
     * 订单被拒单/取消/退款通过时，释放任务。
     * 返回 0=无任务，1=已取消，-1=任务已送达/已结束，不能取消。
     * 骑手已接单（ACCEPTED/ARRIVED_STORE/DELIVERING）后取消，按配送费 50% 给骑手补偿。
     */
    @Transactional
    public int cancelByOrder(Long orderId, String reason) {
        DeliveryTask task = taskMapper.getByOrderId(orderId);
        if (task == null) {
            return 0;
        }
        String safeReason = reason == null || reason.trim().isEmpty() ? "订单已取消" : reason.trim();
        int rows = taskMapper.cancelByOrder(orderId, safeReason);
        if (rows <= 0) {
            return -1;
        }
        if (task.getRiderId() != null) {
            riderMapper.decreaseActiveTasks(task.getRiderId(), 0);
        }
        BigDecimal compensation = BigDecimal.ZERO;
        boolean riderAssigned = task.getRiderId() != null && ("ACCEPTED".equals(task.getStatus())
                || "ARRIVED_STORE".equals(task.getStatus()) || "DELIVERING".equals(task.getStatus()));
        if (riderAssigned) {
            BigDecimal fee = task.getDeliveryFee() == null ? BigDecimal.ZERO : task.getDeliveryFee();
            compensation = fee.multiply(new BigDecimal("0.5")).setScale(2, RoundingMode.HALF_UP);
            if (compensation.compareTo(BigDecimal.ZERO) > 0) {
                RiderIncomeLedger ledger = RiderIncomeLedger.builder()
                        .riderId(task.getRiderId()).taskId(task.getId()).orderId(orderId)
                        .type("CANCEL_COMPENSATION").amount(compensation)
                        .description("订单取消补偿 订单" + task.getOrderNumber()).build();
                int inserted = incomeMapper.insertIgnore(ledger);
                if (inserted > 0) {
                    riderMapper.addBalance(task.getRiderId(), compensation);
                }
            }
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(task.getId()).orderId(orderId).event("CANCEL")
                .riderId(task.getRiderId())
                .payloadJson(JSON.toJSONString(simplePayload("reason", safeReason, "compensation", compensation))).build());
        if (task.getRiderId() != null) {
            try {
                riderWebSocketServer.sendToRider(task.getRiderId(), simplePayload(
                        "type", "TASK_CANCELLED", "taskId", task.getId(), "orderId", orderId,
                        "orderNumber", task.getOrderNumber(), "reason", safeReason, "compensation", compensation));
            } catch (Exception e) {
                log.warn("取消任务推送骑手失败 riderId={} err={}", task.getRiderId(), e.getMessage());
            }
        }
        return 1;
    }

    public void reminderNotify(Long orderId, String content) {
        DeliveryTask task = taskMapper.getByOrderId(orderId);
        if (task != null && task.getRiderId() != null) {
            riderWebSocketServer.sendToRider(task.getRiderId(), simplePayload("type", "ORDER_URGE", "orderId", orderId, "content", content));
        }
    }

    // ==================== 骑手侧接口 ====================

    public PageResult available(Integer page, Integer pageSize) {
        Rider rider = authService.requireCurrentRider();
        authService.checkAdmission(rider);
        if ("OFFLINE".equals(rider.getStatus())) {
            throw new OrderBusinessException("请先上线后再查看可抢订单");
        }
        if (rider.getStoreId() == null) {
            throw new OrderBusinessException("骑手未绑定门店");
        }
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);
        PageHelper.startPage(p, ps);
        List<DeliveryTask> tasks = taskMapper.listAvailableByStore(rider.getStoreId());
        long total = tasks instanceof Page ? ((Page<DeliveryTask>) tasks).getTotal() : tasks.size();
        List<Map<String, Object>> records = new ArrayList<>();
        for (DeliveryTask task : tasks) {
            records.add(toTaskMap(task, null, true));
        }
        return new PageResult(total, records);
    }

    public List<Map<String, Object>> myTasks() {
        Rider rider = authService.requireCurrentRider();
        List<DeliveryTask> tasks = taskMapper.listByRider(rider.getId());
        List<Map<String, Object>> result = new ArrayList<>();
        for (DeliveryTask task : tasks) {
            result.add(toTaskMap(task, rider, false));
        }
        return result;
    }

    public Map<String, Object> detail(Long taskId) {
        Rider rider = authService.requireCurrentRider();
        DeliveryTask task = requireTask(taskId);
        if (rider.getId().equals(task.getRiderId())) {
            return toTaskMap(task, rider, false);
        }
        if (task.getRiderId() == null && "PENDING".equals(task.getStatus())
                && rider.getStoreId() != null && rider.getStoreId().equals(task.getStoreId())
                && !"OFFLINE".equals(rider.getStatus())) {
            return toTaskMap(task, null, true);
        }
        throw new OrderBusinessException("任务不存在或无权查看");
    }

    @Transactional
    public Map<String, Object> accept(Long taskId) {
        Rider rider = authService.requireCurrentRider();
        authService.checkAdmission(rider);
        if ("OFFLINE".equals(rider.getStatus())) {
            throw new OrderBusinessException("请先上线后再抢单");
        }
        DeliveryTask task = requireTask(taskId);
        if (!"PENDING".equals(task.getStatus()) || task.getRiderId() != null) {
            throw new OrderBusinessException("手慢了，任务已被抢走");
        }
        if (rider.getStoreId() != null && !rider.getStoreId().equals(task.getStoreId())) {
            throw new OrderBusinessException("任务与所属门店不一致");
        }
        Orders order = orderMapper.getById(task.getOrderId());
        if (order == null || order.getStatus() == null || order.getStatus() != Orders.CONFIRMED) {
            throw new OrderBusinessException("订单状态已变化，无法接单");
        }
        if (agentRunMapper.countPendingRefundByOrder(task.getOrderId()) > 0) {
            throw new OrderBusinessException("订单有退款审核中，暂不可接单");
        }
        int increased = riderMapper.increaseActiveTasks(rider.getId(), "BUSY");
        if (increased != 1) {
            throw new OrderBusinessException("当前不可接单（请先上线或已达接单上限）");
        }
        int accepted = taskMapper.accept(taskId, rider.getId());
        if (accepted != 1) {
            throw new OrderBusinessException("手慢了，任务已被抢走");
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("ACCEPT")
                .riderId(rider.getId()).payloadJson(null).build());
        return toTaskMap(taskMapper.getById(taskId), rider, false);
    }

    public Map<String, Object> arrive(Long taskId) {
        Rider rider = authService.requireCurrentRider();
        DeliveryTask task = requireTask(taskId);
        requireOwner(task, rider);
        if ("ARRIVED_STORE".equals(task.getStatus())) {
            return toTaskMap(task, rider, false);
        }
        if (!"ACCEPTED".equals(task.getStatus())) {
            throw new OrderBusinessException("当前任务状态不可到店");
        }
        int rows = taskMapper.arrive(taskId, rider.getId());
        if (rows == 0) {
            DeliveryTask now = requireTask(taskId);
            if ("ARRIVED_STORE".equals(now.getStatus())) {
                return toTaskMap(now, rider, false);
            }
            throw new OrderBusinessException("任务状态已变化，请刷新");
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("ARRIVE")
                .riderId(rider.getId()).payloadJson(null).build());
        return toTaskMap(taskMapper.getById(taskId), rider, false);
    }

    @Transactional
    public Map<String, Object> pickup(Long taskId) {
        Rider rider = authService.requireCurrentRider();
        DeliveryTask task = requireTask(taskId);
        requireOwner(task, rider);
        if ("DELIVERING".equals(task.getStatus())) {
            return toTaskMap(task, rider, false);
        }
        if (!"ACCEPTED".equals(task.getStatus()) && !"ARRIVED_STORE".equals(task.getStatus())) {
            throw new OrderBusinessException("当前任务状态不可取餐");
        }
        Orders order = orderMapper.getById(task.getOrderId());
        if (order == null || order.getStatus() == null || order.getStatus() != Orders.CONFIRMED) {
            throw new OrderBusinessException("订单状态已变化，无法取餐");
        }
        if (agentRunMapper.countPendingRefundByOrder(task.getOrderId()) > 0) {
            throw new OrderBusinessException("订单退款审核中，暂不能取餐");
        }
        int rows = taskMapper.pickup(taskId, rider.getId());
        if (rows != 1) {
            throw new OrderBusinessException("任务状态已变化，请刷新");
        }
        int orderRows = riderOrderMapper.markDelivering(task.getOrderId());
        if (orderRows != 1) {
            throw new OrderBusinessException("订单状态已变化，无法取餐");
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("PICKUP")
                .riderId(rider.getId()).payloadJson(null).build());
        return toTaskMap(taskMapper.getById(taskId), rider, false);
    }

    @Transactional
    public Map<String, Object> deliver(Long taskId) {
        Rider rider = authService.requireCurrentRider();
        DeliveryTask task = requireTask(taskId);
        requireOwner(task, rider);
        if ("DELIVERED".equals(task.getStatus())) {
            return toTaskMap(task, rider, false);
        }
        if (!"DELIVERING".equals(task.getStatus())) {
            throw new OrderBusinessException("当前任务状态不可送达");
        }
        int rows = taskMapper.deliver(taskId, rider.getId());
        if (rows != 1) {
            DeliveryTask now = requireTask(taskId);
            if ("DELIVERED".equals(now.getStatus())) {
                return toTaskMap(now, rider, false);
            }
            throw new OrderBusinessException("任务状态已变化，请刷新");
        }
        LocalDateTime now = LocalDateTime.now();
        int orderRows = riderOrderMapper.markCompleted(task.getOrderId(), now);
        if (orderRows != 1) {
            throw new OrderBusinessException("订单状态已变化，无法完成送达");
        }
        // 取餐后送达成功时，之前仍在审核中的退款申请自动失效
        int rejectedRefunds = agentRunMapper.rejectPendingRefundsByOrder(task.getOrderId(), "SYSTEM",
                "订单已送达，退款申请失效");
        if (rejectedRefunds > 0) {
            log.info("订单送达自动关闭退款申请 orderId={} count={}", task.getOrderId(), rejectedRefunds);
        }
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("DELIVER")
                .riderId(rider.getId()).payloadJson(null).build());
        riderMapper.decreaseActiveTasks(rider.getId(), 0);
        BigDecimal amount = incomeAmount(task);
        RiderIncomeLedger ledger = RiderIncomeLedger.builder()
                .riderId(rider.getId()).taskId(task.getId()).orderId(task.getOrderId())
                .type("DELIVERY_FEE").amount(amount)
                .description("配送费结算 订单" + task.getOrderNumber()).build();
        int inserted = incomeMapper.insertIgnore(ledger);
        if (inserted > 0) {
            riderMapper.addBalance(rider.getId(), amount);
        } else {
            log.warn("骑手收入已入账，跳过重复结算 taskId={} riderId={}", taskId, rider.getId());
        }
        return toTaskMap(taskMapper.getById(taskId), rider, false);
    }

    public Map<String, Object> reportException(Long taskId, String type, String remark) {
        Rider rider = authService.requireCurrentRider();
        DeliveryTask task = requireTask(taskId);
        requireOwner(task, rider);
        if (!EXCEPTION_TYPES.contains(type)) {
            throw new OrderBusinessException("异常类型不合法");
        }
        if (!"ACCEPTED".equals(task.getStatus()) && !"ARRIVED_STORE".equals(task.getStatus())
                && !"DELIVERING".equals(task.getStatus())) {
            throw new OrderBusinessException("当前任务状态不可上报异常");
        }
        DeliveryException ex = DeliveryException.builder()
                .taskId(taskId).orderId(task.getOrderId()).riderId(rider.getId())
                .type(type).remark(remark).status("OPEN").build();
        exceptionMapper.insert(ex);
        eventMapper.insert(DeliveryTaskEvent.builder()
                .taskId(taskId).orderId(task.getOrderId()).event("EXCEPTION")
                .riderId(rider.getId()).payloadJson(JSON.toJSONString(simplePayload("type", type, "remark", remark))).build());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", ex.getId());
        data.put("status", "OPEN");
        return data;
    }

    public List<DeliveryException> myExceptions() {
        Rider rider = authService.requireCurrentRider();
        return exceptionMapper.listByRider(rider.getId());
    }

    /** 用户端订单详情“配送进度”。 */
    public Map<String, Object> deliveryProgress(Long orderId, Long userId) {
        Orders order = orderMapper.getById(orderId);
        if (order == null || userId == null || (order.getUserId() != null && !order.getUserId().equals(userId))) {
            throw new OrderBusinessException("订单不存在或无权查看");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", orderId);
        data.put("orderNumber", order.getNumber());
        if (order.getStatus() != null && order.getStatus() == Orders.CANCELLED) {
            data.put("state", 4);
            data.put("status", "CANCELLED");
            data.put("statusText", order.getPayStatus() != null && order.getPayStatus() == Orders.REFUND
                    ? "订单已取消，已全额退款" : "订单已取消");
            data.put("cancelReason", order.getCancelReason());
            return data;
        }
        DeliveryTask task = taskMapper.getByOrderId(orderId);
        if (task == null) {
            data.put("state", 0);
            data.put("status", "PENDING");
            data.put("statusText", "等待商家接单");
            return data;
        }
        data.put("state", stateOf(task.getStatus()));
        data.put("status", task.getStatus());
        data.put("statusText", statusText(task.getStatus()));
        data.put("etaMinutes", remainingEta(task));
        data.put("pickupAddress", task.getPickupAddr());
        data.put("dropAddress", task.getDropAddr());
        data.put("pickupLat", task.getPickupLat());
        data.put("pickupLng", task.getPickupLng());
        data.put("dropLat", task.getDropLat());
        data.put("dropLng", task.getDropLng());
        data.put("calledAt", RiderTime.fmt(task.getCalledAt()));
        data.put("acceptedAt", RiderTime.fmt(task.getAcceptedAt()));
        data.put("arrivedAt", RiderTime.fmt(task.getArrivedAt()));
        data.put("pickedUpAt", RiderTime.fmt(task.getPickedUpAt()));
        data.put("deliveredAt", RiderTime.fmt(task.getDeliveredAt()));
        data.put("cancelReason", task.getCancelReason());
        if (task.getRiderId() != null) {
            Rider rider = riderMapper.getById(task.getRiderId());
            if (rider != null) {
                data.put("riderId", rider.getId());
                data.put("riderName", rider.getName());
                data.put("riderPhone", maskPhone(rider.getPhone()));
            }
            RiderLocation loc = locationMapper.getByRiderId(task.getRiderId());
            if (loc != null) {
                data.put("riderLat", loc.getLat());
                data.put("riderLng", loc.getLng());
                data.put("riderLocationAt", RiderTime.fmt(loc.getUpdatedAt()));
            }
        }
        return data;
    }

    // ==================== 工具方法 ====================

    private void notifyNearbyRiders(DeliveryTask task, Store store) {
        try {
            List<Rider> riders = riderMapper.listOnlineByStore(task.getStoreId());
            for (Rider rider : riders) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("type", "NEW_TASK");
                payload.put("taskId", task.getId());
                payload.put("orderNumber", task.getOrderNumber());
                payload.put("storeId", task.getStoreId());
                payload.put("storeName", store == null ? null : store.getName());
                payload.put("distanceM", task.getDistanceM());
                payload.put("etaMinutes", task.getEtaMinutes());
                payload.put("deliveryFee", task.getDeliveryFee());
                riderWebSocketServer.sendToRider(rider.getId(), payload);
            }
        } catch (Exception e) {
            log.warn("新任务 WebSocket 推送失败: {}", e.getMessage());
        }
    }

    private DeliveryTask requireTask(Long taskId) {
        DeliveryTask task = taskMapper.getById(taskId);
        if (task == null) {
            throw new OrderBusinessException("任务不存在");
        }
        return task;
    }

    private void requireOwner(DeliveryTask task, Rider rider) {
        if (task.getRiderId() == null || !task.getRiderId().equals(rider.getId())) {
            throw new OrderBusinessException("无权操作该任务");
        }
    }

    private String buildAddress(AddressBook ab, Orders order) {
        if (ab != null) {
            StringBuilder sb = new StringBuilder();
            append(sb, ab.getProvinceName());
            append(sb, ab.getCityName());
            append(sb, ab.getDistrictName());
            append(sb, ab.getDetail());
            if (sb.length() > 0) {
                return sb.toString();
            }
        }
        if (order.getAddress() != null && !order.getAddress().isEmpty()) {
            return order.getAddress();
        }
        return "收货地址待确认";
    }

    private void append(StringBuilder sb, String part) {
        if (part != null && !part.isEmpty()) {
            if (sb.length() > 0 && !Character.isWhitespace(sb.charAt(sb.length() - 1))) {
                sb.append(' ');
            }
            sb.append(part.trim());
        }
    }

    private String itemsSummary(Long orderId) {
        try {
            List<OrderDetail> details = orderDetailMapper.detailByOrderId(orderId);
            if (details == null || details.isEmpty()) {
                return null;
            }
            List<String> parts = new ArrayList<>();
            for (OrderDetail d : details) {
                String name = d.getName() == null ? "商品" : d.getName();
                int num = d.getNumber() == null ? 1 : d.getNumber();
                parts.add(name + "×" + num);
            }
            String joined = String.join("、", parts);
            return joined.length() > 480 ? joined.substring(0, 480) + "…" : joined;
        } catch (Exception e) {
            log.warn("生成商品摘要失败 orderId={} err={}", orderId, e.getMessage());
            return null;
        }
    }

    private BigDecimal offsetFor(Long orderId, int multiplier, int mod) {
        long v = orderId == null ? 0 : orderId;
        long n = (v * multiplier) % mod;
        if (n > mod / 2) {
            n -= mod;
        }
        return BigDecimal.valueOf(n).divide(new BigDecimal("1000"), 7, RoundingMode.HALF_UP);
    }

    private int distanceMeters(BigDecimal lat1, BigDecimal lng1, BigDecimal lat2, BigDecimal lng2) {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) {
            return 1200;
        }
        double r = 6371000d;
        double p1 = Math.toRadians(lat1.doubleValue());
        double p2 = Math.toRadians(lat2.doubleValue());
        double dp = Math.toRadians(lat2.subtract(lat1).doubleValue());
        double dl = Math.toRadians(lng2.subtract(lng1).doubleValue());
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return (int) Math.round(r * c);
    }

    private int etaMinutes(int distanceM) {
        BigDecimal speed = riderProperties.getAvgSpeedKmh() == null || riderProperties.getAvgSpeedKmh().compareTo(BigDecimal.ZERO) <= 0
                ? new BigDecimal("18") : riderProperties.getAvgSpeedKmh();
        double minutes = (distanceM / 1000.0) / speed.doubleValue() * 60.0;
        return (int) Math.ceil(minutes) + riderProperties.getPrepWaitMinutes() + riderProperties.getEtaBufferMinutes();
    }

    private BigDecimal incomeAmount(DeliveryTask task) {
        BigDecimal amount = riderProperties.getBaseFee() == null ? new BigDecimal("3.00") : riderProperties.getBaseFee();
        if (task.getDistanceM() != null) {
            BigDecimal km = BigDecimal.valueOf(task.getDistanceM()).divide(new BigDecimal("1000"), 4, RoundingMode.HALF_UP);
            BigDecimal distFee = km.multiply(riderProperties.getPerKmFee() == null ? new BigDecimal("1.00") : riderProperties.getPerKmFee());
            BigDecimal cap = riderProperties.getMaxDistanceFee() == null ? new BigDecimal("10.00") : riderProperties.getMaxDistanceFee();
            if (distFee.compareTo(cap) > 0) {
                distFee = cap;
            }
            amount = amount.add(distFee);
        }
        if (riderProperties.getBonus() != null) {
            amount = amount.add(riderProperties.getBonus());
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private int remainingEta(DeliveryTask task) {
        if (task.getEtaMinutes() == null) {
            return 0;
        }
        if ("DELIVERED".equals(task.getStatus()) || "CANCELLED".equals(task.getStatus())) {
            return 0;
        }
        if (task.getAcceptedAt() == null) {
            return task.getEtaMinutes();
        }
        long elapsed = Duration.between(task.getAcceptedAt(), LocalDateTime.now()).toMinutes();
        return (int) Math.max(0, task.getEtaMinutes() - elapsed);
    }

    private int stateOf(String status) {
        if ("WAIT_CALL".equals(status)) return 0;
        if ("PENDING".equals(status)) return 0;
        if ("ACCEPTED".equals(status)) return 1;
        if ("ARRIVED_STORE".equals(status)) return 2;
        if ("DELIVERING".equals(status)) return 3;
        if ("CANCELLED".equals(status)) return 4;
        if ("DELIVERED".equals(status)) return 5;
        return 0;
    }

    public String statusText(String status) {
        if ("WAIT_CALL".equals(status)) return "商家已接单，备餐中";
        if ("PENDING".equals(status)) return "等待骑手接单";
        if ("ACCEPTED".equals(status)) return "骑手已接单，正在前往商家";
        if ("ARRIVED_STORE".equals(status)) return "骑手已到店，等待取餐";
        if ("DELIVERING".equals(status)) return "配送中";
        if ("DELIVERED".equals(status)) return "已送达";
        if ("CANCELLED".equals(status)) return "已取消";
        return status;
    }

    private Map<String, Object> toTaskMap(DeliveryTask t, Rider rider, boolean masked) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("orderId", t.getOrderId());
        m.put("orderNumber", t.getOrderNumber());
        m.put("storeId", t.getStoreId());
        m.put("riderId", t.getRiderId());
        Store taskStore = t.getStoreId() == null ? null : storeMapper.getById(t.getStoreId());
        m.put("storeName", taskStore == null ? null : taskStore.getName());
        m.put("storePhone", taskStore == null ? null : taskStore.getPhone());
        m.put("pickupAddr", t.getPickupAddr());
        m.put("pickupLat", t.getPickupLat());
        m.put("pickupLng", t.getPickupLng());
        m.put("dropAddr", masked ? maskAddress(t.getDropAddr()) : t.getDropAddr());
        m.put("dropLat", masked ? null : t.getDropLat());
        m.put("dropLng", masked ? null : t.getDropLng());
        m.put("customerName", masked ? null : t.getCustomerName());
        m.put("customerPhone", masked ? null : t.getCustomerPhone());
        m.put("remark", masked ? null : t.getRemark());
        m.put("itemsSummary", masked ? null : t.getItemsSummary());
        m.put("distanceM", t.getDistanceM());
        m.put("etaMinutes", t.getEtaMinutes());
        m.put("deliveryFee", t.getDeliveryFee());
        m.put("status", t.getStatus());
        m.put("statusText", statusText(t.getStatus()));
        m.put("calledAt", RiderTime.fmt(t.getCalledAt()));
        m.put("acceptedAt", RiderTime.fmt(t.getAcceptedAt()));
        m.put("arrivedAt", RiderTime.fmt(t.getArrivedAt()));
        m.put("pickedUpAt", RiderTime.fmt(t.getPickedUpAt()));
        m.put("deliveredAt", RiderTime.fmt(t.getDeliveredAt()));
        m.put("cancelledAt", RiderTime.fmt(t.getCancelledAt()));
        m.put("cancelReason", t.getCancelReason());
        m.put("createdAt", RiderTime.fmt(t.getCreatedAt()));
        if (rider != null) {
            m.put("riderName", rider.getName());
            m.put("riderPhone", maskPhone(rider.getPhone()));
        }
        return m;
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null ? null : "****";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    public static String maskAddress(String addr) {
        if (addr == null) {
            return null;
        }
        String trimmed = addr.trim();
        if (trimmed.isEmpty()) {
            return trimmed;
        }
        String[] parts = trimmed.split("\\s+");
        if (parts.length >= 2) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length - 1; i++) {
                if (i > 0) {
                    sb.append(' ');
                }
                sb.append(parts[i]);
            }
            sb.append(" ****");
            return sb.toString();
        }
        if (trimmed.length() <= 4) {
            return trimmed.substring(0, Math.max(0, trimmed.length() - 1)) + "**";
        }
        return trimmed.substring(0, Math.min(6, trimmed.length())) + "****";
    }

    private Map<String, Object> simplePayload(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
