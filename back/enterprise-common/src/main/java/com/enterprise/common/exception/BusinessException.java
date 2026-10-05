package com.enterprise.common.exception;

/**
 * WO-10A：业务异常。
 *
 * <ul>
 *   <li>{@code code=400}：业务校验失败，HTTP 200 + body code=400；</li>
 *   <li>{@code code=403}：越权，HTTP 403 + body code=403。</li>
 * </ul>
 *
 * <p>由 {@code GlobalExceptionHandler} 统一以 WARN 记录，不污染 error.log。</p>
 */
public class BusinessException extends RuntimeException {

    private final int code;

    public BusinessException(String message) {
        this(400, message);
    }

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    public BusinessException(int code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
