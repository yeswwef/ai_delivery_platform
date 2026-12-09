package com.sky.review.mapper;

import com.sky.review.entity.Review;
import com.sky.review.entity.ReviewImage;
import com.sky.review.entity.ReviewReply;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface ReviewMapper {

    @Insert("insert into review(order_id,user_id,store_id,star,tags_json,content,anonymous,status,audit_reason,helpful_count) " +
            "values(#{orderId},#{userId},#{storeId},#{star},#{tagsJson},#{content},#{anonymous},#{status},#{auditReason},0)")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Review review);

    @Select("select * from review where order_id = #{orderId}")
    Review getByOrderId(Long orderId);

    @Select("select * from review where id = #{id}")
    Review getById(Long id);

    @Select("<script>select * from review where user_id = #{userId}" +
            "<if test='storeId != null'> and store_id=#{storeId}</if>" +
            " order by created_at desc, id desc limit #{offset},#{size}</script>")
    List<Review> pageByUser(@Param("userId") Long userId, @Param("storeId") Long storeId,
                            @Param("offset") int offset, @Param("size") int size);

    @Select("select o.id, o.number, o.amount, o.order_time as orderTime, o.status " +
            "from orders o where o.user_id=#{userId} and o.status=5 " +
            "and not exists (select 1 from review r where r.order_id=o.id) " +
            "order by o.order_time desc limit 50")
    java.util.List<java.util.Map<String, Object>> pendingOrders(Long userId);

    @Select("<script>select count(*) from review where user_id = #{userId}" +
            "<if test='storeId != null'> and store_id=#{storeId}</if></script>")
    long countByUser(@Param("userId") Long userId, @Param("storeId") Long storeId);

    @Select("<script>select * from review where store_id=#{storeId} and status='APPROVED'" +
            "<if test='star != null'> and star=#{star}</if>" +
            "<if test='tag != null and tag != \"\"'> and tags_json like concat('%',#{tag},'%')</if>" +
            " order by created_at desc, id desc limit #{offset},#{size}</script>")
    List<Review> pageByStore(@Param("storeId") Long storeId, @Param("star") Integer star,
                             @Param("tag") String tag, @Param("offset") int offset, @Param("size") int size);

    @Select("<script>select count(*) from review where store_id=#{storeId} and status='APPROVED'" +
            "<if test='star != null'> and star=#{star}</if>" +
            "<if test='tag != null and tag != \"\"'> and tags_json like concat('%',#{tag},'%')</if></script>")
    long countByStore(@Param("storeId") Long storeId, @Param("star") Integer star, @Param("tag") String tag);

    @Select("<script>select * from review where store_id=#{storeId}" +
            "<if test='status != null and status != \"\"'> and status=#{status}</if>" +
            "<if test='star != null'> and star=#{star}</if>" +
            "<if test='keyword != null and keyword != \"\"'> and content like concat('%',#{keyword},'%')</if>" +
            " order by created_at desc, id desc limit #{offset},#{size}</script>")
    List<Review> pageAdmin(@Param("storeId") Long storeId, @Param("status") String status,
                           @Param("star") Integer star, @Param("keyword") String keyword,
                           @Param("offset") int offset, @Param("size") int size);

    @Select("<script>select count(*) from review where store_id=#{storeId}" +
            "<if test='status != null and status != \"\"'> and status=#{status}</if>" +
            "<if test='star != null'> and star=#{star}</if>" +
            "<if test='keyword != null and keyword != \"\"'> and content like concat('%',#{keyword},'%')</if></script>")
    long countAdmin(@Param("storeId") Long storeId, @Param("status") String status,
                    @Param("star") Integer star, @Param("keyword") String keyword);

    @Insert("insert into review_image(review_id,url,sort) values(#{reviewId},#{url},#{sort})")
    int insertImage(ReviewImage image);

    @Select("select * from review_image where review_id = #{reviewId} order by sort asc, id asc")
    List<ReviewImage> listImages(Long reviewId);

    @Insert("insert into review_reply(review_id,merchant_id,content) values(#{reviewId},#{merchantId},#{content})")
    int insertReply(ReviewReply reply);

    @Select("select * from review_reply where review_id = #{reviewId}")
    ReviewReply getReply(Long reviewId);

    @Select("select count(*) from review_helpful where review_id=#{reviewId} and user_id=#{userId}")
    int countHelpful(@Param("reviewId") Long reviewId, @Param("userId") Long userId);

    @Insert("insert ignore into review_helpful(review_id,user_id) values(#{reviewId},#{userId})")
    int insertHelpful(@Param("reviewId") Long reviewId, @Param("userId") Long userId);

    @Update("update review set helpful_count = helpful_count + 1 where id=#{reviewId}")
    int incrementHelpful(Long reviewId);

    @Update("update review set status=#{status}, audit_reason=#{reason} where id=#{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("reason") String reason);

    @Select("select count(*) total, coalesce(avg(star),0) avgStar, " +
            "coalesce(sum(star >= 4),0) goodCount, coalesce(sum(star <= 2),0) badCount " +
            "from review where store_id=#{storeId} and status='APPROVED'")
    Map<String, Object> stats(Long storeId);
}
