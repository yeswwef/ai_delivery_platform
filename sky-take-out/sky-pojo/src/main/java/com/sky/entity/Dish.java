package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 菜品
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Dish implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    //门店id
    private Long storeId;

    //菜品名称
    private String name;

    //菜品分类id
    private Long categoryId;

    //菜品价格
    private BigDecimal price;

    //单份成本价（元），null=未维护；仅商家端与经营分析使用，不返回给用户端
    private BigDecimal costPrice;

    //图片
    private String image;

    //描述信息
    private String description;

    //辣度 0不辣 1微辣 2中辣 3特辣
    private Integer spicyLevel;

    //烹饪方式：炸/煎/蒸/烤/煮/炖/灼/炒/拌/烧/饮
    private String cookingMethod;

    //是否油炸 0否 1是
    private Integer isFried;

    //主要食材（顿号分隔）
    private String ingredients;

    //口味：甜/酸甜/酸辣/咸鲜/清淡/香辣
    private String taste;

    //0 停售 1 起售
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    private Long createUser;

    private Long updateUser;

}
