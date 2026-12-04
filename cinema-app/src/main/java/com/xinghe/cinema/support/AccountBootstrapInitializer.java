package com.xinghe.cinema.support;

import com.xinghe.cinema.common.auth.AuthRoles;
import com.xinghe.cinema.member.dto.MemberCreateRequest;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.service.MemberAuthService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 本地演示账号引导。密码只从环境变量读取；未配置时跳过创建。
 */
@Slf4j
@Order(1)
@Component
public class AccountBootstrapInitializer implements ApplicationRunner {

    private final MemberAuthService authService;

    @Value("${cinema.bootstrap.enabled:true}")
    private boolean enabled;

    @Value("${cinema.bootstrap.user-username:}")
    private String userUsername;

    @Value("${cinema.bootstrap.user-password:}")
    private String userPassword;

    @Value("${cinema.bootstrap.user-phone:13900000001}")
    private String userPhone;

    @Value("${cinema.bootstrap.admin-username:}")
    private String adminUsername;

    @Value("${cinema.bootstrap.admin-password:}")
    private String adminPassword;

    @Value("${cinema.bootstrap.admin-phone:13900000002}")
    private String adminPhone;

    public AccountBootstrapInitializer(MemberAuthService authService) {
        this.authService = authService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        ensure(userUsername, userPassword, AuthRoles.USER, userPhone, "演示用户");
        ensure(adminUsername, adminPassword, AuthRoles.ADMIN, adminPhone, "影院管理员");
    }

    private void ensure(String username, String configuredPassword, String role, String preferredPhone, String nickname) {
        if (username == null || username.isBlank()
                || configuredPassword == null || configuredPassword.isBlank()) {
            log.warn("未同时配置演示账号用户名和密码，跳过创建 role={}", role);
            return;
        }
        if (authService.findByUsername(username) != null) {
            return;
        }
        MemberCreateRequest req = new MemberCreateRequest();
        req.setUsername(username);
        req.setPassword(configuredPassword);
        req.setRole(role);
        req.setPhone(availablePhone(preferredPhone, username));
        req.setNickname(nickname);
        Member member = authService.createAccount(req);
        log.warn("已创建本地演示账号 username={} role={} memberId={}",
                member.getUsername(), member.getRole(), member.getId());
    }

    private String availablePhone(String preferredPhone, String username) {
        if (preferredPhone != null && !preferredPhone.isBlank()
                && authService.findByPhone(preferredPhone) == null) {
            return preferredPhone.trim();
        }
        long seed = Integer.toUnsignedLong(username.trim().toLowerCase(Locale.ROOT).hashCode());
        for (int offset = 0; offset < 10_000; offset++) {
            String candidate = String.format(Locale.ROOT, "199%08d", (seed + offset) % 100_000_000L);
            if (authService.findByPhone(candidate) == null) {
                return candidate;
            }
        }
        throw new IllegalStateException("无法为本地演示账号分配手机号");
    }
}
