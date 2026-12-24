package com.tomatolive.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.module.SimpleModule;

@Configuration
public class JsonConfig {

    /** PostgreSQL cannot store the null character, so it is refused as bad input (400), not a 500 later. */
    @Bean
    JacksonModule refuseNullCharacters() {
        return new SimpleModule("refuse-null-characters").addDeserializer(String.class, new StringDeserializer() {
            @Override
            public String deserialize(JsonParser parser, DeserializationContext context) {
                String value = super.deserialize(parser, context);
                if (value != null && value.indexOf('\0') >= 0) {
                    return context.reportInputMismatch(String.class, "Null characters are not allowed");
                }
                return value;
            }
        });
    }
}
