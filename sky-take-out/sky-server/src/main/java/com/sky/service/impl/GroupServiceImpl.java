package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.context.BaseContext;
import com.sky.dto.GroupOrderDTO;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import com.sky.entity.SetmealDish;
import com.sky.entity.Voucher;
import com.sky.exception.OrderBusinessException;
import com.sky.mapper.GroupSetmealMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.SetmealDishMapper;
import com.sky.mapper.VoucherMapper;
import com.sky.result.PageResult;
import com.sky.service.DataScopeService;
import com.sky.service.GroupService;
import com.sky.service.RedisStockService;
import com.sky.utils.QrCodeUtil;
import com.sky.vo.GroupOrderVO;
import com.sky.vo.GroupSetmealVO;
import com.sky.vo.VoucherVO;
import com.sky.vo.VoucherVerifyLogVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
@Slf4j
public class GroupServiceImpl implements GroupService {

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    @Autowired
    private GroupSetmealMapper groupSetmealMapper;
    @Autowired
    private VoucherMapper voucherMapper;
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private SetmealDishMapper setmealDishMapper;
    @Autowired
    private RedisStockService redisStockService;
    @Autowired
    private DataScopeService dataScopeService;

    @Override
    public PageResult pageQuery(int page, int pageSize, String name) {
        // 必须在 PageHelper.startPage 之前解析范围：DataScopeService 会查询 store 表，
        // 若在 startPage 之后调用会被 PageHelper 当作分页目标，导致业务查询返回空结果。
        List<Long> storeIds = dataScopeService.isAdminContext() ? dataScopeService.storeIds() : null;
        PageHelper.startPage(page, pageSize);
        Page<GroupSetmealVO> p = groupSetmealMapper.pageQuery(name, 1, null, storeIds);
        return new PageResult(p.getTotal(), p.getResult());
    }

    @Override
    public GroupSetmealVO getDetail(Long id) {
        GroupSetmealVO vo = groupSetmealMapper.getById(id);
        if (vo == null) {
            throw new OrderBusinessException("团购套餐不存在");
        }
        if (dataScopeService.isAdminContext()) {
            dataScopeService.assertStoreAllowed(vo.getStoreId());
        }
        List<SetmealDish> dishes = setmealDishMapper.getSetmealId(id);
        vo.setDishes(dishes == null ? Collections.emptyList() : dishes);
        return vo;
    }

    @Override
    @Transactional
    public GroupOrderVO createOrder(GroupOrderDTO dto) {
        if (dto == null || dto.getSetmealId() == null) {
            throw new OrderBusinessException("请选择团购套餐");
        }
        int quantity = dto.getQuantity() == null ? 1 : dto.getQuantity();
        if (quantity < 1 || quantity > 20) {
            throw new OrderBusinessException("购买数量需在 1-20 之间");
        }
        GroupSetmealVO setmeal = groupSetmealMapper.getById(dto.getSetmealId());
        if (setmeal == null || setmeal.getStatus() == null || setmeal.getStatus() != 1) {
            throw new OrderBusinessException("团购套餐已下架");
        }
        long stockResult = 1L;
        boolean redisApplied = false;
        try {
            stockResult = redisStockService.tryDeduct(setmeal.getId(), quantity);
            if (stockResult == -1L) {
                redisStockService.initIfAbsent(setmeal.getId(), setmeal.getStock());
                stockResult = redisStockService.tryDeduct(setmeal.getId(), quantity);
            }
            redisApplied = stockResult == 1L;
        } catch (Exception e) {
            log.warn("Redis stock unavailable, fallback to DB, setmealId={}", setmeal.getId(), e);
            stockResult = 1L;
        }
        if (stockResult == 0L) {
            throw new OrderBusinessException("团购库存不足");
        }
        if (stockResult != 1L) {
            throw new OrderBusinessException("库存校验失败");
        }
        if (redisApplied) {
            registerStockRollbackOnFailure(setmeal.getId(), quantity);
        }

        int rows = groupSetmealMapper.decrementStock(setmeal.getId(), quantity);
        if (rows == 0) {
            throw new OrderBusinessException("团购库存不足");
        }

        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new OrderBusinessException("请先登录");
        }
        BigDecimal amount = setmeal.getPrice().multiply(BigDecimal.valueOf(quantity));
        Orders order = Orders.builder()
                .number("G" + LocalDateTime.now().format(NO_FORMAT) + String.format("%04d", ThreadLocalRandom.current().nextInt(10000)))
                .status(Orders.PENDING_PAYMENT)
                .storeId(setmeal.getStoreId() == null ? 1L : setmeal.getStoreId())
                .userId(userId)
                .addressBookId(0L)
                .bizType(2)
                .orderTime(LocalDateTime.now())
                .payMethod(1)
                .payStatus(Orders.UN_PAID)
                .amount(amount)
                .totalAmount(amount)
                .discountAmount(BigDecimal.ZERO)
                .remark(dto.getRemark())
                .phone("到店核销")
                .address("到店核销")
                .consignee("团购用户")
                .deliveryStatus(1)
                .packAmount(0)
                .tablewareNumber(0)
                .tablewareStatus(0)
                .build();
        orderMapper.insert(order);

