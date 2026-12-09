package com.sky.review.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.context.BaseContext;
import com.sky.entity.Orders;
import com.sky.entity.User;
import com.sky.exception.BaseException;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.review.dto.ReviewAuditDTO;
import com.sky.review.dto.ReviewReplyDTO;
import com.sky.review.dto.ReviewSubmitDTO;
import com.sky.review.entity.Review;
import com.sky.review.entity.ReviewImage;
import com.sky.review.entity.ReviewReply;
import com.sky.review.mapper.ReviewMapper;
import com.sky.review.service.ReviewService;
import com.sky.review.vo.ReviewPageVO;
import com.sky.review.vo.ReviewVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String REJECTED = "REJECTED";
    private static final List<String> SENSITIVE = Arrays.asList("操你", "傻逼", "垃圾", "骗子", "去死", "狗屎", "恶心死了");
    private static final int MAX_IMAGES = 3;
    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private static final int MAX_SIDE = 1600;

    private final ReviewMapper reviewMapper;
    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;

    @Value("${sky.upload.dir:D:/ai_delivery_platform/upload}")
    private String uploadDir;

    @Override
    public Map<String, Object> eligible(Long userId, Long orderId) {
        Map<String, Object> result = new HashMap<>();
        result.put("canReview", false);
        result.put("reviewed", false);
        Orders order = orderId == null ? null : orderMapper.getById(orderId);
        if (order == null) {
            result.put("reason", "订单不存在");
            return result;
        }
        if (!userId.equals(order.getUserId())) {
            result.put("reason", "无权评价该订单");
            return result;
        }
        if (order.getBizType() == null || order.getBizType() != 1) {
            result.put("reason", "仅支持外卖订单评价");
            return result;
        }
        Review exists = reviewMapper.getByOrderId(orderId);
        if (exists != null) {
            result.put("reviewed", true);
            result.put("reviewId", exists.getId());
            result.put("reason", "该订单已评价");
            return result;
        }
        if (order.getStatus() == null || order.getStatus() != Orders.COMPLETED) {
            result.put("reason", "订单完成后才能评价");
            return result;
        }
        if (order.getOrderTime() != null && order.getOrderTime().plusDays(30).isBefore(LocalDateTime.now())) {
            result.put("reason", "订单已超过 30 天评价期");
            return result;
        }
        result.put("canReview", true);
        result.put("reason", "");
        result.put("orderId", orderId);
        return result;
    }

    @Override
    public List<Map<String, Object>> pendingOrders(Long userId) {
        return reviewMapper.pendingOrders(userId);
    }

    @Override
    public String upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BaseException("请选择图片");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BaseException("图片不能超过 5MB");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!Arrays.asList("jpg", "jpeg", "png", "webp").contains(ext)) {
            throw new BaseException("仅支持 jpg/png/webp 图片");
        }
        String month = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        Path dir = Paths.get(uploadDir).toAbsolutePath().resolve("review").resolve(month);
        String name = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path target = dir.resolve(name);
        try {
            Files.createDirectories(dir);
            if ("webp".equals(ext)) {
                file.transferTo(target.toFile());
            } else {
                BufferedImage image;
                try (ByteArrayInputStream in = new ByteArrayInputStream(file.getBytes())) {
                    image = ImageIO.read(in);
                }
                if (image == null) {
                    throw new BaseException("无法解析图片");
                }
                BufferedImage out = resize(image);
                String format = ("png".equals(ext)) ? "png" : "jpg";
                if ("jpg".equals(format) && out.getType() != BufferedImage.TYPE_INT_RGB) {
                    BufferedImage rgb = new BufferedImage(out.getWidth(), out.getHeight(), BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = rgb.createGraphics();
                    g.drawImage(out, 0, 0, java.awt.Color.WHITE, null);
                    g.dispose();
                    out = rgb;
                }
                ImageIO.write(out, format, target.toFile());
            }
            return "/upload/review/" + month + "/" + name;
        } catch (IOException e) {
            log.error("review image upload failed", e);
            throw new BaseException("图片上传失败");
        }
    }

    private BufferedImage resize(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int max = Math.max(w, h);
        if (max <= MAX_SIDE) {
            return src;
        }
        double scale = (double) MAX_SIDE / max;
        int nw = Math.max(1, (int) (w * scale));
        int nh = Math.max(1, (int) (h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    @Override
    @Transactional
    public ReviewVO submit(Long userId, ReviewSubmitDTO dto) {
        if (dto == null || dto.getOrderId() == null) {
            throw new BaseException("订单不能为空");
        }
        if (dto.getStar() == null || dto.getStar() < 1 || dto.getStar() > 5) {
            throw new BaseException("评分必须在 1-5 星");
        }
        if (StringUtils.hasText(dto.getContent()) && dto.getContent().length() > 1000) {
            throw new BaseException("评价内容不能超过 1000 字");
        }
        List<String> images = dto.getImages() == null ? Collections.emptyList() : dto.getImages();
        if (images.size() > MAX_IMAGES) {
            throw new BaseException("最多上传 3 张图片");
        }
        for (String image : images) {
            if (image == null || !image.startsWith("/upload/review/")) {
                throw new BaseException("图片地址不合法");
            }
        }
        Map<String, Object> eligible = eligible(userId, dto.getOrderId());
        if (!Boolean.TRUE.equals(eligible.get("canReview"))) {
            throw new BaseException(String.valueOf(eligible.get("reason")));
        }
        String content = dto.getContent() == null ? "" : dto.getContent().trim();
        boolean sensitive = containsSensitive(content);
        Review review = Review.builder()
                .orderId(dto.getOrderId())
                .userId(userId)
                .storeId(orderMapper.getById(dto.getOrderId()).getStoreId())
                .star(dto.getStar())
                .tagsJson(writeTags(dto.getTags()))
                .content(content)
                .anonymous(Boolean.TRUE.equals(dto.getAnonymous()) ? 1 : 0)
                .status(sensitive ? PENDING : APPROVED)
                .auditReason(sensitive ? "命中敏感词，待人工审核" : null)
                .build();
        try {
            reviewMapper.insert(review);
            review.setCreatedAt(LocalDateTime.now());
            review.setHelpfulCount(0);
        } catch (DuplicateKeyException e) {
            throw new BaseException("该订单已评价");
        }
        int sort = 1;
        for (String image : images) {
            reviewMapper.insertImage(ReviewImage.builder().reviewId(review.getId()).url(image).sort(sort++).build());
        }
        return toVO(review, userId);
    }

    private boolean containsSensitive(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String word : SENSITIVE) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private String writeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(tags.subList(0, Math.min(6, tags.size())));
        } catch (Exception e) {
            return "[]";
        }
    }

    @Override
    public ReviewPageVO myReviews(Long userId, int page, int size, Long storeId) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 50);
        List<Review> list = reviewMapper.pageByUser(userId, storeId, (p - 1) * s, s);
        List<ReviewVO> records = new ArrayList<>();
        for (Review review : list) {
            records.add(toVO(review, userId));
        }
        return new ReviewPageVO(reviewMapper.countByUser(userId, storeId), records);
    }

    @Override
    public ReviewPageVO storeReviews(Long storeIdValue, Integer star, String tag, int page, int size, Long currentUserId) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 50);
        List<Review> list = reviewMapper.pageByStore(storeIdValue, star, tag, (p - 1) * s, s);
        List<ReviewVO> records = new ArrayList<>();
        for (Review review : list) {
            records.add(toVO(review, currentUserId));
        }
        return new ReviewPageVO(reviewMapper.countByStore(storeIdValue, star, tag), records);
    }

    @Override
    public ReviewVO detail(Long reviewId, Long currentUserId) {
        Review review = reviewMapper.getById(reviewId);
        if (review == null) {
            throw new BaseException("评价不存在");
        }
        if (!APPROVED.equals(review.getStatus())
                && (currentUserId == null || !currentUserId.equals(review.getUserId()))) {
            throw new BaseException("评价不可见");
        }
        return toVO(review, currentUserId);
    }

    @Override
    @Transactional
    public void markHelpful(Long reviewId, Long userId) {
        Review review = reviewMapper.getById(reviewId);
        if (review == null || !APPROVED.equals(review.getStatus())) {
            throw new BaseException("评价不存在");
        }
        if (userId.equals(review.getUserId())) {
            throw new BaseException("不能给自己点有用");
        }
        if (reviewMapper.insertHelpful(reviewId, userId) > 0) {
            reviewMapper.incrementHelpful(reviewId);
        }
    }

    @Override
    @Transactional
    public void reply(Long reviewId, Long merchantId, ReviewReplyDTO dto) {
        Review review = reviewMapper.getById(reviewId);
        if (review == null || !requireStoreId().equals(review.getStoreId())) {
            throw new BaseException("评价不存在或无权操作");
        }
        if (reviewMapper.getReply(reviewId) != null) {
            throw new BaseException("该评价已回复");
        }
        String content = dto == null || dto.getContent() == null ? "" : dto.getContent().trim();
        if (!StringUtils.hasText(content)) {
            throw new BaseException("回复内容不能为空");
        }
        if (content.length() > 200) {
            throw new BaseException("回复不能超过 200 字");
        }
        reviewMapper.insertReply(ReviewReply.builder().reviewId(reviewId).merchantId(merchantId).content(content).build());
    }

    @Override
    public ReviewPageVO adminPage(Long storeIdValue, String status, Integer star, String keyword, int page, int size) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 50);
        List<Review> list = reviewMapper.pageAdmin(storeIdValue, status, star, keyword, (p - 1) * s, s);
        List<ReviewVO> records = new ArrayList<>();
        for (Review review : list) {
            records.add(toVO(review, null));
        }
        return new ReviewPageVO(reviewMapper.countAdmin(storeIdValue, status, star, keyword), records);
    }

    @Override
    public Map<String, Object> stats(Long storeIdValue) {
        Map<String, Object> result = new HashMap<>(reviewMapper.stats(storeIdValue));
        Object total = result.get("total");
        Object good = result.get("goodCount");
        double rate = 0;
        if (total instanceof Number && ((Number) total).doubleValue() > 0 && good instanceof Number) {
            rate = ((Number) good).doubleValue() * 100 / ((Number) total).doubleValue();
        }
        result.put("goodRate", Math.round(rate * 10) / 10.0);
        return result;
    }

    @Override
    public void audit(Long reviewId, ReviewAuditDTO dto) {
        if (dto == null || (!APPROVED.equals(dto.getStatus()) && !REJECTED.equals(dto.getStatus()))) {
            throw new BaseException("审核状态不合法");
        }
        Review review = reviewMapper.getById(reviewId);
        if (review == null || !requireStoreId().equals(review.getStoreId())) {
            throw new BaseException("评价不存在或无权操作");
        }
        reviewMapper.updateStatus(reviewId, dto.getStatus(), dto.getReason());
    }

    private Long requireStoreId() {
        Long currentStoreId = BaseContext.getStoreId();
        if (currentStoreId == null) {
            throw new BaseException("当前登录缺少门店上下文，请重新登录");
        }
        return currentStoreId;
    }

    private ReviewVO toVO(Review review, Long currentUserId) {
        ReviewVO vo = new ReviewVO();
        vo.setId(review.getId());
        vo.setOrderId(review.getOrderId());
        vo.setUserId(review.getUserId());
        vo.setStar(review.getStar());
        vo.setTags(readTags(review.getTagsJson()));
        vo.setContent(review.getContent());
        vo.setAnonymous(review.getAnonymous() != null && review.getAnonymous() == 1);
        vo.setStatus(review.getStatus());
        vo.setAuditReason(review.getAuditReason());
        vo.setHelpfulCount(review.getHelpfulCount() == null ? 0 : review.getHelpfulCount());
        vo.setCreatedAt(review.getCreatedAt());
        List<String> images = new ArrayList<>();
        for (ReviewImage image : reviewMapper.listImages(review.getId())) {
            images.add(image.getUrl());
        }
        vo.setImages(images);
        User user = userMapper.getById(review.getUserId());
        if (Boolean.TRUE.equals(vo.getAnonymous())) {
            vo.setDisplayName("匿名用户");
            vo.setDisplayAvatar("");
        } else if (user != null) {
            vo.setDisplayName(StringUtils.hasText(user.getName()) ? user.getName() : user.getUsername());
            vo.setDisplayAvatar(user.getAvatar());
        } else {
            vo.setDisplayName("用户");
            vo.setDisplayAvatar("");
        }
        ReviewReply reply = reviewMapper.getReply(review.getId());
        if (reply != null) {
            vo.setReplyContent(reply.getContent());
            vo.setReplyTime(reply.getCreatedAt());
        }
        if (currentUserId != null) {
            vo.setHelpful(reviewMapper.countHelpful(review.getId(), currentUserId) > 0);
        } else {
            vo.setHelpful(false);
        }
        return vo;
    }

    private List<String> readTags(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
