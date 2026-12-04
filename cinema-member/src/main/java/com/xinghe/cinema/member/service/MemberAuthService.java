package com.xinghe.cinema.member.service;

import com.xinghe.cinema.common.auth.AuthRoles;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.member.dto.MemberCreateRequest;
import com.xinghe.cinema.member.dto.RegisterRequest;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.mapper.MemberMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 账号认证与建号。密码只以 BCrypt 哈希持久化。
 */
@Service
public class MemberAuthService {

    private final MemberMapper memberMapper;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public MemberAuthService(MemberMapper memberMapper) {
        this.memberMapper = memberMapper;
    }

    public Member authenticate(String username, String rawPassword) {
        Member member = memberMapper.findByUsername(normalize(username));
        if (member == null || !passwordEncoder.matches(rawPassword, member.getPasswordHash())) {
            throw new BizException(401, "用户名或密码错误");
        }
        if (member.getStatus() == null || member.getStatus() != 1) {
            throw new BizException(403, "账号已被禁用");
        }
        return member;
    }

    public Member findByUsername(String username) {
        return memberMapper.findByUsername(normalize(username));
    }

    public Member findByPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        return memberMapper.findByPhone(phone.trim());
    }

    public Member createAccount(MemberCreateRequest req) {
        String username = normalize(req.getUsername());
        if (memberMapper.findByUsername(username) != null) {
            throw new BizException("用户名已存在");
        }
        String phone = normalizePhone(req.getPhone());
        if (memberMapper.findByPhone(phone) != null) {
            throw new BizException("手机号已注册");
        }
        Member member = new Member();
        member.setUsername(username);
        member.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        member.setPhone(phone);
        member.setNickname(normalizeNickname(req.getNickname(), username));
        member.setRole(req.getRole() == null || req.getRole().isBlank() ? AuthRoles.USER : req.getRole());
        member.setStatus(1);
        member.setCreatedAt(LocalDateTime.now());
        try {
            memberMapper.insert(member);
        } catch (DataIntegrityViolationException ex) {
            throw new BizException("用户名或手机号已存在");
        }
        return member;
    }

    public Member register(RegisterRequest req) {
        if (req.getPassword() == null || !req.getPassword().equals(req.getConfirmPassword())) {
            throw new BizException("两次输入的密码不一致");
        }
        MemberCreateRequest createRequest = new MemberCreateRequest();
        createRequest.setUsername(req.getUsername());
        createRequest.setPassword(req.getPassword());
        createRequest.setPhone(req.getPhone());
        createRequest.setNickname(req.getNickname());
        createRequest.setRole(AuthRoles.USER);
        return createAccount(createRequest);
    }

    public Member ensureAccount(String username, String rawPassword, String role, String phone, String nickname) {
        Member exists = memberMapper.findByUsername(normalize(username));
        if (exists != null) {
            return exists;
        }
        MemberCreateRequest req = new MemberCreateRequest();
        req.setUsername(username);
        req.setPassword(rawPassword);
        req.setPhone(phone);
        req.setNickname(nickname);
        req.setRole(role);
        return createAccount(req);
    }

    public PasswordEncoder encoder() {
        return passwordEncoder;
    }

    private String normalize(String username) {
        if (username == null || username.isBlank()) {
            throw new BizException("用户名不能为空");
        }
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            throw new BizException("手机号不能为空");
        }
        String normalized = phone.trim();
        if (!normalized.matches("^1[3-9]\\d{9}$")) {
            throw new BizException("请输入正确的 11 位手机号");
        }
        return normalized;
    }

    private String normalizeNickname(String nickname, String fallback) {
        if (nickname == null || nickname.isBlank()) {
            return fallback;
        }
        String normalized = nickname.trim();
        if (normalized.length() > 64) {
            throw new BizException("昵称不能超过 64 个字符");
        }
        return normalized;
    }
}
