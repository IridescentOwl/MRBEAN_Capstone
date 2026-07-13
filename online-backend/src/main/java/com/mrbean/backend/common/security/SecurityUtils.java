package com.mrbean.backend.common.security;

import com.mrbean.backend.security.principal.CustomUserPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {}

    public static CustomUserPrincipal getCurrentUser() {

        return (CustomUserPrincipal)

                SecurityContextHolder

                        .getContext()

                        .getAuthentication()

                        .getPrincipal();

    }

}