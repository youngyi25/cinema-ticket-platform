package com.xinghe.cinema.common.config;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 统一 LocalDateTime 输出格式，并兼容浏览器常用的 ISO-8601 输入。
 */
@Configuration
public class JacksonConfig {

    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final List<DateTimeFormatter> INPUT_FORMATTERS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ofPattern(DATE_TIME_PATTERN)
    );

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer localDateTimeCustomizer() {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
        return builder -> {
            SimpleModule module = new SimpleModule();
            module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(formatter));
            module.addDeserializer(LocalDateTime.class, new JsonDeserializer<>() {
                @Override
                public LocalDateTime deserialize(JsonParser parser, DeserializationContext context)
                        throws IOException {
                    String value = parser.getText().trim();
                    for (DateTimeFormatter inputFormatter : INPUT_FORMATTERS) {
                        try {
                            return LocalDateTime.parse(value, inputFormatter);
                        } catch (DateTimeParseException ignored) {
                            // Try the next supported representation.
                        }
                    }
                    return (LocalDateTime) context.handleWeirdStringValue(
                            LocalDateTime.class, value, "Expected yyyy-MM-dd HH:mm:ss or ISO-8601");
                }
            });
            builder.modulesToInstall(module);
        };
    }
}
