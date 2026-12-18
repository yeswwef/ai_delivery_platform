package com.sky.handler;

import com.sky.exception.BaseException;
import com.sky.exception.StoreAccessException;
import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器，处理项目中抛出的业务异常
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * 捕获业务异常
     * @param ex
     * @return
     */
    @ExceptionHandler
    public Result exceptionHandler(BaseException ex){
        log.error("异常信息：{}", ex.getMessage());
        return Result.error(ex.getMessage());
    }

    /**
     * 门店越权必须返回 403，而不是 200 + code=0。
     * 前端和网关都依赖 HTTP 状态码做统一处理。
     */
    @ExceptionHandler(StoreAccessException.class)
    public ResponseEntity<Result> storeAccessHandler(StoreAccessException ex) {
        log.warn("门店越权/门店上下文缺失：{}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(ex.getMessage()));
    }

    @ExceptionHandler(com.sky.rider.exception.RiderForbiddenException.class)
    public ResponseEntity<Result> riderForbiddenHandler(com.sky.rider.exception.RiderForbiddenException ex) {
        log.warn("骑手端 403：{}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(ex.getMessage()));
    }

}
