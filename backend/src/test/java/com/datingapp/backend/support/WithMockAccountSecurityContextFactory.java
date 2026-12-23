package com.datingapp.backend.support;

import com.datingapp.backend.security.CustomUserDetails;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

public class WithMockAccountSecurityContextFactory implements WithSecurityContextFactory<WithMockAccount> {

    @Override
    public SecurityContext createSecurityContext(WithMockAccount account){
        CustomUserDetails principal = new CustomUserDetails(
            account.id(), account.email(), "not-used", account.role(), account.banned());

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        return context;
    }
}
