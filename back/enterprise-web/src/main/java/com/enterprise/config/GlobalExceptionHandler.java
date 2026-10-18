package com.enterprise.config;

import com.enterprise.common.Result;
import com.enterprise.common.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * WO-10A：业务异常。
     * <ul>
     *   <li>code=403：HTTP 403 + body code=403；</li>
     *   <li>其它（默认 400）：HTTP 200 + body code=400，只记 WARN，不污染 error.log。</li>
     * </ul>
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<?>> handleBusiness(BusinessException e) {
        if (e.getCode() == 403) {
            log.warn("业务越权：{}", e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Result.error(403, e.getMessage()));
        }
        log.warn("业务校验失败：{}", e.getMessage());
        return ResponseEntity.ok(Result.error(e.getCode(), e.getMessage()));
    }

    /**
     * 方法级 @PreAuthorize 拒绝访问时，必须返回 HTTP 403 + body code=403。
     * 若交给下面的 Exception 兜底会变成 500，因此这里显式处理（含 Security 6 的
     * AuthorizationDeniedException，它是 AccessDeniedException 的子类）。
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<?>> handleAccessDenied(AccessDeniedException e) {
        log.warn("访问被拒绝：没有权限访问该接口");
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(403, "没有权限访问该接口"));
    }

    /**
     * 认证异常统一返回 HTTP 401 + body code=401。
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Result<?>> handleAuthentication(AuthenticationException e) {
        log.warn("认证失败：{}", e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Result.error(401, "未登录或token无效"));
    }

    /**
     * F3：客户端请求体不是合法 JSON（空 body、截断的 {@code {}）属于客户端参数错误，
     * 返回 HTTP 200 + body code=400，只记 WARN，不落 ERROR。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<?>> handleMessageNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体格式不正确：{}", e.getMessage());
        return ResponseEntity.ok(Result.error(400, "请求体格式不正确"));
    }

    /**
     * F3：路径/查询参数类型不匹配（如 /instance/LEAVE/abc）属于客户端参数错误。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<?>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("请求参数类型不正确：name={} value={}", e.getName(), e.getValue());
        return ResponseEntity.ok(Result.error(400, "请求参数类型不正确"));
    }

    /**
     * F3：缺少必要的查询参数。
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<?>> handleMissingParameter(MissingServletRequestParameterException e) {
        log.warn("缺少必要请求参数：{}", e.getParameterName());
        return ResponseEntity.ok(Result.error(400, "缺少必要请求参数"));
    }

    /**
     * F3：@Valid 请求体校验失败（含 BindException）。
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<Result<?>> handleValidation(BindException e) {
        log.warn("请求参数校验失败：{}", e.getFieldError() == null
                ? e.getMessage() : e.getFieldError().getDefaultMessage());
        return ResponseEntity.ok(Result.error(400, "请求参数校验失败"));
    }

    /**
     * WO-12：multipart 超过 5MB 时在进入 Controller 前抛出，属于客户端参数错误。
     * 返回 HTTP 200 + 业务错误并只记 WARN，避免落 ERROR / 返回 500。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<?> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        log.warn("上传文件超过大小限制：{}", e.getMessage());
        return Result.error("图片大小不能超过5MB");
    }

    @ExceptionHandler(RuntimeException.class)
    public Result<?> handleRuntimeException(RuntimeException e) {
        log.error("服务器内部错误", e);
        return Result.error("服务器内部错误，请稍后重试");
    }

    @ExceptionHandler(Exception.class)
    public Result<?> handleException(Exception e) {
        log.error("系统异常", e);
        return Result.error("系统异常，请稍后重试");
    }
}
