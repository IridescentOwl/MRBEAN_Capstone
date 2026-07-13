package com.mrbean.backend.security.jwt;

import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.security.principal.CustomUserPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    @Override
    protected void doFilterInternal(

            HttpServletRequest request,

            HttpServletResponse response,

            FilterChain filterChain)

            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {

            filterChain.doFilter(request, response);
            return;

        }

        try {

            String token = authHeader.substring(7);

            if (!jwtService.isTokenValid(token)) {

                filterChain.doFilter(request, response);
                return;

            }

            Claims claims = jwtService.extractClaims(token);

            CustomUserPrincipal principal = new CustomUserPrincipal(

                    claims.getSubject(),

                    claims.get("name", String.class),

                    claims.get("email", String.class),

                    Role.valueOf(claims.get("role", String.class)),

                    AccountStatus.ACTIVE

            );

            UsernamePasswordAuthenticationToken authentication =

                    new UsernamePasswordAuthenticationToken(

                            principal,

                            null,

                            principal.getAuthorities()

                    );

            authentication.setDetails(

                    new WebAuthenticationDetailsSource()

                            .buildDetails(request)

            );

            SecurityContextHolder.getContext()

                    .setAuthentication(authentication);

        }

        catch (JwtException e) {

            SecurityContextHolder.clearContext();

        }

        filterChain.doFilter(request, response);

    }

}