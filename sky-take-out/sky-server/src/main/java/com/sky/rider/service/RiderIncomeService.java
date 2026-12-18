package com.sky.rider.service;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.result.PageResult;
import com.sky.rider.entity.Rider;
import com.sky.rider.entity.RiderIncomeLedger;
import com.sky.rider.util.RiderTime;
import com.sky.rider.mapper.RiderIncomeMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 骑手收入汇总与流水。
 */
@Service
public class RiderIncomeService {

    @Autowired
    private RiderIncomeMapper incomeMapper;
    @Autowired
    private RiderAuthService authService;

    public Map<String, Object> summary(Integer days) {
        Rider rider = authService.requireCurrentRider();
        int d = days == null || days < 1 ? 7 : Math.min(days, 90);
        LocalDateTime since = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        List<Map<String, Object>> rows = incomeMapper.summaryByType(rider.getId(), since);
        Map<String, Object> byType = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            Object type = row.get("type");
            Object amount = row.get("amount");
            BigDecimal amt = amount == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(amount));
            total = total.add(amt);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("amount", amt);
            item.put("count", row.get("cnt"));
            byType.put(String.valueOf(type), item);
        }
        LocalDateTime todaySince = LocalDate.now().atStartOfDay();
        BigDecimal today = incomeMapper.sumSince(rider.getId(), todaySince);
        if (today == null) {
            today = BigDecimal.ZERO;
        }
        int delivered = incomeMapper.deliveredCount(rider.getId(), since);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("riderId", rider.getId());
        data.put("days", d);
        data.put("since", RiderTime.fmt(since));
        data.put("balance", rider.getBalance() == null ? BigDecimal.ZERO : rider.getBalance());
        data.put("todayIncome", today);
        data.put("totalIncome", total);
        data.put("deliveredCount", delivered);
        data.put("byType", byType);
        return data;
    }

    public PageResult ledger(Integer page, Integer pageSize) {
        Rider rider = authService.requireCurrentRider();
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 100);
        PageHelper.startPage(p, ps);
        List<RiderIncomeLedger> list = incomeMapper.listByRider(rider.getId());
        long total = list instanceof Page ? ((Page<RiderIncomeLedger>) list).getTotal() : list.size();
        return new PageResult(total, list);
    }
}
