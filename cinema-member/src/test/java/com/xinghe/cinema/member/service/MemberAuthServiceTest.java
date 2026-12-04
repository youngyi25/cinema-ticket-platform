package com.xinghe.cinema.member.service;

import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.member.dto.RegisterRequest;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.mapper.MemberMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberAuthServiceTest {

    @Mock
    private MemberMapper memberMapper;

    private MemberAuthService authService;

    @BeforeEach
    void setUp() {
        authService = new MemberAuthService(memberMapper);
    }

    @Test
    void registrationCreatesNormalUserWithHashedPassword() {
        RegisterRequest request = request("MovieFan", "13800138000", "电影迷");

        Member member = authService.register(request);

        ArgumentCaptor<Member> inserted = ArgumentCaptor.forClass(Member.class);
        verify(memberMapper).insert(inserted.capture());
        assertThat(inserted.getValue()).isSameAs(member);
        assertThat(member.getUsername()).isEqualTo("moviefan");
        assertThat(member.getNickname()).isEqualTo("电影迷");
        assertThat(member.getPhone()).isEqualTo("13800138000");
        assertThat(member.getRole()).isEqualTo("USER");
        assertThat(member.getStatus()).isEqualTo(1);
        assertThat(member.getPasswordHash()).isNotEqualTo("StrongPass123");
        assertThat(authService.encoder().matches("StrongPass123", member.getPasswordHash())).isTrue();
    }

    @Test
    void registrationRejectsMismatchedPasswordConfirmation() {
        RegisterRequest request = request("movie_fan", "13800138000", "电影迷");
        request.setConfirmPassword("AnotherPass123");

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(BizException.class)
                .hasMessage("两次输入的密码不一致");
        verify(memberMapper, never()).insert(any(Member.class));
    }

    @Test
    void registrationRejectsDuplicateUsername() {
        RegisterRequest request = request("movie_fan", "13800138000", "电影迷");
        when(memberMapper.findByUsername("movie_fan")).thenReturn(new Member());

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(BizException.class)
                .hasMessage("用户名已存在");
        verify(memberMapper, never()).insert(any(Member.class));
    }

    @Test
    void registrationRejectsDuplicatePhone() {
        RegisterRequest request = request("movie_fan", "13800138000", "电影迷");
        when(memberMapper.findByPhone("13800138000")).thenReturn(new Member());

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(BizException.class)
                .hasMessage("手机号已注册");
        verify(memberMapper, never()).insert(any(Member.class));
    }

    private RegisterRequest request(String username, String phone, String nickname) {
        RegisterRequest request = new RegisterRequest();
        request.setUsername(username);
        request.setPassword("StrongPass123");
        request.setConfirmPassword("StrongPass123");
        request.setPhone(phone);
        request.setNickname(nickname);
        return request;
    }
}
