package org.sn.platform.system.common;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse handleIllegalArgument(IllegalArgumentException exception, HttpServletRequest request) {
        log.warn("[系统异常处理] 资源不存在 uri={} method={} message={}",
                request.getRequestURI(), request.getMethod(), exception.getMessage(), exception);
        return new ErrorResponse(LocalDateTime.now(), HttpStatus.NOT_FOUND.value(), exception.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse handleIllegalState(IllegalStateException exception, HttpServletRequest request) {
        log.warn("[系统异常处理] 业务状态冲突 uri={} method={} message={}",
                request.getRequestURI(), request.getMethod(), exception.getMessage(), exception);
        return new ErrorResponse(LocalDateTime.now(), HttpStatus.CONFLICT.value(), exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleValidation(MethodArgumentNotValidException exception, HttpServletRequest request) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .orElse("请求参数校验失败");
        log.warn("[系统异常处理] 请求参数校验失败 uri={} method={} message={}",
                request.getRequestURI(), request.getMethod(), message, exception);
        return new ErrorResponse(LocalDateTime.now(), HttpStatus.BAD_REQUEST.value(), message);
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ErrorResponse handleUnknown(Exception exception, HttpServletRequest request) {
        log.error("[系统异常处理] 未捕获异常 uri={} method={} error={}",
                request.getRequestURI(), request.getMethod(), exception.getMessage(), exception);
        return new ErrorResponse(LocalDateTime.now(), HttpStatus.INTERNAL_SERVER_ERROR.value(), "系统内部异常");
    }

    public record ErrorResponse(LocalDateTime timestamp, int status, String message) {
    }
}
