package com.kyr.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

public final class CurrentUser {
    private CurrentUser() {}

    /** The signed-in user, or 401. */
    public static AuthUser require() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser u && !u.guest()) return u;
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    /** The signed-in user, a guest (if allowed), or 401. */
    public static AuthUser orGuest(HttpServletRequest req, boolean guestsAllowed) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser u) return u;
        if (guestsAllowed) return AuthUser.guest(req.getRemoteAddr());
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to use the assistant");
    }
}
