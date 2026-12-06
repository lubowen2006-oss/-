package com.enterprise.config;

import com.enterprise.common.Result;
import com.enterprise.common.context.UserContext;
import com.enterprise.common.exception.BusinessException;
import com.enterprise.config.mongo.ApiAccessLog;
import com.enterprise.config.mongo.ApiAccessLogService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;

/**
 * Controller 访问日志：方法、URI、用户、耗时、结果码。
 * 只记录查询串，不记录请求体/请求头，避免密码、token 落日志。
 *
 * <p>WO-08：成功、403、异常三个出口都异步写入 MongoDB（api_access_logs）。
 * 提交动作只入有界线程池，不阻塞响应；Mongo 故障不影响接口结果。</p>
 */
@Slf4j
@Aspect
@Component
// 必须在方法级 @PreAuthorize 拦截器外层，才能捕获 403 并异步写入 Mongo
@Order(Ordered.HIGHEST_PRECEDENCE)
public class WebLogAspect {

    private final ApiAccessLogService apiAccessLogService;

    public WebLogAspect(ApiAccessLogService apiAccessLogService) {
        this.apiAccessLogService = apiAccessLogService;
    }

    @Pointcut("execution(public * com.enterprise.controller..*(..))")
    public void controllerMethods() {
    }

    @Around("controllerMethods()")
    public Object logController(ProceedingJoinPoint pjp) throws Throwable {
        long start = System.currentTimeMillis();
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attrs == null ? null : attrs.getRequest();
        String method = request == null ? "-" : request.getMethod();
        String uri = request == null ? "-" : request.getRequestURI();
        String query = request == null ? "" : maskQuery(request.getQueryString());
        // 异步线程不能依赖 ThreadLocal，方法开始时捕获
        String traceId = MDC.get("traceId");
        Long userId = UserContext.getUserId();
        String role = UserContext.getRole();

        try {
            Object result = pjp.proceed();
            long cost = System.currentTimeMillis() - start;
            Integer code = result instanceof Result<?> r ? r.getCode() : null;
            log.info("[HTTP] {} {} query={} userId={} role={} cost={}ms code={}",
                    method, uri, query, userId, role, cost, code);
            writeAccessLog(traceId, method, uri, query, userId, role,
                    code == null ? 200 : code, cost, request);
            return result;
        } catch (AccessDeniedException e) {
            // F2：方法级权限拒绝属于预期业务结果，用 WARN 记录，避免污染 error.log
            long cost = System.currentTimeMillis() - start;
            log.warn("[HTTP-DENIED] {} {} userId={} role={} cost={}ms",
                    method, uri, userId, role, cost);
            writeAccessLog(traceId, method, uri, query, userId, role, 403, cost, request);
            throw e;
        } catch (BusinessException e) {
            // WO-10A：业务校验/越权属于预期结果，用 WARN 记录；不写 ERROR，不污染 error.log
            long cost = System.currentTimeMillis() - start;
            log.warn("[HTTP-BIZ] {} {} userId={} role={} cost={}ms code={}",
                    method, uri, userId, role, cost, e.getCode());
            writeAccessLog(traceId, method, uri, query, userId, role, e.getCode(), cost, request);
            throw e;
        } catch (HttpMessageNotReadableException | MethodArgumentTypeMismatchException
                 | MissingServletRequestParameterException | BindException e) {
            // F3：客户端参数异常属于预期结果，WARN + Mongo code=400，不能让切面先打成 ERROR
            long cost = System.currentTimeMillis() - start;
            log.warn("[HTTP-BAD-REQUEST] {} {} userId={} role={} cost={}ms error={}",
                    method, uri, userId, role, cost, e.getClass().getSimpleName());
            writeAccessLog(traceId, method, uri, query, userId, role, 400, cost, request);
            throw e;
        } catch (Throwable e) {
            long cost = System.currentTimeMillis() - start;
            log.error("[HTTP-ERROR] {} {} userId={} role={} cost={}ms error={}",
                    method, uri, userId, role, cost, e.getMessage());
            writeAccessLog(traceId, method, uri, query, userId, role, 500, cost, request);
            throw e;
        }
    }

    /**
     * 异步提交访问日志；任何异常都在此吞掉，绝不影响原接口响应。
     */
    private void writeAccessLog(String traceId, String method, String uri, String query,
                                Long userId, String role, int code, long costMs,
                                HttpServletRequest request) {
        try {
            apiAccessLogService.saveAsync(ApiAccessLog.builder()
                    .traceId(traceId)
                    .method(method)
                    .uri(uri)
                    .query(query)
                    .userId(userId)
                    .role(role)
                    .code(code)
                    .costMs(costMs)
                    .clientIp(request == null ? "-" : request.getRemoteAddr())
                    .timestamp(Instant.now())
                    .build());
        } catch (RuntimeException e) {
            log.warn("Mongo 访问日志提交失败 uri={} cause={}", uri, e.getClass().getSimpleName());
        }
    }

    private String maskQuery(String query) {
        if (query == null || query.isBlank()) {
            return "-";
        }
        String masked = query
                .replaceAll("(?i)(password|passwd|pwd|token|authorization|api[-_]?key)=([^&]*)", "$1=***")
                .replace("\r", " ")
                .replace("\n", " ");
        return masked.length() > 300 ? masked.substring(0, 300) + "..." : masked;
    }
}
