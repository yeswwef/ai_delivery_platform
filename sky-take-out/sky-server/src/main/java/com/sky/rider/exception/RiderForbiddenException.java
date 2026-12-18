package com.sky.rider.exception;

import com.sky.exception.BaseException;

/**
 * 骑手端 403（禁用/未审核/未培训/健康证过期等）。
 */
public class RiderForbiddenException extends BaseException {
    public RiderForbiddenException(String msg) {
        super(msg);
    }
}
