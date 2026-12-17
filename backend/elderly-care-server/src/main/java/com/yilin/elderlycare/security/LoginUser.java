package com.yilin.elderlycare.security;

import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Spring Security 认证用户上下文封装
 */
@Getter
public class LoginUser implements UserDetails {

    private final Long userId;
    private final String username;
    private final String password;
    private final String realName;
    private final String phone;
    private final Long communityId;
    private final String communityName;
    private final String userType;
    private final boolean enabled;
    private final Integer tokenVersion;
    private final List<String> roles;
    private final List<String> permissions;
    private final List<Long> boundCommunityIds;
    private final Collection<? extends GrantedAuthority> authorities;

    public LoginUser(
            Long userId,
            String username,
            String password,
            String realName,
            String phone,
            Long communityId,
            String communityName,
            String userType,
            boolean enabled,
            List<String> roles,
            List<String> permissions) {
        this(userId, username, password, realName, phone, communityId, communityName, userType, enabled, 0, roles, permissions, Collections.emptyList());
    }

    public LoginUser(
            Long userId,
            String username,
            String password,
            String realName,
            String phone,
            Long communityId,
            String communityName,
            String userType,
            boolean enabled,
            Integer tokenVersion,
            List<String> roles,
            List<String> permissions) {
        this(userId, username, password, realName, phone, communityId, communityName, userType, enabled, tokenVersion, roles, permissions, Collections.emptyList());
    }

    public LoginUser(
            Long userId,
            String username,
            String password,
            String realName,
            String phone,
            Long communityId,
            String communityName,
            String userType,
            boolean enabled,
            Integer tokenVersion,
            List<String> roles,
            List<String> permissions,
            List<Long> boundCommunityIds) {
        this.userId = userId;
        this.username = username;
        this.password = password;
        this.realName = realName;
        this.phone = phone;
        this.communityId = communityId;
        this.communityName = communityName;
        this.userType = userType;
        this.enabled = enabled;
        this.tokenVersion = tokenVersion != null ? tokenVersion : 0;
        this.roles = roles;
        this.permissions = permissions;
        this.boundCommunityIds = boundCommunityIds == null
                ? Collections.emptyList()
                : boundCommunityIds.stream().filter(Objects::nonNull).distinct().toList();

        Set<GrantedAuthority> authSet = new LinkedHashSet<>();
        for (String role : roles) {
            authSet.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String perm : permissions) {
            authSet.add(new SimpleGrantedAuthority(perm));
        }
        this.authorities = authSet;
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
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
