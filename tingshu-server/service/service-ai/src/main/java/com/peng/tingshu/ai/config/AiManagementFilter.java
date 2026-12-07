package com.peng.tingshu.ai.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class AiManagementFilter extends OncePerRequestFilter {
    private final byte[] key;
    public AiManagementFilter(@Value("${ai.management.key:}") String key) { this.key = key.getBytes(StandardCharsets.UTF_8); }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) path = request.getRequestURI();
        if (path.equals("/api/ai/kb") || path.startsWith("/api/ai/kb/") || path.equals("/api/ai/eval") || path.startsWith("/api/ai/eval/")) {
            String supplied = request.getHeader("X-AI-Ops-Key");
            if (key.length < 32 || supplied == null || supplied.length() > 256 || !MessageDigest.isEqual(key, supplied.getBytes(StandardCharsets.UTF_8))) {
                response.setStatus(403); response.setContentType("application/json;charset=UTF-8"); response.setHeader("Cache-Control", "no-store");
                response.getWriter().write("{\"code\":403,\"message\":\"内网管理认证未通过\",\"data\":null}"); return;
            }
        }
        chain.doFilter(request, response);
    }
}
