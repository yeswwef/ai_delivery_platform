package com.sky.service.impl;


import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.dto.CategoryDTO;
import com.sky.dto.CategoryPageQueryDTO;
import com.sky.entity.Category;
import com.sky.entity.Employee;
import com.sky.exception.BaseException;
import com.sky.mapper.CategoryMapper;
import com.sky.result.PageResult;
import com.sky.service.CategoryService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class CategoryServiceImpl implements CategoryService {
    @Autowired
    private CategoryMapper categoryMapper;
    @Autowired
    private com.sky.service.DataScopeService dataScopeService;
    @Override
    public void save(CategoryDTO categoryDTO) {
        Category category=new Category();
        BeanUtils.copyProperties(categoryDTO, category);
        category.setStoreId(requireStoreId());
        //设置当前记录的创建时间和修改时间
        category.setUpdateTime(LocalDateTime.now());
        category.setCreateTime(LocalDateTime.now());
        //设置当前记录创建人id和修改人id
        category.setUpdateUser(BaseContext.getCurrentId());
        category.setCreateUser(BaseContext.getCurrentId());
        category.setStatus(StatusConstant.DISABLE);
        categoryMapper.insert(category);
    }

    @Override
    public void delete(Long id) {
        getOwnedCategory(id);
        categoryMapper.delete(id);
    }

    @Override
    public List<Category> list(Integer type) {
        List<Category> list = categoryMapper.list(type);
        if (!dataScopeService.isAdminContext()) {
            return list;
        }
        List<Long> storeIds = dataScopeService.storeIds();
        if (storeIds == null) {
            return list;
        }
        return list.stream()
                .filter(c -> c.getStoreId() != null && storeIds.contains(c.getStoreId()))
                .collect(java.util.stream.Collectors.toList());
    }

    @Override
    public void update(CategoryDTO categoryDTO) {
        getOwnedCategory(categoryDTO.getId());
        Category category=new Category();
        BeanUtils.copyProperties(categoryDTO, category);
        //设置当前记录的创建时间和修改时间
        category.setUpdateTime(LocalDateTime.now());
        //设置当前记录创建人id和修改人id
        category.setUpdateUser(BaseContext.getCurrentId());
        categoryMapper.update(category);
    }

    public PageResult pageQuery(CategoryPageQueryDTO categoryPageQueryDTO) {
        categoryPageQueryDTO.setStoreId(requireStoreId());
        PageHelper.startPage(categoryPageQueryDTO.getPage(),categoryPageQueryDTO.getPageSize());
        //下一条sql进行分页，自动加入limit关键字分页
        Page<Category> page = categoryMapper.pageQuery(categoryPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }


    @Override
    public void startOrStop(Integer status, Long id) {
        getOwnedCategory(id);
        Category category=Category.builder()
                .status(status)
                .id(id)
                .updateTime(LocalDateTime.now())
                .updateUser(BaseContext.getCurrentId())
                .build();
        categoryMapper.update(category);
    }

    private Category getOwnedCategory(Long id) {
        Category category = categoryMapper.getById(id);
        if (category == null || !requireStoreId().equals(category.getStoreId())) {
            throw new BaseException("无权操作其他门店的分类");
        }
        return category;
    }

    private Long requireStoreId() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new BaseException("当前登录缺少门店上下文，请重新登录");
        }
        return storeId;
    }

}
