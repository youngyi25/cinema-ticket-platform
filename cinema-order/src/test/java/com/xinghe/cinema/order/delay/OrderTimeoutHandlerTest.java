package com.xinghe.cinema.order.delay;

import com.xinghe.cinema.order.service.OrderService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderTimeoutHandlerTest {

    @Test
    void delegatesExpiredOrderToReleaseService() {
        OrderService orderService = mock(OrderService.class);
        when(orderService.releaseIfExpired("SO-1")).thenReturn(true);
        OrderTimeoutHandler handler = new OrderTimeoutHandler(orderService);

        handler.handle("SO-1");

        verify(orderService).releaseIfExpired("SO-1");
    }

    @Test
    void retriesWhenOrderHasNotReachedDatabaseDeadline() {
        OrderService orderService = mock(OrderService.class);
        when(orderService.releaseIfExpired("SO-2")).thenReturn(false);
        when(orderService.isWaitingForLockExpiry("SO-2")).thenReturn(true);
        OrderTimeoutHandler handler = new OrderTimeoutHandler(orderService);

        assertThrows(IllegalStateException.class, () -> handler.handle("SO-2"));
    }
}
