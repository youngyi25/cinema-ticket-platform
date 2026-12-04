package com.xinghe.cinema.member.controller;

import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.RequireRole;
import com.xinghe.cinema.common.result.Result;
import com.xinghe.cinema.member.dto.MemberCreateRequest;
import com.xinghe.cinema.member.entity.Coupon;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.service.MemberAuthService;
import com.xinghe.cinema.member.service.MemberService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * member-service 对外接口。
 */
@RestController
@RequestMapping("/member")
public class MemberController {

    private final MemberService memberService;
    private final MemberAuthService authService;

    public MemberController(MemberService memberService, MemberAuthService authService) {
        this.memberService = memberService;
        this.authService = authService;
    }

    @GetMapping("/{id}")
    public Result<Member> detail(@PathVariable Long id, HttpSession session) {
        memberService.assertSelfOrAdmin(id, AuthContext.require(session));
        return Result.ok(memberService.getRequired(id));
    }

    @PostMapping
    @RequireRole("ADMIN")
    public Result<Member> create(@Valid @RequestBody MemberCreateRequest req) {
        return Result.ok(authService.createAccount(req));
    }

    @GetMapping("/{id}/coupons")
    public Result<List<Coupon>> coupons(@PathVariable Long id, HttpSession session) {
        memberService.assertSelfOrAdmin(id, AuthContext.require(session));
        return Result.ok(memberService.listCoupons(id));
    }

    @PostMapping("/coupon")
    @RequireRole("ADMIN")
    public Result<Coupon> issueCoupon(@RequestBody Coupon coupon) {
        return Result.ok(memberService.issueCoupon(coupon));
    }
}
