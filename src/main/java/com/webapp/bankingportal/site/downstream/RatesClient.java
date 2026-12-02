package com.webapp.bankingportal.site.downstream;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Simulated client for the core banking reference-rates service (Selic, CDI, IPCA). */
@Component
public class RatesClient {

    private final long latencyMillis;

    public RatesClient(@Value("${site.downstream.rates-latency-ms:220}") long latencyMillis) {
        this.latencyMillis = latencyMillis;
    }

    public ReferenceRates getReferenceRates() {
        SimulatedLatency.await(latencyMillis);
        return new ReferenceRates(10.75, 10.65, 4.42, Instant.parse("2026-12-01T09:00:00Z"));
    }
}
