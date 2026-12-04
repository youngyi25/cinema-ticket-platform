package com.xinghe.cinema.order.service;

import com.xinghe.cinema.cinema.service.HallService;
import com.xinghe.cinema.cinema.service.SeatQueryService;
import com.xinghe.cinema.common.delay.DelayMessagePublisher;
import com.xinghe.cinema.common.enums.ChangeStatus;
import com.xinghe.cinema.order.entity.ChangeRecord;
import com.xinghe.cinema.order.mapper.ChangeRecordMapper;
import com.xinghe.cinema.order.mapper.OrderMapper;
import com.xinghe.cinema.order.mapper.RefundRecordMapper;
import com.xinghe.cinema.order.props.OrderProperties;
import com.xinghe.cinema.payment.service.RefundService;
import com.xinghe.cinema.schedule.service.PricingService;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.service.TicketService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderChangeServiceTest {

    @Mock
    private OrderMapper orderMapper;
    @Mock
    private ChangeRecordMapper changeRecordMapper;
    @Mock
    private SessionService sessionService;
    @Mock
    private HallService hallService;
    @Mock
    private SeatQueryService seatQueryService;
    @Mock
    private PricingService pricingService;
    @Mock
    private TicketService ticketService;
    @Mock
    private OrderChangeTxService txService;
    @Mock
    private DelayMessagePublisher delayPublisher;
    @Mock
    private RefundService paymentRefundService;
    @Mock
    private OrderProperties properties;
    @Mock
    private RefundRecordMapper refundRecordMapper;
    @Mock
    private SeatReleaseTaskService seatReleaseTaskService;

    @Test
    void rollbackCasFailureDoesNotReleaseSeatsLockedByAnotherWinner() {
        ChangeRecord record = new ChangeRecord();
        record.setId(51L);
        record.setStatus(ChangeStatus.PENDING_PAY.getCode());
        record.setPayExpireAt(LocalDateTime.now().minusMinutes(1));
        when(changeRecordMapper.findById(51L)).thenReturn(record);
        when(txService.rollback(record)).thenReturn(false);

        service().rollbackPending(51L);

        verify(ticketService, never()).releaseSeats(anyLong(), anyLong(), any());
        verify(seatReleaseTaskService, never()).enqueue(any(), anyLong(), any(), anyLong(), anyLong(), any(), any());
    }

    private OrderChangeService service() {
        return new OrderChangeService(orderMapper, changeRecordMapper, sessionService, hallService,
                seatQueryService, pricingService, ticketService, txService, delayPublisher,
                paymentRefundService, properties, refundRecordMapper, seatReleaseTaskService);
    }
}
