package com.sky.controller.admin;

import com.sky.entity.Store;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.AuditLogService;
import com.sky.service.StoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/store")
@RequiredArgsConstructor
public class StoreController {

    private final StoreService storeService;
    private final AuditLogService auditLogService;

    @GetMapping("/current")
    public Result<Store> current() {
        return Result.success(storeService.currentStore());
    }

    @GetMapping("/list")
    public Result<List<Store>> list() {
        return Result.success(storeService.listByCurrentMerchant());
    }

    @GetMapping("/{id}/detail")
    @RequirePermission("store:read")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(storeService.detail(id));
    }

    @PostMapping
    @RequirePermission("store:write")
    public Result<Store> create(@RequestBody Map<String, Object> body) {
        Store store = toStore(body);
        Store created = storeService.create(store, str(body, "adminUsername"),
                str(body, "adminPassword"), str(body, "adminName"));
        auditLogService.log("STORE_CREATE", "store", String.valueOf(created.getId()), "SUCCESS");
        return Result.success(created);
    }

    @PutMapping("/{id}")
    @RequirePermission("store:write")
    public Result<Store> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Store store = toStore(body);
        store.setId(id);
        Store updated = storeService.update(store);
        auditLogService.log("STORE_UPDATE", "store", String.valueOf(id), "SUCCESS");
        return Result.success(updated);
    }

    @PutMapping("/{id}/status")
    @RequirePermission("store:write")
    public Result<Void> status(@PathVariable Long id, @RequestParam Integer status) {
        storeService.updateStatus(id, status);
        auditLogService.log("STORE_STATUS", "store", String.valueOf(id), "SUCCESS");
        return Result.success();
    }

    private Store toStore(Map<String, Object> b) {
        Store s = new Store();
        s.setId(num(b, "id"));
        s.setName(str(b, "name"));
        s.setPhone(str(b, "phone"));
        s.setProvince(str(b, "province"));
        s.setCity(str(b, "city"));
        s.setDistrict(str(b, "district"));
        s.setAddress(str(b, "address"));
        String lng = str(b, "lng");
        String lat = str(b, "lat");
        if (lng != null) s.setLng(new BigDecimal(lng));
        if (lat != null) s.setLat(new BigDecimal(lat));
        s.setDeliveryRadiusM(integer(b, "deliveryRadiusM"));
        String min = str(b, "minDeliveryAmount");
        String fee = str(b, "deliveryFee");
        String pack = str(b, "packingFee");
        if (min != null) s.setMinDeliveryAmount(new BigDecimal(min));
        if (fee != null) s.setDeliveryFee(new BigDecimal(fee));
        if (pack != null) s.setPackingFee(new BigDecimal(pack));
        s.setBusinessStatus(integer(b, "businessStatus"));
        String open = str(b, "openTime");
        String close = str(b, "closeTime");
        if (open != null && !open.isEmpty()) s.setOpenTime(LocalTime.parse(open.length() == 5 ? open + ":00" : open));
        if (close != null && !close.isEmpty()) s.setCloseTime(LocalTime.parse(close.length() == 5 ? close + ":00" : close));
        s.setStatus(integer(b, "status"));
        return s;
    }

    private String str(Map<String, Object> b, String key) {
        Object v = b.get(key);
        return v == null ? null : String.valueOf(v).trim();
    }

    private Long num(Map<String, Object> b, String key) {
        String v = str(b, key);
        return v == null || v.isEmpty() ? null : Long.valueOf(v);
    }

    private Integer integer(Map<String, Object> b, String key) {
        String v = str(b, key);
        return v == null || v.isEmpty() ? null : Integer.valueOf(v);
    }
}
