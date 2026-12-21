package com.sreai.shop.auth;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;

public final class ShopPrincipal implements UserDetails, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final IdentityDomain domain;
    private final String id;
    private final String username;
    private final String password;
    private final boolean enabled;
    private final List<GrantedAuthority> authorities;

    private ShopPrincipal(IdentityDomain domain, String id, String username, String password, boolean enabled) {
        this.domain = domain;
        this.id = id;
        this.username = username;
        this.password = password;
        this.enabled = enabled;
        this.authorities = List.of(new SimpleGrantedAuthority("ROLE_" + domain.name()));
    }

    public static ShopPrincipal admin(String username, String passwordHash) {
        return new ShopPrincipal(IdentityDomain.ADMIN, "env-admin", username, passwordHash, true);
    }

    public static ShopPrincipal customer(Long customerId, String username, String passwordHash, boolean enabled) {
        return new ShopPrincipal(IdentityDomain.CUSTOMER, customerId.toString(), username, passwordHash, enabled);
    }

    public IdentityDomain domain() {
        return domain;
    }

    public String id() {
        return id;
    }

    public String username() {
        return username;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
