/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.progress;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Supplies the clock used to determine elapsed coursework deadlines. */
@Configuration(proxyBeanMethods = false)
public class ProgressConfiguration {

    /**
     * Creates the progress report clock.
     *
     * @return the UTC system clock
     */
    @Bean
    public Clock progressClock() {
        return Clock.systemUTC();
    }
}
