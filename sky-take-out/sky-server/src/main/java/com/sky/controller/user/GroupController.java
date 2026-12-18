package com.sky.controller.user;

import com.sky.dto.GroupOrderDTO;
import com.sky.dto.GroupPayDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.GroupService;
import com.sky.vo.GroupOrderVO;
import com.sky.vo.GroupSetmealVO;
import com.sky.vo.VoucherVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController("userGroupController")
@RequestMapping("/user/group")
@Slf4j
public class GroupController {

    @Autowired
    private GroupService groupService;

    @GetMapping("/setmeal/page")
    public Result<PageResult> page(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "10") int pageSize,
                                   @RequestParam(required = false) String name) {
        return Result.success(groupService.pageQuery(page, pageSize, name));
    }

    @GetMapping("/setmeal/{id}")
    public Result<GroupSetmealVO> detail(@PathVariable Long id) {
        return Result.success(groupService.getDetail(id));
    }

    @PostMapping("/order")
    public Result<GroupOrderVO> create(@RequestBody GroupOrderDTO dto) {
        return Result.success(groupService.createOrder(dto));
    }

    @PostMapping("/order/pay")
    public Result<GroupOrderVO> pay(@RequestBody GroupPayDTO dto) {
        return Result.success(groupService.pay(dto.getOrderNumber()));
    }

    @PutMapping("/order/cancel/{orderNumber}")
    public Result<GroupOrderVO> cancel(@PathVariable String orderNumber) {
        return Result.success(groupService.cancelOrder(orderNumber));
    }

    @GetMapping("/voucher/order/{orderId}")
    public Result<VoucherVO> voucherByOrder(@PathVariable Long orderId) {
        return Result.success(groupService.getVoucherByOrderId(orderId));
    }

    @GetMapping("/voucher/list")
    public Result<List<VoucherVO>> myVouchers(@RequestParam(required = false) String status) {
        return Result.success(groupService.myVouchers(status));
    }

    @GetMapping("/order/count")
    public Result<Integer> myGroupOrderCount() {
        return Result.success(groupService.countMyGroupOrders());
    }
}
