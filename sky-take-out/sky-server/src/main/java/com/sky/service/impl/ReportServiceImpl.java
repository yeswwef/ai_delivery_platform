package com.sky.service.impl;

import com.sky.context.BaseContext;
import com.sky.dto.GoodsSalesDTO;
import com.sky.entity.Orders;
import com.sky.mapper.ReportMapper;
import com.sky.result.Result;
import com.sky.service.ReportService;

import com.sky.service.WorkSpaceService;
import com.sky.vo.*;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.apache.poi.util.StringUtil;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ReportServiceImpl implements ReportService {
    @Autowired
    private ReportMapper reportMapper;

    @Autowired
    private WorkSpaceService workSpaceService;
    @Autowired
    private com.sky.service.DataScopeService dataScopeService;

    private List<Long> scopedStoreIds() {
        return dataScopeService.storeIds();
    }

    @Override
    public TurnoverReportVO turnoverReport(LocalDate begin, LocalDate end) {
        //获取时间段内所有订单
        List<LocalDate> localDateList = new ArrayList<>();
        localDateList.add(begin);
        while (!begin.equals(end)) {
            begin = begin.plusDays(1);
            localDateList.add(begin);
        }

        //获取营业额
        List<Double> turnoverList = new ArrayList<>();
        List<Long> storeIds = scopedStoreIds();

        for (LocalDate date : localDateList) {
            LocalDateTime mintime=LocalDateTime.of(date,LocalTime.MIN);
            LocalDateTime maxtime=LocalDateTime.of(date,LocalTime.MAX);
            Map map=new HashMap<>();
            map.put("begin",mintime);
            map.put("end",maxtime);
            map.put("status",Orders.COMPLETED);
            if (storeIds != null) { map.put("storeIds", storeIds); }
            Double o= reportMapper.report(map);
            o=o==null?0.0:o;
            turnoverList.add(o);
        }

        return TurnoverReportVO.builder().
                dateList(StringUtils.join(localDateList, ",")).
                turnoverList(StringUtils.join(turnoverList, ",")).
                build();
    }

    @Override
    public UserReportVO getStatistics(LocalDate begin, LocalDate end) {
        //获取时间段内所有订单
        List<LocalDate> localDateList = new ArrayList<>();
        localDateList.add(begin);
        while (!begin.equals(end)) {
            begin = begin.plusDays(1);
            localDateList.add(begin);
        }
        //获取用户总数和新增数
        List<Integer> totalUserList=new ArrayList<>();
        List<Integer> newUserList=new ArrayList<>();
        List<Long> storeIds = scopedStoreIds();
        for (LocalDate date : localDateList) {
            LocalDateTime mintime=LocalDateTime.of(date, LocalTime.MIN);
            LocalDateTime maxtime=LocalDateTime.of(date,LocalTime.MAX);
            Map map=new HashMap<>();
            map.put("end",maxtime);
            if (storeIds != null) { map.put("storeIds", storeIds); }
            //总用户数量
            Integer i=reportMapper.getStatistics(map);
            map.put("begin",mintime);
            //新增用户数量
            Integer j=reportMapper.getStatistics(map);
            totalUserList.add(i);
            newUserList.add(j);

        }
        return UserReportVO.builder()
                .dateList(StringUtils.join(localDateList, ","))
                .totalUserList(StringUtils.join(totalUserList, ","))
                .newUserList(StringUtils.join(newUserList, ","))
                .build();
    }

    @Override
    public OrderReportVO ordersStatistics(LocalDate begin, LocalDate end) {
        //获取时间段内所有订单
        List<LocalDate> localDateList = new ArrayList<>();
        localDateList.add(begin);
        while (!begin.equals(end)) {
            begin = begin.plusDays(1);
            localDateList.add(begin);
        }

        //获取订单数,每日订单看时间从begin到end，有效订单还要状态为已完成
        //每日订单
        List<Integer> orderCountList=new ArrayList<>();
        //有效订单
        List<Integer> validCountList=new ArrayList<>();

        List<Long> storeIds = scopedStoreIds();
        for (LocalDate date : localDateList) {
            LocalDateTime mintime=LocalDateTime.of(date, LocalTime.MIN);
            LocalDateTime maxtime=LocalDateTime.of(date,LocalTime.MAX);
            Map map=new HashMap<>();
            map.put("end",maxtime);
            map.put("begin",mintime);
            if (storeIds != null) { map.put("storeIds", storeIds); }

            Integer orderCount=reportMapper.orderStatistics(map);

            map.put("status",Orders.COMPLETED);
            Integer validOrderCount=reportMapper.orderStatistics(map);

            orderCountList.add(orderCount);
            validCountList.add(validOrderCount);

        }
        Integer totalOrderCount=orderCountList.stream().reduce(Integer::sum).get();
        Integer validOrderCount=validCountList.stream().reduce(Integer::sum).get();

        Double orderCompletionRate=0.0;
        if (totalOrderCount!=0){
            orderCompletionRate=validOrderCount.doubleValue()/totalOrderCount;
        }

        return OrderReportVO.builder()
                .dateList(StringUtils.join(localDateList, ","))
                .orderCountList(StringUtils.join(orderCountList, ","))
                .validOrderCountList(StringUtils.join(validCountList, ","))
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(orderCompletionRate)
                .build();
    }

    @Override
    public SalesTop10ReportVO Top10Statistics(LocalDate begin, LocalDate end) {
        LocalDateTime mintime=LocalDateTime.of(begin, LocalTime.MIN);
        LocalDateTime maxtime=LocalDateTime.of(end,LocalTime.MAX);

        List<GoodsSalesDTO> salesList=reportMapper.getSalesTop(mintime, maxtime, scopedStoreIds());
        List<String> names=salesList.stream().map(GoodsSalesDTO::getName).collect(Collectors.toList());
        List<Integer> numbers=salesList.stream().map(GoodsSalesDTO::getNumber).collect(Collectors.toList());

        String nameList=StringUtils.join(names, ",");
        String numberList=StringUtils.join(numbers, ",");

        return SalesTop10ReportVO.builder()
                .nameList(nameList)
                .numberList(numberList)
                .build();
    }

    @Override
    public void export(HttpServletResponse response) {
        LocalDate dateBegin=LocalDate.now().minusDays(30);
        LocalDate dateEnd=LocalDate.now().minusDays(1);

        BusinessDataVO businessDataVO=workSpaceService.businessData(LocalDateTime.of(dateBegin,LocalTime.MIN),LocalDateTime.of(dateEnd,LocalTime.MAX));

        InputStream in = this.getClass().getClassLoader().getResourceAsStream( "templete/file.xlsx");

        try {
            XSSFWorkbook excel=new XSSFWorkbook(in);
            XSSFSheet sheet= excel.getSheetAt(0);
            sheet.getRow(1).createCell(1).setCellValue("时间"+dateBegin+"到"+dateEnd);
            XSSFRow row=sheet.getRow(3);
            if (row == null) row = sheet.createRow(3);
            row.createCell(2).setCellValue(businessDataVO.getTurnover());
            row.createCell(4).setCellValue(businessDataVO.getOrderCompletionRate());
            row.createCell(5).setCellValue(businessDataVO.getNewUsers());

            row=sheet.getRow(4);
            if (row == null) row = sheet.createRow(4);
            row.createCell(2).setCellValue(businessDataVO.getValidOrderCount());
            row.createCell(4).setCellValue(businessDataVO.getUnitPrice());


            for (int i = 0; i < 30; i++) {
                LocalDate date=dateBegin.plusDays(i);
                BusinessDataVO businessData=workSpaceService.businessData(LocalDateTime.of(date,LocalTime.MIN),LocalDateTime.of(date,LocalTime.MAX));
                row=sheet.getRow(7+i);
                if (row == null) row = sheet.createRow(7+i);
                row.createCell(1).setCellValue(date.toString());
                row.createCell(2).setCellValue(businessData.getTurnover());
                row.createCell(3).setCellValue(businessData.getValidOrderCount());
                row.createCell(4).setCellValue(businessData.getOrderCompletionRate());
                row.createCell(5).setCellValue(businessData.getUnitPrice());
                row.createCell(6).setCellValue(businessData.getNewUsers());
            }

            ServletOutputStream out=response.getOutputStream();
            excel.write(out);

            excel.close();
            out.close();
            in.close();

        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }


}
