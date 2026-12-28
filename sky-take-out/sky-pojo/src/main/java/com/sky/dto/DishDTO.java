package com.sky.dto;

import com.sky.entity.DishFlavor;
import lombok.Data;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class DishDTO implements Serializable {

    private Long id;
    //菜品名称
    private String name;
    //菜品分类id
    private Long categoryId;
    //菜品价格
    private BigDecimal price;
    //单份成本价（元），null=未维护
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
    //口味
    private List<DishFlavor> flavors = new ArrayList<>();

}
