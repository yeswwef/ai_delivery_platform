package com.sky.controller.user;

import com.sky.entity.Category;
import com.sky.result.Result;
import com.sky.service.CategoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController("userCategoryController")
@RequestMapping("/user/category")
public class CategoryController {

    @Autowired
    private CategoryService categoryService;

    /**
     * 查询分类
     * @param type
     * @return
     */
    @GetMapping("/list")
    public Result<List<Category>> list(Integer type, Long storeId) {
        Long sid = storeId == null ? 1L : storeId;
        List<Category> list = categoryService.list(type).stream()
                .filter(c -> c.getStoreId() == null || sid.equals(c.getStoreId()))
                .collect(java.util.stream.Collectors.toList());
        return Result.success(list);
    }
}
