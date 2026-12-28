package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.entity.Voucher;
import com.sky.vo.VoucherVO;
import com.sky.vo.VoucherVerifyLogVO;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface VoucherMapper {

    @Insert("insert into voucher(code, setmeal_id, order_id, user_id, store_id, status, valid_start, valid_end, used_at, used_by, created_at) " +
            "values(#{code}, #{setmealId}, #{orderId}, #{userId}, #{storeId}, #{status}, #{validStart}, #{validEnd}, #{usedAt}, #{usedBy}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Voucher voucher);

    @Select("select * from voucher where code = #{code}")
    Voucher getByCode(String code);

    @Select("select * from voucher where order_id = #{orderId} limit 1")
    Voucher getByOrderId(Long orderId);

    @Select("select count(*) from voucher where order_id = #{orderId}")
    int countByOrderId(Long orderId);

    VoucherVO getVOByCode(String code);

    Page<VoucherVO> pageQuery(@Param("userId") Long userId, @Param("status") String status);

    Page<VoucherVO> adminPage(@Param("status") String status, @Param("keyword") String keyword, @Param("storeIds") List<Long> storeIds);

    Page<VoucherVerifyLogVO> pageVerifyLogs(@Param("keyword") String keyword, @Param("storeIds") List<Long> storeIds);

    @Update("update voucher set status = 'USED', used_at = #{usedAt}, used_by = #{usedBy} " +
            "where code = #{code} and status = 'UNUSED' and valid_end >= #{usedAt}")
    int markUsed(@Param("code") String code, @Param("usedBy") Long usedBy, @Param("usedAt") LocalDateTime usedAt);

    @Update("update voucher set status = 'EXPIRED' where status = 'UNUSED' and valid_end < #{now}")
    int markExpired(@Param("now") LocalDateTime now);

    @Insert("insert into voucher_verify_log(voucher_id, code, store_id, operator_id, result, message) " +
            "values(#{voucherId}, #{code}, #{storeId}, #{operatorId}, #{result}, #{message})")
    int insertVerifyLog(@Param("voucherId") Long voucherId,
                        @Param("code") String code,
                        @Param("storeId") Long storeId,
                        @Param("operatorId") Long operatorId,
                        @Param("result") String result,
                        @Param("message") String message);
}
