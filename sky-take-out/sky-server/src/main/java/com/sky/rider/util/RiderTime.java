package com.sky.rider.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 骑手端统一时间格式（字符串输出，避免 LocalDateTime 被序列化成数组）。
 */
public final class RiderTime {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private RiderTime() {
    }

    public static String now() {
        return LocalDateTime.now().format(FORMATTER);
    }

    public static String fmt(LocalDateTime time) {
        return time == null ? null : time.format(FORMATTER);
    }
}
