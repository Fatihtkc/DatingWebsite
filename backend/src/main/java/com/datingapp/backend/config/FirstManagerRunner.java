package com.datingapp.backend.config;

import com.datingapp.backend.dto.manager.ManagerCreateDTO;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.service.ManagerService;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * {@code --app.first-manager=true} (deploy/create-manager.sh): creates the first manager of an installation and exits.
 * Managers hire all other staff in the application, but nobody could create the first one without writing SQL.
 * Reads first name, last name, e-mail, phone and password from standard input, one per line, so the password is in
 * no command line, environment or log. Refuses when a manager exists: it is no way around the normal hiring.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.first-manager", havingValue = "true")
public class FirstManagerRunner implements ApplicationRunner {

    private final ManagerRepository managers;
    private final ManagerService managerService;
    private final Validator validator;
    private final ConfigurableApplicationContext context;

    @Override
    public void run(ApplicationArguments args) throws IOException {
        int exitCode;
        try {
            create(System.in);
            log.info("The first manager was created.");
            exitCode = 0;
        } catch (IllegalStateException e){
            log.error("No manager was created: {}", e.getMessage());
            exitCode = 1;
        }
        int code = exitCode;
        System.exit(SpringApplication.exit(context, () -> code));
    }

    void create(InputStream input) throws IOException {
        if (managers.count() > 0){
            throw new IllegalStateException("there is a manager already; managers hire the others in the application");
        }
        BufferedReader lines = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        ManagerCreateDTO manager = new ManagerCreateDTO();
        manager.setFirstName(lines.readLine());
        manager.setLastName(lines.readLine());
        manager.setEmail(lines.readLine());
        manager.setPhone(lines.readLine());
        manager.setPassword(lines.readLine());

        Set<ConstraintViolation<ManagerCreateDTO>> problems = validator.validate(manager);
        if (!problems.isEmpty()){
            // Property and rule only, never the value typed.
            throw new IllegalStateException(problems.stream().map(p -> p.getPropertyPath() + ": " + p.getMessage())
                .sorted().collect(Collectors.joining("; ")));
        }
        managerService.hireManager(manager, null);
    }
}
