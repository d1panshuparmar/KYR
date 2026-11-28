package com.kyr.security;

import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import com.kyr.config.FirebaseServices;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Verifies the Firebase ID token sent as {@code Authorization: Bearer <token>}.
 * Tokens are verified with revocation checking so that signing out everywhere / disabling
 * a user takes effect immediately.
 */
public class FirebaseAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(FirebaseAuthFilter.class);
    private final FirebaseServices firebase;

    public FirebaseAuthFilter(FirebaseServices firebase) {
        this.firebase = firebase;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {

        AuthUser user = null;
        if (!firebase.enabled()) {
            user = AuthUser.DEV; // local dev mode
        } else {
            String header = req.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                String token = header.substring(7).trim();
                try {
                    FirebaseToken decoded = firebase.auth().verifyIdToken(token, true);
                    user = new AuthUser(decoded.getUid(), decoded.getEmail(), false);
                } catch (FirebaseAuthException e) {
                    log.debug("Rejected Firebase token: {}", e.getAuthErrorCode());
                    res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired token");
                    return;
                }
            }
        }

        if (user != null) {
            var authority = new SimpleGrantedAuthority(user.guest() ? "ROLE_GUEST" : "ROLE_USER");
            var authentication = new UsernamePasswordAuthenticationToken(user, null, List.of(authority));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        chain.doFilter(req, res);
    }
}
