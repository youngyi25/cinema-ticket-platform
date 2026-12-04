package com.xinghe.cinema.order.service;

import com.xinghe.cinema.common.enums.OrderStatus;
import com.xinghe.cinema.member.service.MemberService;
import com.xinghe.cinema.order.entity.Order;
import com.xinghe.cinema.order.entity.RefundPolicy;
import com.xinghe.cinema.order.entity.RefundRecord;
import com.xinghe.cinema.order.mapper.OrderMapper;
import com.xinghe.cinema.order.mapper.RefundPolicyMapper;
import com.xinghe.cinema.order.mapper.RefundRecordMapper;
import com.xinghe.cinema.payment.service.RefundService;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.service.TicketService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderRefundServiceTest {

    @Mock
    private OrderMapper orderMapper;
    @Mock
    private RefundPolicyMapper refundPolicyMapper;
    @Mock
    private RefundRecordMapper refundRecordMapper;
    @Mock
    private RefundService paymentRefundService;
    @Mock
    private SessionService sessionService;
    @Mock
    private TicketService ticketService;
    @Mock
    private MemberService memberService;
    @Mock
    private SeatReleaseTaskService seatReleaseTaskService;

    @Test
    void userRefundCalculatesFeeAndReachesRefundedState() {
        Order issued = order(OrderStatus.ISSUED);
        Order refunding = order(OrderStatus.REFUNDING);
        Session session = new Session();
        session.setId(21L);
        session.setHallId(31L);
        session.setCinemaId(41L);
        session.setStartTime(LocalDateTime.now().plusHours(48));
        RefundPolicy policy = new RefundPolicy();
        policy.setCinemaId(null);
        policy.setHoursBefore(24);
        policy.setFeeRate(new BigDecimal("0.10"));
        policy.setEnabled(1);

        when(orderMapper.selectById(11L)).thenReturn(issued, refunding);
        when(refundRecordMapper.findByBizKey("USER_REFUND:11")).thenReturn(null);
        when(sessionService.getRequired(21L)).thenReturn(session);
        when(refundPolicyMapper.selectList(any())).thenReturn(List.of(policy));
        when(orderMapper.markRefunding(11L)).thenReturn(1);
        when(orderMapper.markRefunded(11L)).thenReturn(1);

        OrderRefundService service = new OrderRefundService(orderMapper, refundPolicyMapper,
                refundRecordMapper, paymentRefundService, sessionService, ticketService,
                memberService, new OrderStateMachine(), seatReleaseTaskService);

        RefundRecord result = service.apply(11L, "临时有事");

        assertThat(result.getStatus()).isEqualTo(1);
        assertThat(result.getFee()).isEqualByComparingTo("10.00");
        assertThat(result.getRefundAmount()).isEqualByComparingTo("90.00");
        verify(paymentRefundService).refund(11L, "O-11", new BigDecimal("90.00"),
                new BigDecimal("10.00"), "临时有事", "USER_REFUND:11");
        verify(orderMapper).markRefunded(11L);
        verify(ticketService).revoke(11L, 21L, 31L);
        verify(ticketService).releaseSeats(21L, 31L, List.of(101L, 102L));
        verify(memberService).releaseCoupon(eq(null), eq(11L));
    }

    @Test
    void refundPolicyUsesHighestMatchingTimeTier() {
        RefundPolicy free = policy(24, "0.0000");
        RefundPolicy tenPercent = policy(2, "0.1000");
        RefundPolicy thirtyPercent = policy(0, "0.3000");
        when(refundPolicyMapper.selectList(any()))
                .thenReturn(List.of(free, tenPercent, thirtyPercent));

        OrderRefundService service = new OrderRefundService(orderMapper, refundPolicyMapper,
                refundRecordMapper, paymentRefundService, sessionService, ticketService,
                memberService, new OrderStateMachine(), seatReleaseTaskService);

        assertThat(service.resolvePolicy(41L, 48).getFeeRate()).isEqualByComparingTo("0.0000");
        assertThat(service.resolvePolicy(41L, 12).getFeeRate()).isEqualByComparingTo("0.1000");
        assertThat(service.resolvePolicy(41L, 1).getFeeRate()).isEqualByComparingTo("0.3000");
    }

    private RefundPolicy policy(int hoursBefore, String feeRate) {
        RefundPolicy policy = new RefundPolicy();
        policy.setCinemaId(null);
        policy.setHoursBefore(hoursBefore);
        policy.setFeeRate(new BigDecimal(feeRate));
        policy.setEnabled(1);
        return policy;
    }

    private Order order(OrderStatus status) {
        Order order = new Order();
        order.setId(11L);
        order.setOrderNo("O-11");
        order.setSessionId(21L);
        order.setStatus(status.getCode());
        order.setTotalAmount(new BigDecimal("100.00"));
        order.setPayAmount(new BigDecimal("100.00"));
        order.setSeatIds("101,102");
        order.setCouponId(null);
        return order;
    }
}
