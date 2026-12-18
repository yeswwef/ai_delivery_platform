package com.sky.service;

import com.sky.dto.GroupOrderDTO;
import com.sky.result.PageResult;
import com.sky.vo.GroupOrderVO;
import com.sky.vo.GroupSetmealVO;
import com.sky.vo.VoucherVO;

import java.util.List;

public interface GroupService {

    PageResult pageQuery(int page, int pageSize, String name);

    GroupSetmealVO getDetail(Long id);

    GroupOrderVO createOrder(GroupOrderDTO dto);

    GroupOrderVO pay(String orderNumber);

    /**
     * 用户取消待支付团购订单。
     */
    GroupOrderVO cancelOrder(String orderNumber);

    /**
     * 定时任务取消超时未支付团购订单（不校验登录用户）。
     */
    GroupOrderVO cancelTimeoutOrder(String orderNumber);

    VoucherVO getVoucherByOrderId(Long orderId);

    List<VoucherVO> myVouchers(String status);

    /** 当前登录用户团购订单数，用于个人中心统计。 */
    int countMyGroupOrders();

    VoucherVO verify(String code, Long operatorId);

    PageResult adminVouchers(int page, int pageSize, String status, String keyword);

    PageResult adminVerifyLogs(int page, int pageSize, String keyword);

    void updateStatus(Long id, Integer status);

    int expireVouchers();
}
