package com.sky.controller.admin;


import com.sky.context.BaseContext;
import com.sky.dto.CategoryDTO;
import com.sky.dto.CategoryPageQueryDTO;
import com.sky.entity.Category;
import com.sky.result.PageResult;
import com.sky.service.CategoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.sky.result.Result;

import java.util.List;
import com.sky.security.RequirePermission;

@RestController
@RequestMapping("/admin/category")
@Slf4j
public class CategoryController {
    @Autowired
    private CategoryService categoryService;

    @RequirePermission("menu:write")
    @PostMapping
    public Result<String> save(@RequestBody CategoryDTO categoryDTO) {
        log.info("新增分类：{}", categoryDTO);
        categoryService.save(categoryDTO);
        return Result.success();
    }

    @RequirePermission("menu:write")
    @PutMapping
    public Result<String> update(@RequestBody CategoryDTO categoryDTO) {
        log.info("修改分类状态：{}", categoryDTO);
        categoryService.update(categoryDTO);
        return Result.success();

    }
    @RequirePermission("menu:read")
    @GetMapping("/page")
    public Result<PageResult> page(CategoryPageQueryDTO categoryPageQueryDTO){
        log.info("分页查询：{}", categoryPageQueryDTO);
        PageResult pageResult = categoryService.pageQuery(categoryPageQueryDTO);
        return Result.success(pageResult);
    }

    @RequirePermission("menu:write")
    @PostMapping("/status/{status}")
    public Result<String> startOrStop(@PathVariable("status") Integer status,Long id) {
        log.info("启用禁用分类：{} {}", status,id);
        categoryService.startOrStop(status , id);
        return Result.success();
    }

    @RequirePermission("menu:write")
    @DeleteMapping
    public Result<String> delete( Long id) {
        log.info("删除分类：{}", id);
        categoryService.delete(id);
        return Result.success();
    }

    @RequirePermission("menu:read")
    @GetMapping("/list")
    public Result<List<Category>> list(Integer type){
        log.info("查询分类 {}",type);
        List<Category> result =categoryService.list(type);
        return Result.success(result);
    }
}
