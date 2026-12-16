package com.webapp.bankingportal.site.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

// Covers QueryCounter: per-thread SQL statement count behind the X-Db-Queries header.
class QueryCounterTest {

    @Test
    void countsStatementsUntilReset() {
        QueryCounter counter = new QueryCounter();
        QueryCounter.reset();
        assertEquals("select 1", counter.inspect("select 1"));
        counter.inspect("select 2");
        assertEquals(2, QueryCounter.current());
        QueryCounter.reset();
        assertEquals(0, QueryCounter.current());
    }

    @Test
    void countIsPerThread() throws InterruptedException {
        QueryCounter counter = new QueryCounter();
        QueryCounter.reset();
        counter.inspect("select 1");
        AtomicInteger otherThread = new AtomicInteger(-1);
        Thread t = new Thread(() -> {
            counter.inspect("select 2");
            counter.inspect("select 3");
            otherThread.set(QueryCounter.current());
        });
        t.start();
        t.join();
        assertEquals(2, otherThread.get());
        assertEquals(1, QueryCounter.current());
    }
}
