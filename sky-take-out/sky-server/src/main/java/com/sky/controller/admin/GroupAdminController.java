package com.sky.controller.admin;

import com.sky.context.BaseContext;
import com.sky.dto.VoucherVerifyDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.GroupService;
import com.sky.vo.VoucherVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController("adminGroupController")
@RequestMapping("/admin/group")
@Slf4j
public class GroupAdminController {

    @Autowired
    private GroupService groupService;

    @GetMapping("/setmeal/page")
    public Result<PageResult> setmealPage(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int pageSize,
                                          @RequestParam(required = false) String name) {
        return Result.success(groupService.pageQuery(page, pageSize, name));
    }

    @PutMapping("/setmeal/{id}/status")
    public Result<String> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        groupService.updateStatus(id, status);
        return Result.success();
    }

    @GetMapping("/voucher/page")
    public Result<PageResult> voucherPage(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int pageSize,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String keyword) {
        return Result.success(groupService.adminVouchers(page, pageSize, status, keyword));
    }

    @GetMapping("/voucher/logs")
    public Result<PageResult> verifyLogs(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int pageSize,
                                         @RequestParam(required = false) String keyword) {
        return Result.success(groupService.adminVerifyLogs(page, pageSize, keyword));
    }

    @PostMapping("/voucher/verify")
    public Result<VoucherVO> verify(@RequestBody VoucherVerifyDTO dto) {
        Long operatorId = BaseContext.getCurrentId();
        return Result.success(groupService.verify(dto.getCode(), operatorId));
    }
}
