package com.fintech.apigateway.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RateLimitFilterTest {

    private static MockHttpServletResponse post(RateLimitFilter filter, String uri, String ip) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        req.setRemoteAddr(ip);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, mock(FilterChain.class));
        return res;
    }

    @Test
    void registrationIsRateLimitedPerClientIp() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(2, 100);
        assertThat(post(filter, "/api/v1/auth/register", "10.0.0.1").getStatus()).isEqualTo(200);
        assertThat(post(filter, "/api/v1/auth/register", "10.0.0.1").getStatus()).isEqualTo(200);
        MockHttpServletResponse third = post(filter, "/api/v1/auth/register", "10.0.0.1");
        assertThat(third.getStatus()).isEqualTo(429);
        assertThat(third.getHeader("Retry-After")).isNotNull();
        // another client is not affected
        assertThat(post(filter, "/api/v1/auth/register", "10.0.0.2").getStatus()).isEqualTo(200);
    }

    @Test
    void registrationsDoNotConsumeTheLoginQuota() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(2, 100);
        post(filter, "/api/v1/auth/register", "10.0.0.3");
        post(filter, "/api/v1/auth/register", "10.0.0.3");
        assertThat(post(filter, "/api/v1/auth/login", "10.0.0.3").getStatus()).isEqualTo(200);
    }

    @Test
    void onlyAnonymousPostEndpointsUseTheIpBuckets() {
        assertThat(RateLimitFilter.anonymousBucket(new MockHttpServletRequest("POST", "/api/v1/auth/login"))).isEqualTo("login");
        assertThat(RateLimitFilter.anonymousBucket(new MockHttpServletRequest("POST", "/api/v1/auth/register"))).isEqualTo("register");
        assertThat(RateLimitFilter.anonymousBucket(new MockHttpServletRequest("GET", "/api/v1/auth/register"))).isNull();
        assertThat(RateLimitFilter.anonymousBucket(new MockHttpServletRequest("POST", "/api/v1/transactions/deposits"))).isNull();
    }
}
