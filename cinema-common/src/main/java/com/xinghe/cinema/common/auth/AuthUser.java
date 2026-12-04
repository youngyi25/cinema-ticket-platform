package com.xinghe.cinema.common.auth;

import java.io.Serializable;

/**
 * 登录会话中的最小用户信息，禁止放入密码哈希等敏感字段。
 */
public record AuthUser(Long id, String username, String nickname, String role) implements Serializable {
}
