package com.xinghe.cinema.support;

import com.xinghe.cinema.member.dto.MemberCreateRequest;
import com.xinghe.cinema.member.entity.Member;
import com.xinghe.cinema.member.service.MemberAuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountBootstrapInitializerTest {

    @Mock
    private MemberAuthService authService;

    private AccountBootstrapInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new AccountBootstrapInitializer(authService);
        ReflectionTestUtils.setField(initializer, "enabled", true);
        ReflectionTestUtils.setField(initializer, "userUsername", "bootstrap-user");
        ReflectionTestUtils.setField(initializer, "userPassword", "");
        ReflectionTestUtils.setField(initializer, "userPhone", "13900000001");
        ReflectionTestUtils.setField(initializer, "adminUsername", "bootstrap-admin");
        ReflectionTestUtils.setField(initializer, "adminPassword", "runtime-only");
        ReflectionTestUtils.setField(initializer, "adminPhone", "13900000002");
    }

    @Test
    void createsAdminWithAnotherPhoneWhenPreferredPhoneIsOccupied() {
        when(authService.findByPhone(anyString()))
                .thenReturn(new Member(), (Member) null);
        Member created = new Member();
        created.setUsername("bootstrap-admin");
        created.setRole("ADMIN");
        when(authService.createAccount(any())).thenReturn(created);

        initializer.run(null);

        ArgumentCaptor<MemberCreateRequest> request = ArgumentCaptor.forClass(MemberCreateRequest.class);
        verify(authService).createAccount(request.capture());
        assertThat(request.getValue().getUsername()).isEqualTo("bootstrap-admin");
        assertThat(request.getValue().getPhone()).isNotEqualTo("13900000002");
    }
}
