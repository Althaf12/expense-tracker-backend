package com.expensetracker.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

/**
 * Refuses any request whose {@code userId} path variable or query parameter is not the
 * signed-in user. Runs before every controller, so a new endpoint is covered by default.
 */
@Component
public class UserScopeInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (UserScope.isAdminPath(request.getRequestURI())) {
            return true;
        }
        Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars instanceof Map<?, ?> map && map.get("userId") != null) {
            UserScope.check(map.get("userId").toString());
        }
        String[] params = request.getParameterValues("userId");
        if (params != null) {
            for (String p : params) {
                UserScope.check(p);
            }
        }
        return true;
    }
}
