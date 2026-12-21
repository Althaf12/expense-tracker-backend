package com.expensetracker.security;

import com.expensetracker.exception.ForbiddenException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The one rule behind every user-scoped endpoint: a {@code userId} sent by the client
 * must be the signed-in user's own ID, which comes only from the access token.
 */
public final class UserScope {

    private UserScope() {
    }

    /** The signed-in user's ID, or null when nobody is signed in. */
    public static String currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null
                || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        return auth.getPrincipal().toString();
    }

    /** The signed-in user's ID; refuses when nobody is signed in. */
    public static String requireCurrentUserId() {
        String current = currentUserId();
        if (current == null) {
            throw new ForbiddenException("Not signed in");
        }
        return current;
    }

    /** Refuses unless {@code requested} is empty or the signed-in user's own ID. */
    public static void check(String requested) {
        if (requested == null || requested.isBlank()) {
            return;
        }
        String current = currentUserId();
        if (current == null || !current.equals(requested.trim())) {
            throw new ForbiddenException("You can only access your own data");
        }
    }

    /** Paths that act on other users on purpose, and are limited to admins in SecurityConfig. */
    public static boolean isAdminPath(String uri) {
        return uri != null && uri.contains("/api/admin/");
    }
}
