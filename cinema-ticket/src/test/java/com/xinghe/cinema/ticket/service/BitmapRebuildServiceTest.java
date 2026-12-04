package com.xinghe.cinema.ticket.service;

import com.xinghe.cinema.common.enums.SessionStatus;
import com.xinghe.cinema.common.redis.SeatBitmapRedis;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.mapper.SessionMapper;
import com.xinghe.cinema.schedule.service.SessionService;
import com.xinghe.cinema.ticket.mapper.TicketMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BitmapRebuildServiceTest {

    @Mock
    private SeatBitmapRedis bitmapRedis;
    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private SessionMapper sessionMapper;
    @Mock
    private SessionService sessionService;

    @Test
    void failedReconstructionLeavesSessionStopped() {
        Session session = new Session();
        session.setId(71L);
        session.setStatus(SessionStatus.ON_SALE.getCode());
        session.setStartTime(LocalDateTime.now().plusHours(2));
        when(sessionMapper.selectList(any())).thenReturn(List.of(session));
        when(ticketMapper.selectSoldSeatPositions()).thenReturn(List.of());
        when(ticketMapper.selectHeldSeatPositions()).thenReturn(List.of());
        doThrow(new IllegalStateException("redis unavailable")).when(bitmapRedis).delete(71L);

        BitmapRebuildService.RebuildResult result =
                new BitmapRebuildService(bitmapRedis, ticketMapper, sessionMapper, sessionService).rebuildAll();

        assertThat(result.healthy()).isFalse();
        assertThat(result.failedSessionIds()).containsExactly(71L);
        verify(sessionService).markRebuilding(71L, true);
        verify(sessionService, never()).markRebuilding(71L, false);
    }
}
