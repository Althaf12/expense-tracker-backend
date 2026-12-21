package com.expensetracker.security;

import com.expensetracker.exception.ForbiddenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The ownership rule (audit C2): a client-sent userId must be the signed-in user.
 */
class UserScopeTest {

    private static final String ME = "11111111-1111-1111-1111-111111111111";
    private static final String OTHER = "22222222-2222-2222-2222-222222222222";

    private final UserScopeInterceptor interceptor = new UserScopeInterceptor();
    private final UserScopeBodyAdvice advice = new UserScopeBodyAdvice();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(ME, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest("POST", "/api/expense/add")));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void ownPathVariableIsAllowed() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/user-expenses/" + ME);
        req.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("userId", ME));
        assertThat(interceptor.preHandle(req, new MockHttpServletResponse(), new Object())).isTrue();
    }

    @Test
    void someoneElsesPathVariableIsRefused() {
        MockHttpServletRequest req = new MockHttpServletRequest("DELETE", "/api/user/" + OTHER);
        req.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("userId", OTHER));
        assertThatThrownBy(() -> interceptor.preHandle(req, new MockHttpServletResponse(), new Object()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void someoneElsesQueryParameterIsRefused() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/reports/expenses/excel");
        req.addParameter("userId", OTHER);
        assertThatThrownBy(() -> interceptor.preHandle(req, new MockHttpServletResponse(), new Object()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void signedOutRequestWithUserIdIsRefused() {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/monthly-balance/all");
        req.addParameter("userId", ME);
        assertThatThrownBy(() -> interceptor.preHandle(req, new MockHttpServletResponse(), new Object()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void adminPathsAreLeftToTheAdminRole() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/admin/scheduler/run");
        req.addParameter("userId", OTHER);
        assertThat(interceptor.preHandle(req, new MockHttpServletResponse(), new Object())).isTrue();
    }

    @Test
    void mapBodyWithSomeoneElsesIdIsRefused() {
        Map<String, Object> body = new HashMap<>(Map.of("userId", OTHER, "year", 2026));
        assertThatThrownBy(() -> read(body)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void mapBodyWithoutIdGetsTheSignedInUser() {
        Map<String, Object> body = new HashMap<>(Map.of("year", 2026));
        read(body);
        assertThat(body).containsEntry("userId", ME);
    }

    @Test
    void objectBodyWithoutIdGetsTheSignedInUser() {
        // The audit's example: PUT /api/expense/update with userId left out
        Dto body = new Dto();
        read(body);
        assertThat(body.getUserId()).isEqualTo(ME);
    }

    @Test
    void objectBodyWithSomeoneElsesIdIsRefused() {
        Dto body = new Dto();
        body.setUserId(OTHER);
        assertThatThrownBy(() -> read(body)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void bodyWithoutUserIdPropertyIsUntouched() {
        assertThat(read("plain text")).isEqualTo("plain text");
    }

    @Test
    void rateLimiterAllowsUpToTheLimitThenRefuses() {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
        RateLimiter limiter = new RateLimiter(2, 60_000, fixed);
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
        assertThat(limiter.tryAcquire("b")).isTrue();
    }

    private Object read(Object body) {
        return advice.afterBodyRead(body, null, (MethodParameter) null, Object.class, null);
    }

    public static class Dto {
        private String userId;

        public String getUserId() {
            return userId;
        }

        public void setUserId(String userId) {
            this.userId = userId;
        }
    }
}
