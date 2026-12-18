package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.agent.mapper.AgentRunMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.github.xiaoymin.knife4j.core.util.CollectionUtils;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.*;
import com.sky.entity.*;
import com.sky.exception.AddressBookBusinessException;
import com.sky.exception.DeletionNotAllowedException;
import com.sky.exception.OrderBusinessException;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.exception.StoreAccessException;
import com.sky.mapper.*;
import com.sky.result.PageResult;
import com.sky.server.WebSocketServer;
import com.sky.service.CouponService;
import com.sky.service.OrderService;
import com.sky.rider.entity.DeliveryTask;
import com.sky.rider.mapper.DeliveryTaskMapper;
import com.sky.rider.service.RiderTaskService;
import com.sky.utils.WeChatPayUtil;
import com.sky.vo.OrderPaymentVO;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.message.Message;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.SortParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class OrderServiceImpl implements OrderService {
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private AgentRunMapper agentRunMapper;
    @Autowired
    private com.sky.mapper.StoreMapper storeMapper;
    @Autowired
    private WeChatPayUtil weChatPayUtil;
    @Autowired
    private WebSocketServer webSocketServer;
    @Autowired
    private CouponService couponService;
    @Autowired
    private RiderTaskService riderTaskService;
    @Autowired
    private DeliveryTaskMapper deliveryTaskMapper;

    @Override
    @org.springframework.transaction.annotation.Transactional
    public OrderSubmitVO submit(OrdersSubmitDTO ordersSubmitDTO) {
        //判断地址是否为空AddressBook
        AddressBook addressBook=addressBookMapper.getById(ordersSubmitDTO.getAddressBookId());
        if(addressBook==null){
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }

        //判断购物车是否为空
        Long userId=BaseContext.getCurrentId();
        if (addressBook.getUserId() != null && !addressBook.getUserId().equals(userId)) {
            throw new AddressBookBusinessException("收货地址不属于当前用户");
        }
        Long storeId = ordersSubmitDTO.getStoreId() == null ? 1L : ordersSubmitDTO.getStoreId();
        com.sky.entity.Store store = storeMapper.getById(storeId);
        if (store == null || store.getStatus() == null || store.getStatus() != 1) {
            throw new OrderBusinessException("门店不存在或已停用");
        }
        if (store.getBusinessStatus() != null && store.getBusinessStatus() != 1) {
            throw new OrderBusinessException("门店休息中，暂不接单");
        }
        ShoppingCart shoppingCart=new ShoppingCart();
        shoppingCart.setUserId(userId);
        shoppingCart.setStoreId(storeId);
        List<ShoppingCart> shoppingCarts=shoppingCartMapper.list(shoppingCart);
        if(shoppingCarts==null || shoppingCarts.size()==0){
            throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }

        // 金额只由服务端计算，不信任前端 amount
        BigDecimal goodsAmount = BigDecimal.ZERO;
        int quantity = 0;
        for (ShoppingCart cart : shoppingCarts) {
            int number = cart.getNumber() == null ? 1 : cart.getNumber();
            BigDecimal price = cart.getAmount() == null ? BigDecimal.ZERO : cart.getAmount();
            goodsAmount = goodsAmount.add(price.multiply(BigDecimal.valueOf(number)));
            quantity += number;
        }
        if (store.getMinDeliveryAmount() != null && goodsAmount.compareTo(store.getMinDeliveryAmount()) < 0) {
            throw new OrderBusinessException("未达到门店起送金额 ¥" + store.getMinDeliveryAmount());
        }
        BigDecimal deliveryFee = store.getDeliveryFee() == null ? BigDecimal.ZERO : store.getDeliveryFee();
        BigDecimal packingFee = store.getPackingFee() == null ? BigDecimal.ZERO : store.getPackingFee()
                .multiply(BigDecimal.valueOf(quantity));
        BigDecimal totalAmount = goodsAmount.add(deliveryFee).add(packingFee);
        BigDecimal discountAmount = BigDecimal.ZERO;
        Long userCouponId = ordersSubmitDTO.getUserCouponId();
        if (userCouponId != null) {
            Map<String, Object> coupon = couponService.lock(userCouponId, userId, storeId, goodsAmount);
            discountAmount = new BigDecimal(String.valueOf(coupon.get("amount")));
            if (discountAmount.compareTo(totalAmount) > 0) {
                discountAmount = totalAmount;
            }
        }
        BigDecimal payAmount = totalAmount.subtract(discountAmount).max(BigDecimal.ZERO);

        //插入一条菜品数据
        Orders orders=new Orders();

        BeanUtils.copyProperties(ordersSubmitDTO,orders,"packAmount");
        orders.setOrderTime(LocalDateTime.now());
        orders.setPayStatus(Orders.UN_PAID);
        orders.setStatus(Orders.PENDING_PAYMENT);
        orders.setNumber(String.valueOf(System.currentTimeMillis()));
        orders.setPhone(addressBook.getPhone());
        orders.setConsignee(addressBook.getConsignee());
        orders.setUserId(userId);
        orders.setStoreId(storeId);
        orders.setPackAmount(quantity);
        orders.setTotalAmount(totalAmount);
        orders.setDiscountAmount(discountAmount);
        orders.setAmount(payAmount);
        orders.setUserCouponId(userCouponId);

        orderMapper.insert(orders);
        couponService.markUsed(userCouponId, userId, orders.getId());

        //插入n条订单数据
        List<OrderDetail> orderDetailList=new ArrayList<>();
        for(ShoppingCart cart:shoppingCarts){
            OrderDetail  orderDetail=new OrderDetail();
            BeanUtils.copyProperties(cart,orderDetail);
            orderDetail.setOrderId(orders.getId());
            orderDetailList.add(orderDetail);
        }
        orderMapper.insertBatch(orderDetailList);

        //删除当前门店购物车数据
        shoppingCartMapper.deleteByUserAndStore(userId, storeId);

        OrderSubmitVO orderSubmitVO=OrderSubmitVO.builder().
                id(orders.getId()).orderNumber(orders.getNumber()).
                orderAmount(orders.getAmount()).
                orderTime(orders.getOrderTime()).
                build();
        return orderSubmitVO;
    }


    // ... existing code ...


    @Override
    public OrderPaymentVO payment(OrdersPaymentDTO ordersPaymentDTO) throws Exception {
        // 当前登录用户id
        Long userId = BaseContext.getCurrentId();
        User user = userMapper.getById(userId);

        // 调用微信支付接口，生成预支付交易单（原逻辑已注释）
    /*
        JSONObject jsonObject = weChatPayUtil.pay(
            ordersPaymentDTO.getOrderNumber(), // 商户订单号
            new BigDecimal(0.01), // 支付金额，单位 元
            "苍穹外卖订单", // 商品描述
            user.getOpenid() // 微信用户的openid
        );
    */
        // 模拟微信支付返回结果（硬编码空对象）
        JSONObject jsonObject = new JSONObject();

        // 校验订单状态：若返回码为"ORDERPAID"则抛出"订单已支付"异常,"code" 是状态码
        if (jsonObject.getString("code") != null && jsonObject.getString("code").equals("ORDERPAID")) {
            throw new OrderBusinessException("该订单已支付");
        }

        // 将返回结果转换为OrderPaymentVO，并设置packageStr字段

        //把微信支付返回的 JSON 数据，转换成 Java 对象（OrderPaymentVO）
        OrderPaymentVO vo = jsonObject.toJavaObject(OrderPaymentVO.class);
        //单独把 JSON 里的package字段，设置到OrderPaymentVO的packageStr属性中
        vo.setPackageStr(jsonObject.getString("package"));


        Orders ordersDB = orderMapper.getByNumber(ordersPaymentDTO.getOrderNumber());
        Map map=new HashMap<>();
        map.put("type",1);
        map.put("orderId",ordersDB.getId());
        map.put("content","订单号"+ordersPaymentDTO.getOrderNumber());
        String json=JSON.toJSONString(map);
        log.info("========== 支付成功回调开始 ==========");
        webSocketServer.sendToAllClient(json);

        log.info("========== 支付成功回调结束 ==========");
        return vo;
    }

// ... existing code ...


//订单支付成功，修改订单状态
    @Override
    public void paySuccess(String outTradeNo) {

        // 根据订单号查询订单
        Orders ordersDB = orderMapper.getByNumber(outTradeNo);
        if (ordersDB == null) {
            throw new OrderBusinessException("订单不存在");
        }
        Long currentUserId = BaseContext.getCurrentId();
        if (currentUserId != null && ordersDB.getUserId() != null && !currentUserId.equals(ordersDB.getUserId())) {
            throw new OrderBusinessException("无权支付该订单");
        }
        if (ordersDB.getStatus() == null || ordersDB.getStatus() != Orders.PENDING_PAYMENT) {
            throw new OrderBusinessException("订单当前状态不可支付");
        }

        // 根据订单id更新订单的状态、支付方式、支付状态、结账时间
        Orders orders = Orders.builder()
                .id(ordersDB.getId())
                .status(Orders.TO_BE_CONFIRMED)
                .payStatus(Orders.PAID)
                .checkoutTime(LocalDateTime.now())
                .build();

        orderMapper.update(orders);


    }

    @Override
    public PageResult page(int page, int pageSize, Integer status, Long storeId) {
        PageHelper.startPage(page, pageSize);

        //封装OrdersPageQueryDTO传入mapper进行查询,获取pageresult的total
        OrdersPageQueryDTO ordersPageQueryDTO = new OrdersPageQueryDTO();
        Long userId = BaseContext.getCurrentId();
        ordersPageQueryDTO.setUserId(userId);
        ordersPageQueryDTO.setStatus(status);
        ordersPageQueryDTO.setStoreId(storeId);

        Page<Orders> pages = orderMapper.pageQuery(ordersPageQueryDTO);
        //封装ordervo集合返回,根据pages集合来遍历
        List<OrderVO> list = new ArrayList<>();
        if (pages != null && pages.size() > 0) {
            for (Orders orders : pages) {
                OrderVO orderVO = new OrderVO();
                Long orderId = orders.getId();
                List<OrderDetail> orderDetailList = orderDetailMapper.getDetailById(orderId);

                BeanUtils.copyProperties(orders, orderVO);
                orderVO.setOrderDetailList(orderDetailList);
                if (orders.getStoreId() != null) {
                    com.sky.entity.Store store = storeMapper.getById(orders.getStoreId());
                    if (store != null) orderVO.setStoreName(store.getName());
                }
                populateDeliveryInfo(orderVO, orderId);
                list.add(orderVO);
            }
        }
        return new PageResult(pages.getTotal(),list);
    }

    public OrderVO details(Long id) {
        // 根据id查询订单
        Orders orders = orderMapper.getById(id);
        if (orders == null || !orders.getUserId().equals(BaseContext.getCurrentId())) {
            throw new OrderBusinessException("无权查看该订单");
        }

        // 查询该订单对应的菜品/套餐明细
        List<OrderDetail> orderDetailList = orderDetailMapper.getDetailById(orders.getId());

        // 将该订单及其详情封装到OrderVO并返回
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(orders, orderVO);
        orderVO.setOrderDetailList(orderDetailList);
        if (orders.getStoreId() != null) {
            com.sky.entity.Store store = storeMapper.getById(orders.getStoreId());
            if (store != null) orderVO.setStoreName(store.getName());
        }
        populateDeliveryInfo(orderVO, orders.getId());

        return orderVO;
    }

    @Override
    @Transactional
    public void userCancelById(Long id) throws Exception {
        //判断orders是否存在
        Orders ordersDB=orderMapper.getById(id);
        if (ordersDB==null){
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        Long userId = BaseContext.getCurrentId();
        if (ordersDB.getUserId() != null && !ordersDB.getUserId().equals(userId)) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 待接单且已支付：用户取消 = 直接退款
        if (ordersDB.getStatus().equals(Orders.TO_BE_CONFIRMED)
                && ordersDB.getPayStatus() != null && ordersDB.getPayStatus() == Orders.PAID) {
            int rows = orderMapper.userCancelAndRefund(id, userId, "商家未接单，用户取消并退款");
            if (rows == 0) throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
            agentRunMapper.insertDirectRefund(id, userId, ordersDB.getStoreId(), ordersDB.getAmount(), "商家未接单，用户取消并退款");
            couponService.restoreByOrder(id);
            riderTaskService.cancelByOrder(id, "商家未接单，用户取消并退款");
            return;
        }
        //判断是否付款完
        if (ordersDB.getStatus()>2){
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        Orders orders=new Orders();
        orders.setId(ordersDB.getId());
        //判断是否待接单
        if (ordersDB.getStatus().equals(Orders.TO_BE_CONFIRMED)){
            orders.setPayStatus(Orders.CANCELLED);
        }
        orders.setCancelTime(LocalDateTime.now());
        orders.setStatus(Orders.CANCELLED);
        orders.setCancelReason("客户取消订单");
        orderMapper.update(orders);
        couponService.restoreByOrder(id);
        riderTaskService.cancelByOrder(id, "客户取消订单");
    }

    @Override
    public void repetition(Long id) {
        //获取用户userId
        Long userId=BaseContext.getCurrentId();
        Orders source = orderMapper.getById(id);
        if (source == null || !userId.equals(source.getUserId())) {
            throw new OrderBusinessException("订单不存在或无权操作");
        }
        // 再来一单由后端清空该门店旧购物车，避免前端清空失败导致重复累加
        Long storeId = source.getStoreId() == null ? 1L : source.getStoreId();
        shoppingCartMapper.deleteByUserAndStore(userId, storeId);
        //获取菜品表order_detail中的菜品List集合
        List<OrderDetail> orderDetailList=orderDetailMapper.getDetailById(id);
        //定义购物车集合shoppingcast,将菜品表集合存放到购物车中
        List<ShoppingCart> shoppingCartList=new ArrayList<>();
        for (OrderDetail orderDetail:orderDetailList){
            ShoppingCart shoppingCart=new ShoppingCart();
            BeanUtils.copyProperties(orderDetail,shoppingCart,"id");
            shoppingCart.setUserId(userId);
            shoppingCart.setStoreId(storeId);
            shoppingCart.setCreateTime(LocalDateTime.now());
            shoppingCartList.add(shoppingCart);
        }
        //更新购物车数据库
        shoppingCartMapper.insertBatch(shoppingCartList);
    }

    @Override
    public OrderVO adminDetails(Long id) {
        Orders orders = getOwnedOrder(id);
        List<OrderDetail> orderDetailList = orderDetailMapper.getDetailById(orders.getId());
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(orders, orderVO);
        orderVO.setOrderDetailList(orderDetailList);
        populateDeliveryInfo(orderVO, orders.getId());
        return orderVO;
    }

    @Override
    public PageResult conditionSearch(OrdersPageQueryDTO ordersPageQueryDTO) {
        ordersPageQueryDTO.setStoreId(requireStoreId());
        PageHelper.startPage(ordersPageQueryDTO.getPage(),ordersPageQueryDTO.getPageSize());

        Page<Orders> page=orderMapper.pageQuery(ordersPageQueryDTO);

        List<OrderVO> orderVOList=new ArrayList<>();
        List<Orders> ordersList=page.getResult();

        //封装vo
        if (!CollectionUtils.isEmpty(ordersList)){
            for (Orders orders:ordersList){
                OrderVO orderVO=new OrderVO();
                BeanUtils.copyProperties(orders,orderVO);
                String orderDish=getOrderDishesStr(orders);
                orderVO.setOrderDishes(orderDish);
                populateDeliveryInfo(orderVO, orders.getId());
                orderVOList.add(orderVO);
            }
        }
        //返回pageresult
        return new PageResult(page.getTotal(),orderVOList);
    }

    private String getOrderDishesStr(Orders orders){
        List<OrderDetail> orderDetailList=orderDetailMapper.getDetailById(orders.getId());
        List<String> orderDetail=orderDetailList.stream().map(x->{
            String orderDish = x.getName() + "*" + x.getNumber() + ";";
            return orderDish;
        }).collect(Collectors.toList());
        return String.join("", orderDetail);
    }

    @Override
    public OrderStatisticsVO statistics() {
        Long storeId = requireStoreId();
        //待接单
        Integer toBeConfirmed =orderMapper.countStatus(storeId, Orders.TO_BE_CONFIRMED);
        //已接单
        Integer confirmed =orderMapper.countStatus(storeId, Orders.CONFIRMED);
        //派送中
        Integer deliveryInProgress =orderMapper.countStatus(storeId, Orders.DELIVERY_IN_PROGRESS);

        OrderStatisticsVO orderStatisticsVO=new OrderStatisticsVO();
        orderStatisticsVO.setToBeConfirmed(toBeConfirmed);
        orderStatisticsVO.setConfirmed(confirmed);
        orderStatisticsVO.setDeliveryInProgress(deliveryInProgress);
        return orderStatisticsVO;
    }

    @Override
    @Transactional
    public void confirm(OrdersConfirmDTO ordersConfirmDTO) {
        Long storeId = requireStoreId();
        Orders ordersDB = getOwnedOrder(ordersConfirmDTO.getId());
        if (ordersDB.getStatus() == null || !ordersDB.getStatus().equals(Orders.TO_BE_CONFIRMED)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        if (ordersDB.getPayStatus() == null || ordersDB.getPayStatus() != Orders.PAID) {
            throw new OrderBusinessException("订单未支付，不能接单");
        }
        if (agentRunMapper.countPendingRefundByOrder(ordersDB.getId()) > 0) {
            throw new OrderBusinessException("该订单有待审核的退款申请，暂不能接单");
        }
        int rows = orderMapper.confirmOrder(ordersDB.getId(), storeId);
        if (rows == 0) {
            throw new OrderBusinessException("订单状态已变化，请刷新后重试");
        }
        Orders confirmed = orderMapper.getById(ordersDB.getId());
        if (confirmed != null) {
            riderTaskService.createTaskForOrder(confirmed);
        }
    }

    @Override
    @Transactional
    public void callRider(Long id) {
        Orders order = getOwnedOrder(id);
        if (deliveryTaskMapper.getByOrderId(id) == null) {
            riderTaskService.createTaskForOrder(order);
        }
        riderTaskService.callRider(id);
    }

    @Override
    @Transactional
    public void rejection(OrdersRejectionDTO ordersRejectionDTO) {
        Orders ordersDB = getOwnedOrder(ordersRejectionDTO.getId());
        if (ordersDB == null || ordersDB.getStatus() == null
                || !ordersDB.getStatus().equals(Orders.TO_BE_CONFIRMED)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        if (ordersDB.getPayStatus() == null || ordersDB.getPayStatus() != Orders.PAID) {
            throw new OrderBusinessException("订单未支付，不能拒单");
        }
        String reason = ordersRejectionDTO.getRejectionReason() == null
                ? "" : ordersRejectionDTO.getRejectionReason().trim();
        if (reason.isEmpty()) {
            reason = "商家拒单";
        }
        if (reason.length() > 180) {
            reason = reason.substring(0, 180);
        }
        int rows = orderMapper.merchantRejectWithRefund(ordersDB.getId(), reason);
        if (rows == 0) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        agentRunMapper.insertMerchantDirectRefund(ordersDB.getId(), ordersDB.getUserId(),
                ordersDB.getStoreId(), ordersDB.getAmount(), reason, "MERCHANT", "商家拒单：" + reason);
        couponService.restoreByOrder(ordersDB.getId());
        riderTaskService.cancelByOrder(ordersDB.getId(), reason);
    }

    @Override
    @Transactional
    public void cancel(OrdersCancelDTO ordersCancelDTO) {
        Orders ordersDB = getOwnedOrder(ordersCancelDTO.getId());
        if (ordersDB == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        Integer status = ordersDB.getStatus();
        if (status == null || status == Orders.CANCELLED || status == Orders.COMPLETED) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        String reason = ordersCancelDTO.getCancelReason() == null
                ? "" : ordersCancelDTO.getCancelReason().trim();
        if (reason.isEmpty()) {
            reason = "商家取消订单";
        }
        if (reason.length() > 180) {
            reason = reason.substring(0, 180);
        }
        if (ordersDB.getPayStatus() != null && ordersDB.getPayStatus() == Orders.PAID) {
            int taskResult = riderTaskService.cancelByOrder(ordersDB.getId(), reason);
            if (taskResult < 0) {
                throw new OrderBusinessException("骑手已送达，订单无法取消");
            }
            int rows = orderMapper.cancelPaidWithRefund(ordersDB.getId(), reason);
            if (rows == 0) {
                throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
            }
            agentRunMapper.insertMerchantDirectRefund(ordersDB.getId(), ordersDB.getUserId(),
                    ordersDB.getStoreId(), ordersDB.getAmount(), reason, "MERCHANT",
                    "商家取消订单：" + reason);
            couponService.restoreByOrder(ordersDB.getId());
            agentRunMapper.rejectPendingRefundsByOrder(ordersDB.getId(), "SYSTEM",
                    "订单已取消，退款申请自动失效");
        } else if (status == Orders.PENDING_PAYMENT) {
            int rows = orderMapper.cancelUnpaidWithRefund(ordersDB.getId(), ordersDB.getStoreId(), reason);
            if (rows == 0) {
                throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
            }
            couponService.restoreByOrder(ordersDB.getId());
        } else {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
    }

    @Override
    public void delivery(Long id) {
        getOwnedOrder(id);
        throw new OrderBusinessException("订单配送状态由骑手端驱动，商家端不再手动派送");
    }

    @Override
    public void complete(Long id) {
        getOwnedOrder(id);
        throw new OrderBusinessException("订单完成由骑手送达驱动，商家端不再手动完成");
    }

    @Override
    public void reminder(Long id) {
        Orders ordersDB=orderMapper.getById(id);
        if (ordersDB==null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        if (ordersDB.getStatus().equals(Orders.PENDING_PAYMENT) ||
                ordersDB.getStatus().equals(Orders.CANCELLED) ||
                ordersDB.getStatus().equals(Orders.COMPLETED)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        Map map=new HashMap<>();
        map.put("type",2);
        map.put("orderId",ordersDB.getId());
        map.put("content","订单号"+ordersDB.getNumber());
        String json=JSON.toJSONString(map);

        webSocketServer.sendToAllClient(json);
        riderTaskService.reminderNotify(ordersDB.getId(), "订单号" + ordersDB.getNumber());

    }

    private void populateDeliveryInfo(OrderVO orderVO, Long orderId) {
        try {
            DeliveryTask task = deliveryTaskMapper.getByOrderId(orderId);
            if (task != null) {
                orderVO.setDeliveryTaskStatus(task.getStatus());
                orderVO.setDeliveryTaskStatusText(deliveryTaskStatusText(task.getStatus()));
                orderVO.setDeliveryCalledAt(task.getCalledAt());
            }
        } catch (Exception ignore) {
            // 配送任务信息只用于展示，查询失败不影响订单主流程
        }
    }

    private String deliveryTaskStatusText(String status) {
        if (status == null) return null;
        switch (status) {
            case DeliveryTask.WAIT_CALL: return "待呼叫骑手";
            case DeliveryTask.PENDING: return "等待骑手接单";
            case DeliveryTask.ACCEPTED: return "骑手已接单";
            case DeliveryTask.ARRIVED_STORE: return "骑手已到店";
            case DeliveryTask.DELIVERING: return "骑手配送中";
            case DeliveryTask.DELIVERED: return "已送达";
            case DeliveryTask.CANCELLED: return "已取消";
            default: return status;
        }
    }

    private Long requireStoreId() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new StoreAccessException("当前登录缺少门店上下文，请重新登录");
        }
        return storeId;
    }

    private Orders getOwnedOrder(Long id) {
        Orders orders = orderMapper.getById(id);
        if (orders == null || orders.getStoreId() == null || !orders.getStoreId().equals(requireStoreId())) {
            throw new StoreAccessException("无权操作其他门店的订单");
        }
        return orders;
    }
}
