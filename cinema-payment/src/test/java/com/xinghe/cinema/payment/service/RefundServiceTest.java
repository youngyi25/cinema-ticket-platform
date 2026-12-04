package com.xinghe.cinema.payment.service;

import com.xinghe.cinema.common.exception.BizException;
import com.xinghe.cinema.payment.entity.Refund;
import com.xinghe.cinema.payment.mapper.RefundMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RefundServiceTest {

    @Test
    void reusingBusinessKeyForDifferentFinancialOperationReturnsConflict() {
        RefundMapper mapper = mock(RefundMapper.class);
        Refund existing = new Refund();
        existing.setBizKey("USER_REFUND:11");
        existing.setOrderId(11L);
        existing.setOrderNo("O-11");
        existing.setAmount(new BigDecimal("90.00"));
        existing.setFee(new BigDecimal("10.00"));
        when(mapper.findByBizKey("USER_REFUND:11")).thenReturn(existing);

        RefundService service = new RefundService(mapper);

        assertThatThrownBy(() -> service.refund(11L, "O-11", new BigDecimal("80.00"),
                new BigDecimal("20.00"), "repeat", "USER_REFUND:11"))
                .isInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(409);
    }
}
