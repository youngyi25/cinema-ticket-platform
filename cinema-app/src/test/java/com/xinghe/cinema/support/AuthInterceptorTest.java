package com.xinghe.cinema.support;

import com.xinghe.cinema.common.auth.AuthContext;
import com.xinghe.cinema.common.auth.AuthRoles;
import com.xinghe.cinema.common.auth.AuthUser;
import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.member.controller.AuthController;
import com.xinghe.cinema.member.dto.RegisterRequest;
import com.xinghe.cinema.member.service.MemberAuthService;
import com.xinghe.cinema.order.controller.AdminOrderController;
import com.xinghe.cinema.order.controller.OrderController;
import com.xinghe.cinema.order.entity.Order;
import com.xinghe.cinema.order.service.AdminOrderService;
import com.xinghe.cinema.order.service.OrderChangeService;
import com.xinghe.cinema.order.service.OrderRefundService;
import com.xinghe.cinema.order.service.OrderService;
import com.xinghe.cinema.order.service.ReconcileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthInterceptorTest {

    private final AuthInterceptor interceptor = new AuthInterceptor();

    @Test
    void anonymousRequestIsRejectedBeforeController() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/order/admin/dashboard");
        HandlerMethod handler = adminHandler();

        assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse(), handler))
                .isInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(401);
    }

    @Test
    void registrationEndpointIsPublic() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/register");
        AuthController controller = new AuthController(mock(MemberAuthService.class));
        Method method = AuthController.class.getMethod("register", RegisterRequest.class, HttpServletRequest.class);
        HandlerMethod handler = new HandlerMethod(controller, method);

        assertThat(interceptor.preHandle(request, new MockHttpServletResponse(), handler)).isTrue();
    }

    @Test
    void ordinaryUserCannotCallAdminEndpoint() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/order/admin/dashboard");
        request.setSession(session(new AuthUser(7L, "user", "普通用户", AuthRoles.USER)));

        assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse(), adminHandler()))
                .isInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(403);
    }

    @Test
    void ordinaryUserCannotReadAnotherMembersOrder() {
        OrderService orderService = mock(OrderService.class);
        Order ownerOrder = new Order();
        ownerOrder.setId(88L);
        ownerOrder.setMemberId(9L);
        when(orderService.getRequired(88L)).thenReturn(ownerOrder);
        OrderController controller = new OrderController(orderService, mock(OrderRefundService.class),
                mock(OrderChangeService.class), mock(ReconcileService.class));
        HttpSession session = session(new AuthUser(7L, "user", "普通用户", AuthRoles.USER));

        assertThatThrownBy(() -> controller.detail(88L, session))
                .isInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(403);
    }

    private HandlerMethod adminHandler() throws NoSuchMethodException {
        AdminOrderController controller = new AdminOrderController(mock(AdminOrderService.class));
        Method method = AdminOrderController.class.getMethod("dashboard");
        return new HandlerMethod(controller, method);
    }

    private HttpSession session(AuthUser user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AuthContext.SESSION_KEY, user);
        return session;
    }
}
