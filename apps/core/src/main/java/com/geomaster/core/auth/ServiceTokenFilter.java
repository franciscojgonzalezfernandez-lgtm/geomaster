package com.geomaster.core.auth;

import com.geomaster.core.tenant.TenantContext;
import com.geomaster.core.tenant.TenantContext.Tenant;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Authenticates every {@code /v1/**} request with the web→core service token (REQ-4/REQ-5,
 * ADR-0017). A missing or invalid token gets 401 before any handler — and so before any read or
 * write — runs. A valid token binds the {@link Tenant} for the rest of the request, which every
 * tenant-owned query reads (REQ-6).
 */
public final class ServiceTokenFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ServiceTokenFilter.class);
    private static final String BEARER = "Bearer ";
    static final String PROVISIONING_PATH = "/v1/users/me";
    /** Exact shapes, so that nothing after the prefix can lead to another handler. */
    private static final Pattern FREE_TOOL_PATHS = Pattern.compile("/v1/free-checks(/[0-9a-fA-F-]{36})?");

    private final ServiceTokenVerifier verifier;

    public ServiceTokenFilter(ServiceTokenVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            unauthorized(response, "missing bearer token");
            return;
        }
        ServiceTokenVerifier.VerifiedToken token;
        try {
            token = verifier.verify(header.substring(BEARER.length()).trim());
        } catch (InvalidServiceTokenException e) {
            // Reason is logged, never echoed to the caller; the token itself is never logged.
            log.debug("Rejected service token: {}", e.getMessage());
            unauthorized(response, "invalid token");
            return;
        }
        if (token.freeTool() != isFreeTool(request)) {
            // An anonymous visitor's token opens the free tool only, and nothing else opens it.
            unauthorized(response, "token not valid for this path");
            return;
        }
        if (!token.freeTool() && !token.hasAccount() && !isProvisioning(request)) {
            // An account-less token may only provision the user's first account (REQ-2).
            unauthorized(response, "token has no account");
            return;
        }
        Tenant tenant = new Tenant(token.userId(), token.accountId(), token.planId(), token.ops());
        try {
            TenantContext.runChecked(tenant, () -> chain.doFilter(request, response));
        } catch (IOException | ServletException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        }
    }

    private static boolean isProvisioning(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && PROVISIONING_PATH.equals(path(request));
    }

    private static boolean isFreeTool(HttpServletRequest request) {
        return FREE_TOOL_PATHS.matcher(path(request)).matches();
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    private static void unauthorized(HttpServletResponse response, String detail) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write(
                "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"" + detail + "\"}");
    }
}
