package com.xinghe.cinema.order.service;

import com.xinghe.cinema.common.enums.OrderStatus;
import com.xinghe.cinema.member.service.MemberService;
import com.xinghe.cinema.order.entity.Order;
import com.xinghe.cinema.order.entity.OrderItem;
import com.xinghe.cinema.order.mapper.OrderItemMapper;
import com.xinghe.cinema.order.mapper.OrderMapper;
import com.xinghe.cinema.order.mapper.RefundRecordMapper;
import com.xinghe.cinema.payment.callback.PaymentCallbackHandler;
import com.xinghe.cinema.payment.service.RefundService;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderPaymentCallbackServiceTest {

    @Mock
    private OrderMapper orderMapper;
    @Mock
    private OrderItemMapper orderItemMapper;
    @Mock
    private TicketService ticketService;
    @Mock
    private RefundService paymentRefundService;
    @Mock
    private RefundRecordMapper refundRecordMapper;
    @Mock
    private MemberService memberService;
    @Mock
    private SessionService sessionService;
    @Mock
    private SeatReleaseTaskService seatReleaseTaskService;

    private OrderPaymentCallbackService service;

    @BeforeEach
    void setUp() {
        service = new OrderPaymentCallbackService(orderMapper, orderItemMapper, ticketService,
                paymentRefundService, refundRecordMapper, memberService, sessionService,
                seatReleaseTaskService);
        OrderItem item = new OrderItem();
        item.setOrderId(11L);
        item.setSeatId(101L);
        item.setPrice(new BigDecimal("45.00"));
        when(orderItemMapper.listByOrder(11L)).thenReturn(List.of(item));
    }

    @Test
    void firstCallbackMarksPaidIssuesTicketAndMarksIssued() {
        Order waiting = order(OrderStatus.WAIT_PAY);
        Order paid = order(OrderStatus.PAID);
        Order issued = order(OrderStatus.ISSUED);
        when(orderMapper.findByOrderNo("O-11")).thenReturn(waiting);
        when(orderMapper.markPaid(11L, "P-11")).thenReturn(1);
        when(orderMapper.selectById(11L)).thenReturn(paid, issued);
        when(orderMapper.markIssued(11L)).thenReturn(1);

        PaymentCallbackHandler.CallbackResult result =
                service.onPaySuccess("O-11", "P-11", new BigDecimal("90.00"));

        assertThat(result.success()).isTrue();
        verify(ticketService).issue(eq(11L), eq(21L), anyList());
        verify(orderMapper).markIssued(11L);
        verify(paymentRefundService, never()).refund(
                eq(11L), eq("O-11"), eq(new BigDecimal("90.00")), eq(BigDecimal.ZERO),
                eq("出票失败，款项原路退回"), eq("ISSUE_FAILURE:11"));
    }

    @Test
    void replayOfIssuedOrderOnlyReplaysIdempotentTicketing() {
        Order issued = order(OrderStatus.ISSUED);
        when(orderMapper.findByOrderNo("O-11")).thenReturn(issued);

        PaymentCallbackHandler.CallbackResult result =
                service.onPaySuccess("O-11", "P-11", new BigDecimal("90.00"));

        assertThat(result.success()).isTrue();
        verify(ticketService).issue(eq(11L), eq(21L), anyList());
        verify(orderMapper, never()).markPaid(11L, "P-11");
        verify(orderMapper, never()).markIssued(11L);
        verify(paymentRefundService, never()).refund(
                eq(11L), eq("O-11"), eq(new BigDecimal("90.00")), eq(BigDecimal.ZERO),
                eq("出票失败，款项原路退回"), eq("ISSUE_FAILURE:11"));
    }

    @Test
    void paidWithoutTicketRepairCompletesMissingIssuedTransition() {
        Order paid = order(OrderStatus.PAID);
        Order issued = order(OrderStatus.ISSUED);
        when(orderMapper.findByOrderNo("O-11")).thenReturn(paid);
        when(orderMapper.markIssued(11L)).thenReturn(1);
        when(orderMapper.selectById(11L)).thenReturn(issued);

        PaymentCallbackHandler.CallbackResult result = service.repairPaidWithoutTicket("O-11");

        assertThat(result.success()).isTrue();
        verify(ticketService).issue(eq(11L), eq(21L), anyList());
        verify(orderMapper).markIssued(11L);
    }

    private Order order(OrderStatus status) {
        Order order = new Order();
        order.setId(11L);
        order.setOrderNo("O-11");
        order.setSessionId(21L);
        order.setStatus(status.getCode());
        order.setPayAmount(new BigDecimal("90.00"));
        order.setPayNo("P-11");
        return order;
    }
}
