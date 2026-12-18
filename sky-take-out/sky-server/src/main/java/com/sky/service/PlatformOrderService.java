package com.sky.service;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.agent.entity.AgentRefundRequest;
import com.sky.agent.mapper.AgentRunMapper;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import com.sky.entity.Store;
import com.sky.entity.User;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.StoreMapper;
import com.sky.mapper.UserMapper;
import com.sky.result.PageResult;
import com.sky.review.entity.Review;
import com.sky.review.mapper.ReviewMapper;
import com.sky.vo.OrderVO;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台端全局订单查询。只有 PLATFORM_ADMIN 能通过 Controller 的权限注解访问。
 */
@Service
public class PlatformOrderService {

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private OrderDetailMapper orderDetailMapper;

    @Autowired
    private StoreMapper storeMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AgentRunMapper agentRunMapper;

    @Autowired
    private ReviewMapper reviewMapper;

    public PageResult page(OrdersPageQueryDTO dto) {
        if (dto.getPage() <= 0) {
            dto.setPage(1);
        }
        if (dto.getPageSize() <= 0) {
            dto.setPageSize(20);
        }
        PageHelper.startPage(dto.getPage(), dto.getPageSize());
        Page<Orders> page = orderMapper.pageQuery(dto);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Orders order : page) {
            rows.add(toRow(order, false));
        }
        return new PageResult(page.getTotal(), rows);
    }

    public Map<String, Object> detail(Long id) {
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new com.sky.exception.BaseException("订单不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("order", toRow(order, true));
        result.put("details", orderDetailMapper.getDetailById(id));

        Store store = order.getStoreId() == null ? null : storeMapper.getById(order.getStoreId());
        result.put("store", store);

        User user = order.getUserId() == null ? null : userMapper.getById(order.getUserId());
        if (user != null) {
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("id", user.getId());
            u.put("name", user.getName());
            u.put("phone", user.getPhone());
            u.put("avatar", user.getAvatar());
            result.put("user", u);
        }

        if (order.getUserId() != null) {
            result.put("refund", agentRunMapper.latestRefund(id, order.getUserId()));
        }
        Review review = reviewMapper.getByOrderId(id);
        if (review != null) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", review.getId());
            r.put("star", review.getStar());
            r.put("status", review.getStatus());
            r.put("content", review.getContent());
            r.put("anonymous", review.getAnonymous());
            r.put("createdAt", review.getCreatedAt());
            result.put("review", r);
        }
        return result;
    }

    private Map<String, Object> toRow(Orders order, boolean withDishes) {
        OrderVO vo = new OrderVO();
        BeanUtils.copyProperties(order, vo);
        Store store = order.getStoreId() == null ? null : storeMapper.getById(order.getStoreId());
        if (store != null) {
            vo.setStoreName(store.getName());
        }
        if (withDishes) {
            List<OrderDetail> details = orderDetailMapper.getDetailById(order.getId());
            StringBuilder sb = new StringBuilder();
            for (OrderDetail d : details) {
                if (sb.length() > 0) sb.append("、");
                sb.append(d.getName()).append("×").append(d.getNumber());
            }
            vo.setOrderDishes(sb.toString());
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", vo.getId());
        row.put("number", vo.getNumber());
        row.put("storeId", vo.getStoreId());
        row.put("storeName", vo.getStoreName());
        row.put("userId", vo.getUserId());
        row.put("consignee", vo.getConsignee());
        row.put("phone", vo.getPhone());
        row.put("address", vo.getAddress());
        row.put("amount", vo.getAmount());
        row.put("totalAmount", vo.getTotalAmount());
        row.put("discountAmount", vo.getDiscountAmount());
        row.put("status", vo.getStatus());
        row.put("payStatus", vo.getPayStatus());
        row.put("payMethod", vo.getPayMethod());
        row.put("orderTime", vo.getOrderTime());
        row.put("checkoutTime", vo.getCheckoutTime());
        row.put("remark", vo.getRemark());
        row.put("bizType", vo.getBizType());
        row.put("refundStatus", vo.getRefundStatus());
        row.put("refundTime", vo.getRefundTime());
        row.put("orderDishes", vo.getOrderDishes());
        return row;
    }
}
