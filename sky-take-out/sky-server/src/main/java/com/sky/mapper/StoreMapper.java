package com.sky.mapper;

import com.sky.entity.Store;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface StoreMapper {

    @Select("select * from store where id = #{id}")
    Store getById(Long id);

    @Select("select * from store where merchant_id = #{merchantId} and status = 1 order by id asc")
    List<Store> listByMerchantId(Long merchantId);

    @Select("select count(*) from store where merchant_id = #{merchantId} and id = #{storeId} and status = 1")
    int exists(@Param("merchantId") Long merchantId, @Param("storeId") Long storeId);

    @Select("select id from store where merchant_id = #{merchantId} order by id asc")
    List<Long> listIdsByMerchantId(@Param("merchantId") Long merchantId);

    @Select("select * from store where status = 1 order by id asc")
    List<Store> listActive();

    @Insert("insert into store(merchant_id, name, code, phone, province, city, district, address, description, store_type, lng, lat, " +
            "delivery_radius_m, min_delivery_amount, delivery_fee, packing_fee, business_status, open_time, close_time, status, create_time, update_time) " +
            "values(#{merchantId}, #{name}, #{code}, #{phone}, #{province}, #{city}, #{district}, #{address}, #{description}, #{storeType}, #{lng}, #{lat}, " +
            "#{deliveryRadiusM}, #{minDeliveryAmount}, #{deliveryFee}, #{packingFee}, #{businessStatus}, #{openTime}, #{closeTime}, #{status}, now(), now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Store store);

    @Update("update store set name=#{name}, phone=#{phone}, province=#{province}, city=#{city}, district=#{district}, " +
            "address=#{address}, description=#{description}, store_type=#{storeType}, lng=#{lng}, lat=#{lat}, delivery_radius_m=#{deliveryRadiusM}, " +
            "min_delivery_amount=#{minDeliveryAmount}, delivery_fee=#{deliveryFee}, packing_fee=#{packingFee}, " +
            "open_time=#{openTime}, close_time=#{closeTime}, update_time=now() where id=#{id} and merchant_id=#{merchantId}")
    int update(Store store);

    @Update("update store set status=#{status}, update_time=now() where id=#{id} and merchant_id=#{merchantId}")
    int updateStatus(@Param("id") Long id, @Param("status") Integer status, @Param("merchantId") Long merchantId);

    @Update("update store set business_status=#{status}, update_time=now() where id=#{id}")
    int updateBusinessStatus(@Param("id") Long id, @Param("status") Integer status);

    @Select("select " +
            "(select count(*) from dish d where d.store_id=s.id) as dishCount, " +
            "(select count(*) from orders o where o.store_id=s.id) as orderCount, " +
            "(select count(*) from employee e where e.store_id=s.id) as employeeCount, " +
            "(select count(*) from review r where r.store_id=s.id) as reviewCount " +
            "from store s where s.id=#{id}")
    Map<String, Object> stats(Long id);
}
