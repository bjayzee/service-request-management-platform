package com.koonage.servicerequests.common.web;

import org.slf4j.MDC;

/** Access to the per-request trace identifier set by {@link TraceIdFilter}. */
public final class TraceId {

    public static final String MDC_KEY = "traceId";
    public static final String HEADER = "X-Request-Id";

    private TraceId() {
    }

    public static String current() {
        String value = MDC.get(MDC_KEY);
        return value != null ? value : "unavailable";
    }
}
