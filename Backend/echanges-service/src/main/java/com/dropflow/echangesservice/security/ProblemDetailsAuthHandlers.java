package com.dropflow.echangesservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;

/** 401 and 403 in the same RFC 7807 format as every other M6 error (Spring Security's default body is empty). */
@Component
public class ProblemDetailsAuthHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    public ProblemDetailsAuthHandlers(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        response.setHeader("WWW-Authenticate", "Bearer realm=\"dropflow\"");
        write(response, request, HttpStatus.UNAUTHORIZED, "unauthorized", "Authentication required",
                "A valid Keycloak access token (Authorization: Bearer ...) is required");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        write(response, request, HttpStatus.FORBIDDEN, "forbidden", "Access denied",
                "Your role does not allow this action");
    }

    private void write(HttpServletResponse response, HttpServletRequest request, HttpStatus status,
                       String type, String title, String detail) throws IOException {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setType(URI.create("https://dropflow-hub.local/problems/" + type));
        pd.setTitle(title);
        pd.setInstance(URI.create(request.getRequestURI()));
        pd.setProperty("timestamp", Instant.now());
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        jsonMapper.writeValue(response.getOutputStream(), pd);
    }
}
