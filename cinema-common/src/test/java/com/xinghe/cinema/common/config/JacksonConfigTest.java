package com.xinghe.cinema.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class JacksonConfigTest {

    private final ObjectMapper objectMapper = buildObjectMapper();

    private static ObjectMapper buildObjectMapper() {
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        new JacksonConfig().localDateTimeCustomizer().customize(builder);
        return builder.build();
    }

    @Test
    void acceptsIsoDateTimeFromBrowser() throws Exception {
        TimePayload payload = objectMapper.readValue(
                "{\"value\":\"2026-12-04T22:15:00\"}", TimePayload.class);

        assertThat(payload.value()).isEqualTo(LocalDateTime.of(2026, 12, 4, 22, 15));
    }

    @Test
    void keepsSpaceSeparatedInputAndOutput() throws Exception {
        TimePayload payload = objectMapper.readValue(
                "{\"value\":\"2026-12-04 22:15:00\"}", TimePayload.class);

        assertThat(payload.value()).isEqualTo(LocalDateTime.of(2026, 12, 4, 22, 15));
        assertThat(objectMapper.writeValueAsString(payload))
                .contains("\"2026-12-04 22:15:00\"");
    }

    private record TimePayload(LocalDateTime value) {
    }
}
