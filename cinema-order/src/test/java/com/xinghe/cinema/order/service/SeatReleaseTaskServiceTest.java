package com.xinghe.cinema.order.service;

import com.xinghe.cinema.order.entity.SeatReleaseTask;
import com.xinghe.cinema.order.mapper.SeatReleaseTaskMapper;
import com.xinghe.cinema.ticket.service.TicketService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeatReleaseTaskServiceTest {

    @Test
    void compensationSuccessReleasesSeatsAndMarksTaskDone() {
        SeatReleaseTaskMapper mapper = mock(SeatReleaseTaskMapper.class);
        TicketService ticketService = mock(TicketService.class);
        SeatReleaseTask task = new SeatReleaseTask();
        task.setId(61L);
        task.setSessionId(21L);
        task.setHallId(31L);
        task.setSeatIds("101,102");
        task.setRetries(0);
        when(mapper.markSuccess(61L)).thenReturn(1);

        boolean fixed = new SeatReleaseTaskService(mapper, ticketService).execute(task);

        assertThat(fixed).isTrue();
        verify(ticketService).releaseSeats(21L, 31L, List.of(101L, 102L));
        verify(mapper).markSuccess(61L);
    }
}
