package com.webapp.bankingportal.site.downstream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Simulated client for the offers engine that ranks offer codes for a segment. */
@Component
public class OffersEngineClient {

    private final long latencyMillis;

    public OffersEngineClient(@Value("${site.downstream.offers-latency-ms:260}") long latencyMillis) {
        this.latencyMillis = latencyMillis;
    }

    public List<String> rankOffers(String segment) {
        SimulatedLatency.await(latencyMillis);
        List<String> ranking = new ArrayList<>(
                IntStream.rangeClosed(1, 40).mapToObj(i -> String.format("OF-%s-%02d", segment.toUpperCase(), i)).toList());
        if ("prime".equals(segment)) {
            Collections.reverse(ranking);
        }
        return ranking;
    }
}
