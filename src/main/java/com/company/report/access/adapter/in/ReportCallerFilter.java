package com.company.report.access.adapter.in;

import com.company.report.shared.adapter.in.dto.ErrorEnvelopeResponse;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Authenticates callers of the J1 report endpoints. The bearer token maps to a user account on the server
 * (REPORT_API_TOKENS = "token:userId,..."); the client never states who it is or which scopes it has.
 * Missing or unknown token: 401. No token configured: every J1 report request is refused (fail closed).
 */
public class ReportCallerFilter extends OncePerRequestFilter {

    public static final String CALLER = ReportCallerFilter.class.getName() + ".caller";
    static final List<String> PROTECTED = List.of("/reports/fleet-overview", "/reports/fleet-trend",
            "/reports/vehicles", "/reports/org-overview", "/reports/users");

    private final Map<String, Long> users;
    private final ObjectMapper json;

    public ReportCallerFilter(String tokens, ObjectMapper json) {
        this.users = parse(tokens);
        this.json = json;
    }

    /** The authenticated user account of this request; set by the filter on every protected path. */
    public static long requireCaller(HttpServletRequest request) {
        Object caller = request.getAttribute(CALLER);
        if (!(caller instanceof Long id)) {
            throw new IllegalStateException("report endpoint reached without ReportCallerFilter");
        }
        return id;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getServletPath().isEmpty()
                ? req.getRequestURI().substring(req.getContextPath().length()) : req.getServletPath();
        if (PROTECTED.stream().noneMatch(path::equals)) {
            chain.doFilter(req, res);
            return;
        }
        String header = req.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
        Optional<Long> user = users.entrySet().stream()
                .filter(e -> MessageDigest.isEqual(e.getKey().getBytes(StandardCharsets.UTF_8),
                        token.getBytes(StandardCharsets.UTF_8)))
                .map(Map.Entry::getValue).findFirst();
        if (user.isEmpty()) {
            String trace = Optional.ofNullable(MDC.get(TraceIdFilter.MDC_KEY)).orElseGet(() -> UUID.randomUUID().toString());
            res.setStatus(401);
            res.setContentType("application/json");
            json.writeValue(res.getOutputStream(), new ErrorEnvelopeResponse(401, "Unauthorized",
                    "missing or unknown report token", List.of(), trace, Instant.now()));
            return;
        }
        req.setAttribute(CALLER, user.get());
        chain.doFilter(req, res);
    }

    private static Map<String, Long> parse(String tokens) {
        Map<String, Long> map = new LinkedHashMap<>();
        if (tokens == null || tokens.isBlank()) {
            return map;
        }
        for (String entry : tokens.split(",")) {
            String[] parts = entry.trim().split(":");
            if (parts.length != 2 || parts[0].isBlank()) {
                throw new IllegalArgumentException("REPORT_API_TOKENS entries must be token:userAccountId");
            }
            if (map.put(parts[0], Long.parseLong(parts[1].trim())) != null) {
                throw new IllegalArgumentException("REPORT_API_TOKENS has a duplicate token");
            }
        }
        return Map.copyOf(map);
    }
}
