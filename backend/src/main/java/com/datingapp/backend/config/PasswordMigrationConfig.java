package com.datingapp.backend.config;

import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.UserRepository;

import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * BCrypt-hashes any password still stored in plain text (accounts from before hashing), in all three account
 * tables, at startup. Since the §14 work (F12) only rows whose value does not start like a BCrypt hash are
 * loaded ({@code NOT LIKE '$2%'}): it used to load every account on every start. Each candidate is still
 * checked against the full BCrypt format before it is hashed, so a real hash is never hashed twice. Logs counts
 * only, never a value.
 */
@Configuration
public class PasswordMigrationConfig {

    private static final Logger log = LoggerFactory.getLogger(PasswordMigrationConfig.class);

    /** Every BCrypt hash starts with $2a$, $2b$ or $2y$. */
    static final String BCRYPT_PREFIX_PATTERN = "$2%";

    private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$.{53}$");

    @Bean
    public CommandLineRunner migratePlainTextPasswords(UserRepository users, ModeratorRepository moderators, ManagerRepository managers,
            PasswordEncoder passwordEncoder){
        return args -> {
            int hashed = 0;
            for (var user : users.findByPasswordNotLike(BCRYPT_PREFIX_PATTERN)){
                if (needsHash(user.getPassword())){
                    user.setPassword(passwordEncoder.encode(user.getPassword()));
                    users.save(user);
                    hashed++;
                }
            }
            for (var moderator : moderators.findByPasswordNotLike(BCRYPT_PREFIX_PATTERN)){
                if (needsHash(moderator.getPassword())){
                    moderator.setPassword(passwordEncoder.encode(moderator.getPassword()));
                    moderators.save(moderator);
                    hashed++;
                }
            }
            for (var manager : managers.findByPasswordNotLike(BCRYPT_PREFIX_PATTERN)){
                if (needsHash(manager.getPassword())){
                    manager.setPassword(passwordEncoder.encode(manager.getPassword()));
                    managers.save(manager);
                    hashed++;
                }
            }
            if (hashed > 0){
                log.info("Hashed {} plain-text password(s) at startup", hashed);
            }
        };
    }

    static boolean needsHash(String password){
        return password != null && !BCRYPT.matcher(password).matches();
    }
}
