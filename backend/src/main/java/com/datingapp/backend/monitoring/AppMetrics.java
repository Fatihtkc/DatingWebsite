package com.datingapp.backend.monitoring;

import io.micrometer.core.instrument.Metrics;

/**
 * The application's own counters, next to the ones Spring Boot records (HTTP, JVM, HikariCP). Spring Boot
 * registers its Prometheus registry with Micrometer's global one, so these need no injected registry.
 * Tags are fixed words only: never an id, e-mail or address.
 */
public final class AppMetrics {

    private AppMetrics(){}

    /** result: success, bad_credentials, banned, locked */
    public static void login(String result){
        Metrics.counter("soulm.logins", "result", result).increment();
    }

    /** rule: the name of the rate-limit rule that refused the request */
    public static void rateLimited(String rule){
        Metrics.counter("soulm.rate.limited", "rule", rule).increment();
    }

    /** result: sent, invalid_token, failed */
    public static void push(String result){
        Metrics.counter("soulm.pushes", "result", result).increment();
    }

    /** result: sent, failed */
    public static void mail(String result){
        Metrics.counter("soulm.mails", "result", result).increment();
    }
}
