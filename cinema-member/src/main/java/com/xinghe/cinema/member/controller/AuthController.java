package com.xinghe.cinema.member.controller;

import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.AuthUser;
import com.xinghe.cinema.common.result.Result;
import com.xinghe.cinema.member.dto.LoginRequest;
import com.xinghe.cinema.member.dto.RegisterRequest;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.service.MemberAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final MemberAuthService authService;

    public AuthController(MemberAuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public Result<AuthUser> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        Member member = authService.authenticate(req.getUsername(), req.getPassword());
        return Result.ok(establishSession(member, request));
    }

    @PostMapping("/register")
    public Result<AuthUser> register(@Valid @RequestBody RegisterRequest req, HttpServletRequest request) {
        Member member = authService.register(req);
        return Result.ok(establishSession(member, request));
    }

    private AuthUser establishSession(Member member, HttpServletRequest request) {
        HttpSession old = request.getSession(false);
        if (old != null) {
            old.invalidate();
        }
        AuthUser user = new AuthUser(member.getId(), member.getUsername(), member.getNickname(), member.getRole());
        HttpSession session = request.getSession(true);
        session.setAttribute(AuthContext.SESSION_KEY, user);
        return user;
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return Result.ok();
    }

    @GetMapping("/me")
    public Result<AuthUser> me(HttpSession session) {
        return Result.ok(AuthContext.require(session));
    }
}
