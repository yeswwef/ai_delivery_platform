package com.sky.service;

import com.sky.context.BaseContext;
import com.sky.dto.CouponTemplateDTO;
import com.sky.exception.BaseException;
import com.sky.mapper.AdminCouponMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class AdminCouponService {

    @Autowired
    private AdminCouponMapper mapper;

    private boolean platformAdmin() {
        return "PLATFORM_ADMIN".equals(BaseContext.getRole());
    }

    private Long requireStoreId() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new BaseException("当前账号未绑定门店");
        }
        return storeId;
    }

    public List<Map<String, Object>> list() {
        return mapper.list(platformAdmin() ? null : requireStoreId(), platformAdmin());
    }

    public void create(CouponTemplateDTO dto) {
        if (dto.getName() == null || dto.getName().trim().isEmpty()) throw new BaseException("券名称不能为空");
        if (dto.getAmount() == null || dto.getAmount().compareTo(BigDecimal.ZERO) <= 0) throw new BaseException("券金额必须大于 0");
        if (dto.getDailyLimit() == null || dto.getDailyLimit() <= 0) throw new BaseException("每日发放量必须大于 0");
        if (dto.getValidDays() == null || dto.getValidDays() <= 0) throw new BaseException("有效天数必须大于 0");
        if (dto.getMinAmount() == null) dto.setMinAmount(BigDecimal.ZERO);
        boolean all = platformAdmin() && ("ALL".equalsIgnoreCase(dto.getScope()) || "PLATFORM".equalsIgnoreCase(dto.getScope()));
        dto.setScope(all ? "PLATFORM" : "STORE");
        dto.setStoreId(all ? null : requireStoreId());
        dto.setStatus(1);
        mapper.insert(dto);
    }

    public void updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) throw new BaseException("状态不合法");
        mapper.updateStatus(id, status, platformAdmin() ? null : requireStoreId(), platformAdmin());
    }

    public List<Map<String, Object>> stats() {
        return mapper.stats();
    }

    public List<Map<String, Object>> details(Long templateId) {
        return mapper.couponDetails(templateId);
    }
}
