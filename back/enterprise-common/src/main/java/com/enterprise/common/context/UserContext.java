package com.enterprise.common.context;

/**
 * 使用 ThreadLocal 存储当前请求的用户信息
 */
public class UserContext {

    private static final ThreadLocal<Long> currentUserId = new ThreadLocal<>();
    private static final ThreadLocal<String> currentUserRole = new ThreadLocal<>();
    private static final ThreadLocal<Long> currentUserDepartmentId = new ThreadLocal<>();

    public static void setUserId(Long userId) {
        currentUserId.set(userId);
    }

    public static Long getUserId() {
        return currentUserId.get();
    }

    public static void setRole(String role) {
        currentUserRole.set(role);
    }

    public static String getRole() {
        return currentUserRole.get();
    }

    public static void setDepartmentId(Long departmentId) {
        currentUserDepartmentId.set(departmentId);
    }

    public static Long getDepartmentId() {
        return currentUserDepartmentId.get();
    }

    public static void clear() {
        currentUserId.remove();
        currentUserRole.remove();
        currentUserDepartmentId.remove();
    }
}
