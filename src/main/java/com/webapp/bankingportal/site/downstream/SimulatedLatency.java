package com.webapp.bankingportal.site.downstream;

import java.util.concurrent.ThreadLocalRandom;

import lombok.val;

/**
 * Stand-in for network + processing time of a remote dependency: +/-20% jitter
 * around the base latency, and 5% of calls hit a slow tail at twice the base.
 */
final class SimulatedLatency {

    private SimulatedLatency() {
    }

    static void await(long baseMillis) {
        if (baseMillis <= 0) {
            return;
        }
        val random = ThreadLocalRandom.current();
        double factor = 0.8 + random.nextDouble() * 0.4;
        if (random.nextDouble() < 0.05) {
            factor *= 2;
        }
        try {
            Thread.sleep(Math.round(baseMillis * factor));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
