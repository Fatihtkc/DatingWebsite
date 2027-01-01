package com.datingapp.backend.support;

import com.datingapp.backend.enums.Role;
import org.springframework.security.test.context.support.WithSecurityContext;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Runs a test as an authenticated account whose principal is a real {@code CustomUserDetails}, so
 * {@code @AuthenticationPrincipal CustomUserDetails} and {@code #id == principal.id} expressions work.
 *
 * Remember that ids are only unique within one account table (users, moderators, managers).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
@WithSecurityContext(factory = WithMockAccountSecurityContextFactory.class)
public @interface WithMockAccount {

    long id() default 1L;

    Role role() default Role.USER;

    String email() default "account@example.test";

    boolean banned() default false;
}
