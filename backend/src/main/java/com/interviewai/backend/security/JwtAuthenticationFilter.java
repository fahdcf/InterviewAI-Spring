package com.interviewai.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Pattern BEARER = Pattern.compile(
            "Bearer ([A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+)", Pattern.CASE_INSENSITIVE);
    private final JwtService jwtService;
    private final AccountDetailsService accountDetailsService;
    private final AuthenticationEntryPoint authenticationEntryPoint;

    public JwtAuthenticationFilter(JwtService jwtService, AccountDetailsService accountDetailsService,
            AuthenticationEntryPoint authenticationEntryPoint) {
        this.jwtService = jwtService;
        this.accountDetailsService = accountDetailsService;
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var headers = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!headers.hasMoreElements()) {
            chain.doFilter(request, response);
            return;
        }

        try {
            var bearer = BEARER.matcher(headers.nextElement());
            if (headers.hasMoreElements() || !bearer.matches()) {
                throw new BadCredentialsException("Invalid Authorization header.");
            }
            JwtService.TokenClaims tokenClaims = jwtService.validate(bearer.group(1));
            AccountPrincipal accountPrincipal = accountDetailsService.loadForToken(tokenClaims)
                    .orElseThrow(() -> new BadCredentialsException("Access token is no longer valid."));
            var authentication = UsernamePasswordAuthenticationToken.authenticated(
                    accountPrincipal, null, accountPrincipal.getAuthorities());
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (JwtException | IllegalArgumentException | BadCredentialsException error) {
            SecurityContextHolder.clearContext();
            authenticationEntryPoint.commence(request, response, new BadCredentialsException("Invalid access token."));
            return;
        }

        chain.doFilter(request, response);
    }
}
