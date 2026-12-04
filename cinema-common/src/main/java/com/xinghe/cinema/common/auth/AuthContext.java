package com.xinghe.cinema.common.auth;

import com.xinghe.cinema.common.exception.BizException;
import jakarta.servlet.http.HttpSession;

/**
 * 服务端身份上下文。业务代码只能从 Session 读取身份，不能信任请求参数中的 memberId/role。
 */
public final class AuthContext {

    public static final String SESSION_KEY = "CINEMA_AUTH_USER";

    private AuthContext() {
    }

    public static AuthUser get(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(SESSION_KEY);
        return value instanceof AuthUser user ? user : null;
    }

    public static AuthUser require(HttpSession session) {
        AuthUser user = get(session);
        if (user == null) {
            throw new BizException(401, "请先登录");
        }
        return user;
    }

    public static Long requireMemberId(HttpSession session) {
        return require(session).id();
    }

    public static boolean isAdmin(AuthUser user) {
        return user != null && AuthRoles.ADMIN.equals(user.role());
    }
}
