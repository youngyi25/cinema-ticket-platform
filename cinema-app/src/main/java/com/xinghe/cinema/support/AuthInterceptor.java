package com.xinghe.cinema.support;

import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.AuthUser;
import com.xinghe.cinema.common.auth.RequireRole;
import com.xinghe.cinema.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.regex.Pattern;

/**
 * 默认保护业务接口；公开查询、登录和 Mock 渠道回调白名单显式列出。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final Pattern PUBLIC_GET = Pattern.compile(
            "^/(?:movie/list|movie/\\d+|cinema/list|cinema/\\d+|cinema/\\d+/halls|"
                    + "cinema/hall/\\d+|cinema/hall/\\d+/seats|session/list|session/by-movie|"
                    + "session/\\d+|session/\\d+/seatmap|price/preview|price/rule|price/version/list)$");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (isPublic(request, path)) {
            return true;
        }

        AuthUser user = AuthContext.require(request.getSession(false));
        RequireRole role = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), RequireRole.class);
        if (role == null) {
            role = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RequireRole.class);
        }
        if (role != null && !role.value().equals(user.role())) {
            throw new BizException(403, "没有权限执行该操作");
        }
        return true;
    }

    private boolean isPublic(HttpServletRequest request, String path) {
        if (path.equals("/api/auth/login") || path.equals("/api/auth/register")
                || path.equals("/api/auth/logout")) {
            return true;
        }
        if (request.getMethod().equals("POST") && path.equals("/payment/callback")) {
            return true;
        }
        return request.getMethod().equals("GET") && PUBLIC_GET.matcher(path).matches();
    }
}