        OrderDetail detail = OrderDetail.builder()
                .name(setmeal.getName())
                .image(setmeal.getImage())
                .orderId(order.getId())
                .setmealId(setmeal.getId())
                .number(quantity)
                .amount(setmeal.getPrice())
                .build();
        orderMapper.insertBatch(Collections.singletonList(detail));

        return GroupOrderVO.builder()
                .id(order.getId())
                .number(order.getNumber())
                .amount(amount)
                .status(order.getStatus())
                .payStatus(order.getPayStatus())
                .quantity(quantity)
                .setmealId(setmeal.getId())
                .setmealName(setmeal.getName())
                .orderTime(order.getOrderTime())
                .build();
    }

    /**
     * Redis 预扣成功后注册事务回调：数据库事务未提交（异常/回滚）就补回 Redis。
     */
    private void registerStockRollbackOnFailure(Long setmealId, int quantity) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    redisStockService.rollback(setmealId, quantity);
                }
            }
        });
    }

    @Override
    @Transactional
    public GroupOrderVO pay(String orderNumber) {
        Orders order = orderMapper.getByNumber(orderNumber);
        if (order == null || order.getBizType() == null || order.getBizType() != 2) {
            throw new OrderBusinessException("团购订单不存在");
        }
        if (order.getPayStatus() != null && order.getPayStatus() == 1) {
            Voucher existing = voucherMapper.getByOrderId(order.getId());
            return GroupOrderVO.builder()
                    .id(order.getId()).number(order.getNumber()).amount(order.getAmount())
                    .status(order.getStatus()).payStatus(order.getPayStatus())
                    .voucherCode(existing == null ? null : existing.getCode())
                    .voucherId(existing == null ? null : existing.getId())
                    .build();
        }
        List<OrderDetail> details = orderDetailMapper.getDetailById(order.getId());
        if (details == null || details.isEmpty() || details.get(0).getSetmealId() == null) {
            throw new OrderBusinessException("团购订单缺少套餐信息");
        }
        Long setmealId = details.get(0).getSetmealId();
        GroupSetmealVO setmeal = groupSetmealMapper.getById(setmealId);
        if (setmeal == null) {
            throw new OrderBusinessException("团购套餐不存在");
        }

        Orders update = Orders.builder()
                .id(order.getId())
                .status(Orders.TO_BE_CONFIRMED)
                .payStatus(Orders.PAID)
                .checkoutTime(LocalDateTime.now())
                .build();
        int paidRows = orderMapper.payGroupOrder(
                order.getId(), Orders.TO_BE_CONFIRMED, Orders.PAID, update.getCheckoutTime());
        if (paidRows == 0) {
            Orders latest = orderMapper.getById(order.getId());
            if (latest != null && Orders.PAID.equals(latest.getPayStatus())) {
                Voucher existing = voucherMapper.getByOrderId(order.getId());
                return GroupOrderVO.builder()
                        .id(latest.getId()).number(latest.getNumber()).amount(latest.getAmount())
                        .status(latest.getStatus()).payStatus(latest.getPayStatus())
                        .voucherCode(existing == null ? null : existing.getCode())
                        .voucherId(existing == null ? null : existing.getId())
                        .build();
            }
            throw new OrderBusinessException("订单已取消或状态已变更，支付失败");
        }

        Voucher voucher = issueVoucher(order, setmeal);
        return GroupOrderVO.builder()
                .id(order.getId()).number(order.getNumber()).amount(order.getAmount())
                .status(update.getStatus()).payStatus(update.getPayStatus())
                .quantity(details.get(0).getNumber()).setmealId(setmealId).setmealName(setmeal.getName())
                .voucherCode(voucher.getCode()).voucherId(voucher.getId())
                .orderTime(order.getOrderTime())
                .build();
    }

    @Override
    @Transactional
    public GroupOrderVO cancelOrder(String orderNumber) {
        Orders order = orderMapper.getByNumber(orderNumber);
        if (order == null || order.getBizType() == null || order.getBizType() != 2) {
            throw new OrderBusinessException("团购订单不存在");
        }
        Long userId = BaseContext.getCurrentId();
        if (userId == null || order.getUserId() == null || !userId.equals(order.getUserId())) {
            throw new OrderBusinessException("无权取消该订单");
        }
        return cancelInternal(order, "用户取消");
    }

    @Override
    @Transactional
    public GroupOrderVO cancelTimeoutOrder(String orderNumber) {
        Orders order = orderMapper.getByNumber(orderNumber);
        if (order == null || order.getBizType() == null || order.getBizType() != 2) {
            return null;
        }
        return cancelInternal(order, "超时未支付自动取消");
    }

    /**
     * 取消的核心：条件更新订单（幂等），再回补 DB 库存；Redis 库存等事务提交后再回补。
     */
    private GroupOrderVO cancelInternal(Orders order, String reason) {
        if (Orders.CANCELLED.equals(order.getStatus())) {
            List<OrderDetail> details = orderDetailMapper.getDetailById(order.getId());
            return buildCancelVO(order, details == null || details.isEmpty() ? null : details.get(0));
        }
        if (!Orders.PENDING_PAYMENT.equals(order.getStatus())
                || (order.getPayStatus() != null && order.getPayStatus() != 0)) {
            throw new OrderBusinessException("只有待支付订单可以取消");
        }

        List<OrderDetail> details = orderDetailMapper.getDetailById(order.getId());
        if (details == null || details.isEmpty() || details.get(0).getSetmealId() == null) {
            throw new OrderBusinessException("团购订单缺少套餐信息，无法取消");
        }
        OrderDetail detail = details.get(0);
        Long setmealId = detail.getSetmealId();
        int quantity = detail.getNumber() == null ? 1 : detail.getNumber();

        int rows = orderMapper.cancelPendingGroupOrder(order.getId(), reason);
        if (rows == 0) {
            Orders latest = orderMapper.getById(order.getId());
            if (latest != null && Orders.CANCELLED.equals(latest.getStatus())) {
                return buildCancelVO(latest, detail);
            }
            throw new OrderBusinessException("订单状态已变更，取消失败");
        }

        int restored = groupSetmealMapper.incrementStock(setmealId, quantity);
        if (restored == 0) {
            log.warn("group setmeal not found when restoring stock, setmealId={}", setmealId);
        }
        restoreRedisAfterCommit(setmealId, quantity);

        Orders latest = orderMapper.getById(order.getId());
        return buildCancelVO(latest == null ? order : latest, detail);
    }

    private GroupOrderVO buildCancelVO(Orders order, OrderDetail detail) {
        return GroupOrderVO.builder()
                .id(order.getId())
                .number(order.getNumber())
                .amount(order.getAmount())
                .status(order.getStatus())
                .payStatus(order.getPayStatus())
                .quantity(detail == null ? null : detail.getNumber())
                .setmealId(detail == null ? null : detail.getSetmealId())
                .setmealName(detail == null ? null : detail.getName())
                .orderTime(order.getOrderTime())
                .build();
    }

    private void restoreRedisAfterCommit(Long setmealId, int quantity) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    redisStockService.restoreIfPresent(setmealId, quantity);
                }
            });
        } else {
            redisStockService.restoreIfPresent(setmealId, quantity);
        }
    }

    private Voucher issueVoucher(Orders order, GroupSetmealVO setmeal) {
        LocalDateTime now = LocalDateTime.now();
        int days = setmeal.getValidDays() == null || setmeal.getValidDays() <= 0 ? 30 : setmeal.getValidDays();
        for (int i = 0; i < 5; i++) {
            Voucher voucher = Voucher.builder()
                    .code("G" + randomCode())
                    .setmealId(setmeal.getId())
                    .orderId(order.getId())
                    .userId(order.getUserId())
                    .storeId(setmeal.getStoreId() != null ? setmeal.getStoreId() : order.getStoreId())
                    .status("UNUSED")
                    .validStart(now)
                    .validEnd(now.plusDays(days))
                    .createdAt(now)
                    .build();
            try {
                voucherMapper.insert(voucher);
                return voucher;
            } catch (DuplicateKeyException e) {
                log.warn("团购券码冲突，重试：{}", voucher.getCode());
            }
        }
        throw new OrderBusinessException("团购券生成失败，请重试");
    }

    private String randomCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            sb.append(chars.charAt(ThreadLocalRandom.current().nextInt(chars.length())));
        }
        return sb.toString();
    }

    @Override
    public VoucherVO getVoucherByOrderId(Long orderId) {
        Voucher voucher = voucherMapper.getByOrderId(orderId);
        if (voucher == null) {
            return null;
        }
        return toVO(voucherMapper.getVOByCode(voucher.getCode()));
    }

    @Override
    public int countMyGroupOrders() {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            return 0;
        }
        Integer count = orderMapper.countGroupOrdersByUserId(userId);
        return count == null ? 0 : count;
    }

    @Override
    public List<VoucherVO> myVouchers(String status) {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new OrderBusinessException("请先登录");
        }
        PageHelper.startPage(1, 100);
        Page<VoucherVO> p = voucherMapper.pageQuery(userId, status);
        p.getResult().forEach(this::fillQr);
        return p.getResult();
    }

    @Override
    @Transactional
    public VoucherVO verify(String code, Long operatorId) {
        if (code == null || code.trim().isEmpty()) {
            throw new OrderBusinessException("请输入核销码");
        }
        String normalized = code.trim().toUpperCase();
        Voucher voucher = voucherMapper.getByCode(normalized);
        if (voucher == null) {
            logVerify(null, normalized, operatorId, "FAIL", "券码不存在");
            return verifyFail(normalized, "券码不存在");
        }
        if (dataScopeService.isAdminContext()) {
            dataScopeService.assertStoreAllowed(voucher.getStoreId());
        }
        VoucherVO vo = toVO(voucherMapper.getVOByCode(normalized));
        LocalDateTime now = LocalDateTime.now();
        if (!"UNUSED".equals(voucher.getStatus())) {
            vo.setMessage("USED".equals(voucher.getStatus()) ? "该券已核销" : "该券已失效");
            logVerify(voucher, normalized, operatorId, "FAIL", vo.getMessage());
            return vo;
        }
        if (voucher.getValidStart() != null && now.isBefore(voucher.getValidStart())) {
            vo.setMessage("该券未到可用时间");
            logVerify(voucher, normalized, operatorId, "FAIL", vo.getMessage());
            return vo;
        }
        if (voucher.getValidEnd() != null && now.isAfter(voucher.getValidEnd())) {
            voucherMapper.markExpired(now);
            vo.setMessage("该券已过期");
            logVerify(voucher, normalized, operatorId, "FAIL", vo.getMessage());
            return vo;
        }
        int rows = voucherMapper.markUsed(normalized, operatorId, now);
        if (rows == 0) {
            vo.setMessage("核销失败，该券可能已被使用");
            logVerify(voucher, normalized, operatorId, "FAIL", vo.getMessage());
            return vo;
        }
        vo.setStatus("USED");
        vo.setUsedAt(now);
        vo.setMessage("核销成功");
        logVerify(voucher, normalized, operatorId, "SUCCESS", "核销成功");
        return vo;
    }

    private void logVerify(Voucher voucher, String code, Long operatorId, String result, String message) {
        try {
            Long storeId = voucher != null && voucher.getStoreId() != null
                    ? voucher.getStoreId() : BaseContext.getStoreId();
            voucherMapper.insertVerifyLog(voucher == null ? null : voucher.getId(), code, storeId, operatorId, result, message);
        } catch (Exception e) {
            log.warn("voucher verify log write failed: {}", code, e);
        }
    }

    private VoucherVO verifyFail(String code, String message) {
        VoucherVO vo = new VoucherVO();
        vo.setCode(code);
        vo.setMessage(message);
        return vo;
    }

    @Override
    public PageResult adminVouchers(int page, int pageSize, String status, String keyword) {
        List<Long> storeIds = dataScopeService.storeIds();
        PageHelper.startPage(page, pageSize);
        Page<VoucherVO> p = voucherMapper.adminPage(status, keyword, storeIds);
        return new PageResult(p.getTotal(), p.getResult());
    }

    @Override
    public PageResult adminVerifyLogs(int page, int pageSize, String keyword) {
        List<Long> storeIds = dataScopeService.storeIds();
        PageHelper.startPage(page, pageSize);
        Page<VoucherVerifyLogVO> p = voucherMapper.pageVerifyLogs(keyword, storeIds);
        return new PageResult(p.getTotal(), p.getResult());
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new OrderBusinessException("状态值不合法");
        }
        GroupSetmealVO existing = groupSetmealMapper.getById(id);
        if (existing == null) {
            throw new OrderBusinessException("团购套餐不存在");
        }
        dataScopeService.assertStoreAllowed(existing.getStoreId());
        if (groupSetmealMapper.updateStatus(id, status) == 0) {
            throw new OrderBusinessException("团购套餐不存在");
        }
    }

    @Override
    public int expireVouchers() {
        return voucherMapper.markExpired(LocalDateTime.now());
    }

    private VoucherVO toVO(VoucherVO vo) {
        if (vo != null) {
            fillQr(vo);
        }
        return vo;
    }

    private void fillQr(VoucherVO vo) {
        if (vo == null || vo.getCode() == null) {
            return;
        }
        vo.setQrCode(QrCodeUtil.toBase64("zhenxiang://voucher/" + vo.getCode(), 320));
    }
}
