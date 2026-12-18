package com.sky.controller.user;


import com.sky.dto.OrdersPaymentDTO;
import com.sky.dto.OrdersSubmitDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.IdempotencyService;
import com.sky.service.OrderService;
import com.sky.vo.OrderPaymentVO;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import jakarta.websocket.server.PathParam;

@RestController("userOrderController")
@RequestMapping("/user/order")
@Slf4j
public class OrderController {
    @Autowired
    private OrderService orderService;
    @Autowired
    private IdempotencyService idempotencyService;

    @PostMapping("/submit")
    public Result<OrderSubmitVO> submit(@RequestBody OrdersSubmitDTO ordersSubmitDTO,
                                        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        log.info("提交订单 {} idempotencyKey={}", ordersSubmitDTO, idempotencyKey);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            return Result.success(idempotencyService.submitOrder(ordersSubmitDTO, idempotencyKey.trim()));
        }
        OrderSubmitVO orderSubmitVO=orderService.submit(ordersSubmitDTO);
        return Result.success(orderSubmitVO);
    }

    @PutMapping("/payment")
    //订单号private String orderNumber;
    //付款方式private Integer payMethod;
    public Result<OrderPaymentVO> payment(@RequestBody OrdersPaymentDTO ordersPaymentDTO) throws Exception {
        log.info("订单支付：{}", ordersPaymentDTO);
        OrderPaymentVO orderPaymentVO = orderService.payment(ordersPaymentDTO);
        log.info("生成预支付交易单：{}", orderPaymentVO);


        //ordersPaymentDTO.getOrderNumber()是订单号,
        //paySuccess修改订单数据，表示支付成功
        orderService.paySuccess(ordersPaymentDTO.getOrderNumber());

        return Result.success(orderPaymentVO);
    }



    @GetMapping("/historyOrders")
    public Result<PageResult> page(int page, int pageSize, Integer status,
                                   @RequestParam(required = false) Long storeId){
        log.info("历史订单查询 {} {} {} storeId={}",page,pageSize,status,storeId);
        PageResult pageResult=orderService.page(page,pageSize,status,storeId);
        return Result.success(pageResult);

    }

    @GetMapping("/orderDetail/{id}")
    public Result<OrderVO> details(@PathVariable("id") Long id) {
        OrderVO orderVO = orderService.details(id);
        return Result.success(orderVO);
    }


    @PutMapping("/cancel/{id}")
    public Result cancel(@PathVariable("id") Long id) throws Exception{
        log.info("取消订单 {} ",id);
        orderService.userCancelById(id);
        return Result.success();
    }

    @PostMapping("/repetition/{id}")
    public Result repetition(@PathVariable("id")Long id){
        log.info("再来一单 {} ",id);
        orderService.repetition(id);
        return Result.success();
    }

    @GetMapping("/reminder/{id}")
    public Result reminder(@PathVariable("id")Long id){
        log.info("订单催单 {} ",id);
        orderService.reminder(id);
        return Result.success();
    }
}
