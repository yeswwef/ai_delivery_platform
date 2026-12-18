package com.sky.context;

public class BaseContext {

    public static ThreadLocal<Long> threadLocal = new ThreadLocal<>();
    public static ThreadLocal<Long> merchantThreadLocal = new ThreadLocal<>();
    public static ThreadLocal<Long> storeThreadLocal = new ThreadLocal<>();
    public static ThreadLocal<String> roleThreadLocal = new ThreadLocal<>();
    public static ThreadLocal<String> dataScopeThreadLocal = new ThreadLocal<>();

    public static void setCurrentId(Long id) {
        threadLocal.set(id);
    }

    public static Long getCurrentId() {
        return threadLocal.get();
    }

    public static void removeCurrentId() {
        threadLocal.remove();
    }

    public static void setMerchantId(Long merchantId) {
        merchantThreadLocal.set(merchantId);
    }

    public static Long getMerchantId() {
        return merchantThreadLocal.get();
    }

    public static void setStoreId(Long storeId) {
        storeThreadLocal.set(storeId);
    }

    public static Long getStoreId() {
        return storeThreadLocal.get();
    }

    public static void setRole(String role) {
        roleThreadLocal.set(role);
    }

    public static String getRole() {
        return roleThreadLocal.get();
    }

    public static void setDataScope(String dataScope) {
        dataScopeThreadLocal.set(dataScope);
    }

    public static String getDataScope() {
        return dataScopeThreadLocal.get();
    }

    public static void clear() {
        threadLocal.remove();
        merchantThreadLocal.remove();
        storeThreadLocal.remove();
        roleThreadLocal.remove();
        dataScopeThreadLocal.remove();
    }
}
