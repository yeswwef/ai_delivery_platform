package com.sky.review.controller;

import com.sky.context.BaseContext;
import com.sky.exception.StoreAccessException;
import com.sky.review.dto.ReviewAuditDTO;
import com.sky.review.dto.ReviewReplyDTO;
import com.sky.review.service.ReviewService;
import com.sky.review.vo.ReviewPageVO;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/admin/review")
@RequiredArgsConstructor
public class AdminReviewController {

    private final ReviewService reviewService;

    @RequirePermission("review:read")
    @GetMapping("/page")
    public Result<ReviewPageVO> page(@RequestParam(required = false) String status,
                                     @RequestParam(required = false) Integer star,
                                     @RequestParam(required = false) String keyword,
                                     @RequestParam(defaultValue = "1") int page,
                                     @RequestParam(defaultValue = "10") int size) {
        return Result.success(reviewService.adminPage(requireStoreId(), status, star, keyword, page, size));
    }

    @RequirePermission("review:read")
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        return Result.success(reviewService.stats(requireStoreId()));
    }

    @RequirePermission("review:reply")
    @PostMapping("/{id}/reply")
    public Result<Void> reply(@PathVariable Long id, @RequestBody ReviewReplyDTO dto) {
        reviewService.reply(id, BaseContext.getCurrentId(), dto);
        return Result.success();
    }

    @RequirePermission("review:audit")
    @PostMapping("/{id}/audit")
    public Result<Void> audit(@PathVariable Long id, @RequestBody ReviewAuditDTO dto) {
        reviewService.audit(id, dto);
        return Result.success();
    }

    private Long requireStoreId() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new StoreAccessException("当前登录缺少门店上下文，请重新登录");
        }
        return storeId;
    }
}
