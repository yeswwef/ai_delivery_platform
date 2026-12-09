package com.sky.review.controller;

import com.sky.context.BaseContext;
import com.sky.review.dto.ReviewSubmitDTO;
import com.sky.review.service.ReviewService;
import com.sky.review.vo.ReviewPageVO;
import com.sky.review.vo.ReviewVO;
import com.sky.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user/review")
@RequiredArgsConstructor
public class UserReviewController {

    private final ReviewService reviewService;

    @GetMapping("/eligible")
    public Result<Map<String, Object>> eligible(@RequestParam Long orderId) {
        return Result.success(reviewService.eligible(BaseContext.getCurrentId(), orderId));
    }

    @GetMapping("/pending-orders")
    public Result<List<Map<String, Object>>> pendingOrders() {
        return Result.success(reviewService.pendingOrders(BaseContext.getCurrentId()));
    }

    @PostMapping("/upload")
    public Result<String> upload(@RequestPart("file") MultipartFile file) {
        return Result.success(reviewService.upload(file));
    }

    @PostMapping
    public Result<ReviewVO> submit(@RequestBody ReviewSubmitDTO dto) {
        return Result.success(reviewService.submit(BaseContext.getCurrentId(), dto));
    }

    @GetMapping("/my")
    public Result<ReviewPageVO> my(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "10") int size,
                                   @RequestParam(required = false) Long storeId) {
        return Result.success(reviewService.myReviews(BaseContext.getCurrentId(), page, size, storeId));
    }

    @GetMapping("/store/stats")
    public Result<Map<String, Object>> storeStats(@RequestParam Long storeId) {
        return Result.success(reviewService.stats(storeId));
    }

    @GetMapping("/store")
    public Result<ReviewPageVO> store(@RequestParam Long storeId,
                                      @RequestParam(required = false) Integer star,
                                      @RequestParam(required = false) String tag,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "10") int size) {
        return Result.success(reviewService.storeReviews(storeId, star, tag, page, size, BaseContext.getCurrentId()));
    }

    @GetMapping("/{id}")
    public Result<ReviewVO> detail(@PathVariable Long id) {
        return Result.success(reviewService.detail(id, BaseContext.getCurrentId()));
    }

    @PostMapping("/{id}/helpful")
    public Result<Void> helpful(@PathVariable Long id) {
        reviewService.markHelpful(id, BaseContext.getCurrentId());
        return Result.success();
    }
}
