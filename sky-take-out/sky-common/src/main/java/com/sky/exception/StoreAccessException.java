package com.sky.exception;

/**
 * 缺少或非法门店上下文。
 */
public class StoreAccessException extends BaseException {

    public StoreAccessException(String msg) {
        super(msg);
    }
}
