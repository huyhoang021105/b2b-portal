package com.company.report.shared.adapter.in.web;

import com.company.report.shared.adapter.in.dto.ErrorEnvelopeResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

public class OperatorCredentialFilter extends OncePerRequestFilter {
    public static final String ACTOR = OperatorCredentialFilter.class.getName() + ".actor";
    private final String errorToken, backfillToken;
    private final ObjectMapper json;
    public OperatorCredentialFilter(String errorToken, String backfillToken, ObjectMapper json) {
        if (!errorToken.isBlank() && errorToken.equals(backfillToken))
            throw new IllegalArgumentException("operator capabilities must use distinct credentials");
        this.errorToken = errorToken; this.backfillToken = backfillToken; this.json = json;
    }
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getServletPath();
        if (path.isEmpty()) path = req.getRequestURI().substring(req.getContextPath().length());
        boolean errorWrite = req.getMethod().equals("PATCH") && path.startsWith("/error-cases/");
        boolean backfill = req.getMethod().equals("POST") && path.startsWith("/internal/jobs/");
        if (!errorWrite && !backfill) { chain.doFilter(req,res); return; }
        String header = req.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
        boolean errorPrincipal = matches(token,errorToken), backfillPrincipal = matches(token,backfillToken);
        if (!errorPrincipal && !backfillPrincipal) { reject(res,401,"Unauthorized"); return; }
        if (errorWrite ? !errorPrincipal : !backfillPrincipal) { reject(res,403,"Forbidden"); return; }
        req.setAttribute(ACTOR, errorPrincipal ? "error-case-operator" : "backfill-operator");
        chain.doFilter(req,res);
    }
    public static String requireActor(HttpServletRequest request, boolean errorWrite) {
        String actor = (String) request.getAttribute(ACTOR);
        if (actor == null) throw new AccessDenied(401);
        if (!actor.equals(errorWrite ? "error-case-operator" : "backfill-operator")) throw new AccessDenied(403);
        return actor;
    }
    public static class AccessDenied extends RuntimeException {
        private final int status;
        public AccessDenied(int status) { super(status == 401 ? "Unauthorized" : "Forbidden"); this.status = status; }
        public int status() { return status; }
    }
    private static boolean matches(String input,String configured) {
        return !configured.isBlank() && MessageDigest.isEqual(input.getBytes(StandardCharsets.UTF_8), configured.getBytes(StandardCharsets.UTF_8));
    }
    private void reject(HttpServletResponse res,int status,String title) throws IOException {
        String trace = Optional.ofNullable(MDC.get(TraceIdFilter.MDC_KEY)).orElseGet(() -> UUID.randomUUID().toString());
        res.setStatus(status); res.setContentType("application/json");
        json.writeValue(res.getOutputStream(),new ErrorEnvelopeResponse(status,title,title,List.of(),trace,Instant.now()));
    }
}
