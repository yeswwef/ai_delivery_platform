package com.sky.controller.user;

import com.sky.entity.Dish;
import com.sky.entity.Store;
import com.sky.result.Result;
import com.sky.service.StoreQueryService;
import com.sky.service.StoreService;
import com.sky.vo.StoreVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user/store")
@RequiredArgsConstructor
public class UserStoreController {

    private final StoreService storeService;
    private final StoreQueryService storeQueryService;

    @GetMapping("/list")
    public Result<List<StoreVO>> list() {
        return Result.success(storeService.listSelectable());
    }

    @GetMapping("/search")
    public Result<List<Store>> search(@RequestParam(required = false) String keyword) {
        return Result.success(storeQueryService.search(keyword));
    }

    @GetMapping("/{id}")
    public Result<Store> detail(@PathVariable Long id) {
        Store store = storeService.getById(id);
        if (store == null) {
            return Result.error("门店不存在");
        }
        return Result.success(store);
    }

    @GetMapping("/{id}/menu")
    public Result<List<Map<String, Object>>> menu(
            @PathVariable Long id,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Double maxPrice) {
        return Result.success(storeQueryService.menu(id, keyword, maxPrice));
    }

    @GetMapping("/{id}/promotions")
    public Result<List<Map<String, Object>>> promotions(@PathVariable Long id) {
        return Result.success(storeQueryService.promotions(id));
    }
}
