package com.kyr.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed-window rate limiter for the expensive endpoints (chat, places, uploads).
 * Keyed by user id, or by client IP for guests. In-memory: use Redis or an API gateway
 * when running more than one backend instance.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final int limitPerMinute;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(int limitPerMinute) {
        this.limitPerMinute = limitPerMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String p = request.getRequestURI();
        return !(p.startsWith("/api/chat") || p.startsWith("/api/places") || p.startsWith("/api/documents"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String key = clientKey(req);
        long minute = System.currentTimeMillis() / 60_000;
        Window w = windows.compute(key, (k, old) -> (old == null || old.minute != minute) ? new Window(minute) : old);
        int count;
        synchronized (w) { count = ++w.count; }
        if (count > limitPerMinute) {
            res.setHeader("Retry-After", "60");
            res.sendError(429, "Too many requests. Please wait a minute.");
            return;
        }
        if (windows.size() > 50_000) windows.entrySet().removeIf(e -> e.getValue().minute != minute);
        chain.doFilter(req, res);
    }

    static String clientKey(HttpServletRequest req) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthUser u && !u.guest()) return "u:" + u.uid();
        return "ip:" + req.getRemoteAddr();
    }

    private static final class Window {
        final long minute;
        int count;
        Window(long minute) { this.minute = minute; }
    }
}
