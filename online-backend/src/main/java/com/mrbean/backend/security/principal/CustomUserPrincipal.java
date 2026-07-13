package com.mrbean.backend.security.principal;

import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.security.Principal;
import java.util.Collection;
import java.util.List;

@Getter
@AllArgsConstructor
public class CustomUserPrincipal implements Principal {

    private final String userId;

    private final String fullName;

    private final String email;

    private final Role role;

    private final AccountStatus accountStatus;

    @Override
    public String getName() {
        return fullName;
    }

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(
                new SimpleGrantedAuthority("ROLE_" + role.name())
        );
    }

}