package com.webapp.bankingportal.site.config;

import org.hibernate.resource.jdbc.spi.StatementInspector;

/** Counts SQL statements issued on the current thread; exposed per request as X-Db-Queries. */
public class QueryCounter implements StatementInspector {

    private static final ThreadLocal<int[]> COUNT = ThreadLocal.withInitial(() -> new int[1]);

    @Override
    public String inspect(String sql) {
        COUNT.get()[0]++;
        return sql;
    }

    public static void reset() {
        COUNT.get()[0] = 0;
    }

    public static int current() {
        return COUNT.get()[0];
    }
}
