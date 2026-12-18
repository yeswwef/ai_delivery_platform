package com.sky.vo;

import com.sky.entity.SetmealDish;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 团购套餐视图
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupSetmealVO implements Serializable {

    private Long id;
    private Long storeId;
    private Long categoryId;
    private String name;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private Integer status;
    private String description;
    private String image;
    private String channel;
    private Integer validDays;
    private String useRules;
    private Integer stock;
    private Integer sold;
    private String categoryName;
    @Builder.Default
    private List<SetmealDish> dishes = new ArrayList<>();
}
