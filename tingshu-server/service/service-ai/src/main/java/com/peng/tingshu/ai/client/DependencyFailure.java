package com.peng.tingshu.ai.client;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public final class DependencyFailure extends IllegalStateException {
    private final boolean retryable;
    private final String code;
    private final long retryAfterSeconds;

    private DependencyFailure(String code, boolean retryable, long retryAfterSeconds, Throwable cause) {
        super(code, cause);
        this.code = code;
        this.retryable = retryable;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public boolean retryable() { return retryable; }
    public String code() { return code; }
    public long retryAfterSeconds() { return retryAfterSeconds; }

    public static DependencyFailure http(String dependency, HttpResponse<?> response) {
        int status = response.statusCode();
        long delay = status == 429 || status == 503
                ? parseRetryAfter(response.headers().firstValue("Retry-After").orElse(null), Instant.now()) : 0;
        var failure = status(dependency, status);
        return new DependencyFailure(failure.code, failure.retryable, delay, null);
    }

    public static DependencyFailure status(String dependency, int status) {
        boolean retryable = status == 408 || status == 409 || status == 429
                || (status >= 500 && status <= 599 && status != 501 && status != 505);
        return new DependencyFailure(dependency + "_http_" + status, retryable, 0, null);
    }

    public static long parseRetryAfter(String value, Instant now) {
        if (value == null || value.isBlank() || value.length() > 128) return 0;
        String trimmed = value.trim();
        try {
            if (trimmed.matches("[0-9]+")) {
                var seconds = new java.math.BigInteger(trimmed);
                return seconds.min(java.math.BigInteger.valueOf(3600)).longValue();
            }
            Instant deadline = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            Duration remaining = Duration.between(now, deadline);
            if (remaining.isNegative() || remaining.isZero()) return 0;
            return Math.min(3600, remaining.getSeconds() + (remaining.getNano() > 0 ? 1 : 0));
        } catch (RuntimeException invalid) {
            return 0;
        }
    }

    public static DependencyFailure transport(String dependency, IOException failure) {
        Throwable cause = failure;
        while (cause != null) {
            if (cause instanceof javax.net.ssl.SSLHandshakeException || cause instanceof java.security.cert.CertificateException) {
                return permanent(dependency + "_tls_configuration", failure);
            }
            cause = cause.getCause();
        }
        return new DependencyFailure(dependency + "_transport", true, 0, failure);
    }

    public static DependencyFailure temporary(String code) {
        return new DependencyFailure(code, true, 0, null);
    }

    public static DependencyFailure permanent(String code, Throwable cause) {
        return new DependencyFailure(code, false, 0, cause);
    }
}
