package com.xinghe.cinema.schedule.service;

import com.xinghe.cinema.schedule.entity.PriceRule;
import com.xinghe.cinema.schedule.entity.Session;
import com.xinghe.cinema.schedule.mapper.PriceRuleMapper;
import com.xinghe.cinema.schedule.props.PricingProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PricingServiceTest {

    @Test
    void calculatesUnitPriceFromMatchedRule() {
        PriceRuleMapper mapper = mock(PriceRuleMapper.class);
        PricingProperties properties = new PricingProperties();
        properties.setDefaultMultiplier("1.0000");
        properties.setHolidays(List.of());
        PriceRule rule = new PriceRule();
        rule.setMultiplier(new BigDecimal("1.25"));
        when(mapper.findOne(anyLong(), anyInt(), anyString(), anyInt(), anyString())).thenReturn(rule);

        Session session = new Session();
        session.setBasePrice(new BigDecimal("40.00"));
        session.setPriceVersion(1L);
        session.setStartTime(LocalDateTime.of(2026, 12, 4, 19, 30));

        BigDecimal price = new PricingService(mapper, properties).unitPrice(session, 1, "B");

        assertThat(price).isEqualByComparingTo("50.00");
    }

    @Test
    void fallsBackToConfiguredMultiplierWhenRuleIsMissing() {
        PriceRuleMapper mapper = mock(PriceRuleMapper.class);
        PricingProperties properties = new PricingProperties();
        properties.setDefaultMultiplier("1.1000");
        properties.setHolidays(List.of());
        when(mapper.findOne(anyLong(), anyInt(), anyString(), anyInt(), anyString())).thenReturn(null);

        Session session = new Session();
        session.setBasePrice(new BigDecimal("40.00"));
        session.setPriceVersion(1L);
        session.setStartTime(LocalDateTime.of(2026, 12, 4, 9, 0));

        BigDecimal price = new PricingService(mapper, properties).unitPrice(session, 2, "A");

        assertThat(price).isEqualByComparingTo("44.00");
    }
}
