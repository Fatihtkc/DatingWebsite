package com.datingapp.backend.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 10 (security matrix, part 1, no Docker): every HTTP handler states its access rule with @PreAuthorize,
 * public ones included ("permitAll()"), and every ownership check by id also checks the role (ids repeat
 * across the three account tables). STOMP handlers are checked by
 * StompAuthChannelInterceptor instead. SecurityMatrixIT then checks the rules against real requests.
 */
class EndpointAuthorizationCoverageTest {

    /** The only handlers open to everyone. Adding one here is a security decision. */
    private static final Set<String> PUBLIC = Set.of(
        "AuthenticationController.authenticateUser", "AuthenticationController.appealBan", "AuthenticationController.beginSetup", "AuthenticationController.verifyLogin", "AuthenticationController.refresh", "AuthenticationController.logout",
        "VerificationController.sendVerification", "VerificationController.verifyOtp", "VerificationController.forgotPassword",
        "VerificationController.validateToken", "VerificationController.resetPassword",
        "UserController.checkUser", "UserController.createUser",
        "MediaController.serve");

    @Test
    void everyHandlerHasAnAccessRuleAndOnlyTheListedOnesArePublic() throws Exception {
        List<String> missing = new ArrayList<>();
        Set<String> publicHandlers = new TreeSet<>();
        Set<String> ownershipWithoutRole = new TreeSet<>();
        int handlers = 0;

        for(Method method : handlerMethods()){
            if(AnnotatedElementUtils.hasAnnotation(method, MessageMapping.class)){
                continue;
            }
            handlers++;
            String name = method.getDeclaringClass().getSimpleName() + "." + method.getName();
            PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
            if(rule == null){
                missing.add(name);
                continue;
            }
            String expression = rule.value().replace(" ", "");
            if(expression.contains("permitAll")){
                publicHandlers.add(name);
            }
            if(expression.contains("principal.id") && expression.contains("==") && !expression.contains("hasRole(")){
                ownershipWithoutRole.add(name);
            }
        }

        assertThat(handlers).as("handlers found").isGreaterThan(50);
        assertThat(missing).as("handlers without @PreAuthorize").isEmpty();
        assertThat(ownershipWithoutRole).as("ownership checks without a role check").isEmpty();
        assertThat(publicHandlers).as("public handlers").containsExactlyInAnyOrderElementsOf(PUBLIC);
    }

    private static List<Method> handlerMethods() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        List<Method> methods = new ArrayList<>();
        for(BeanDefinition candidate : scanner.findCandidateComponents("com.datingapp.backend.controller")){
            Class<?> type = Class.forName(candidate.getBeanClassName());
            for(Method method : type.getDeclaredMethods()){
                if(AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)
                        || AnnotatedElementUtils.hasAnnotation(method, MessageMapping.class)){
                    methods.add(method);
                }
            }
        }
        return methods;
    }
}
