package com.sreai.shop.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Emits one structured access log per business API request. Only bounded route templates,
 * status and error codes are logged; request bodies, query strings, headers and cookies are
 * deliberately never read or copied into MDC.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String ERROR_CODE_ATTRIBUTE = RequestLoggingFilter.class.getName() + ".errorCode";
    private static final Logger accessLog = LoggerFactory.getLogger("com.sreai.shop.access");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long startedNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            String errorCode = (String) request.getAttribute(ERROR_CODE_ATTRIBUTE);
            if (errorCode == null && response.getStatus() >= 500) {
                errorCode = "INTERNAL_ERROR";
            }
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            String route = pattern instanceof String value && !value.isBlank() ? value : "unmatched";
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
            MDC.put("httpMethod", request.getMethod());
            MDC.put("route", route);
            MDC.put("httpStatus", Integer.toString(response.getStatus()));
            MDC.put("durationMs", Long.toString(durationMs));
            if (errorCode != null) {
                MDC.put("errorCode", errorCode);
            }
            try {
                accessLog.info("HTTP request completed");
            } finally {
                MDC.remove("httpMethod");
                MDC.remove("route");
                MDC.remove("httpStatus");
                MDC.remove("durationMs");
                MDC.remove("errorCode");
            }
        }
    }

    public static void markErrorCode(String code) {
        if (code == null || code.isBlank()) {
            return;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            servletAttributes.getRequest().setAttribute(ERROR_CODE_ATTRIBUTE, code);
        }
    }
}
