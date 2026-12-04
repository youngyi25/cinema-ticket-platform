package com.xinghe.cinema.order.service;

import com.xinghe.cinema.common.enums.OrderStatus;
import com.xinghe.cinema.common.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderStateMachineTest {

    private final OrderStateMachine stateMachine = new OrderStateMachine();

    @Test
    void acceptsOnlyDefinedTransitions() {
        assertThat(stateMachine.canTransit(OrderStatus.WAIT_PAY.getCode(), OrderStatus.PAID.getCode())).isTrue();
        assertThat(stateMachine.canTransit(OrderStatus.PAID.getCode(), OrderStatus.ISSUED.getCode())).isTrue();
        assertThat(stateMachine.canTransit(OrderStatus.ISSUED.getCode(), OrderStatus.CHANGED.getCode())).isTrue();
        assertThat(stateMachine.canTransit(OrderStatus.REFUNDING.getCode(), OrderStatus.REFUNDED.getCode())).isTrue();
    }

    @Test
    void rejectsSkippedOrTerminalTransitions() {
        assertThatThrownBy(() -> stateMachine.assertCanTransit(
                OrderStatus.WAIT_PAY.getCode(), OrderStatus.ISSUED.getCode()))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> stateMachine.assertCanTransit(
                OrderStatus.REFUNDED.getCode(), OrderStatus.PAID.getCode()))
                .isInstanceOf(BizException.class);
    }
}
