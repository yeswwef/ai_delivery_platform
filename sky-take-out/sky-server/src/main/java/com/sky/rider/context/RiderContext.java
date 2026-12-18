package com.sky.rider.context;

/**
 * 骑手端登录上下文（只在 /rider/** 请求线程内有效）。
 */
public class RiderContext {

    private static final ThreadLocal<Long> RIDER_ID = new ThreadLocal<>();

    public static void setRiderId(Long riderId) {
        RIDER_ID.set(riderId);
    }

    public static Long getRiderId() {
        return RIDER_ID.get();
    }

    public static void clear() {
        RIDER_ID.remove();
    }
}
