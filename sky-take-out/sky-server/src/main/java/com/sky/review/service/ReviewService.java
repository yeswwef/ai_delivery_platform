package com.sky.review.service;

import com.sky.review.dto.ReviewAuditDTO;
import com.sky.review.dto.ReviewReplyDTO;
import com.sky.review.dto.ReviewSubmitDTO;
import com.sky.review.vo.ReviewPageVO;
import com.sky.review.vo.ReviewVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface ReviewService {
    Map<String, Object> eligible(Long userId, Long orderId);
    List<Map<String, Object>> pendingOrders(Long userId);
    String upload(MultipartFile file);
    ReviewVO submit(Long userId, ReviewSubmitDTO dto);
    ReviewPageVO myReviews(Long userId, int page, int size, Long storeId);
    ReviewPageVO storeReviews(Long storeId, Integer star, String tag, int page, int size, Long currentUserId);
    ReviewVO detail(Long reviewId, Long currentUserId);
    void markHelpful(Long reviewId, Long userId);
    void reply(Long reviewId, Long merchantId, ReviewReplyDTO dto);
    ReviewPageVO adminPage(Long storeId, String status, Integer star, String keyword, int page, int size);
    Map<String, Object> stats(Long storeId);
    void audit(Long reviewId, ReviewAuditDTO dto);
}
