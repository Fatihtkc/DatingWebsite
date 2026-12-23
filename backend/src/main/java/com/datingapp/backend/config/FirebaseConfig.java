package com.datingapp.backend.config;

import com.datingapp.backend.exception.FirebaseInitializationException;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

/**
 * Initialises Firebase Cloud Messaging from the service-account key at {@code app.firebase.credentials}
 * (a Spring resource location: {@code classpath:...} in local runs, {@code file:...} in deployments,
 * set through the FIREBASE_CREDENTIALS environment variable). The key file is never packaged into the JAR.
 *
 * Disabled with {@code app.firebase.enabled=false} (tests); push notifications are then skipped.
 * When enabled, a missing or unreadable key stops the application at startup, as before.
 */
@Component
@ConditionalOnProperty(name = "app.firebase.enabled", havingValue = "true", matchIfMissing = true)
public class FirebaseConfig {

    private final Resource credentials;

    public FirebaseConfig(@Value("${app.firebase.credentials}") Resource credentials){
        this.credentials = credentials;
    }

    @PostConstruct
    public void initialize(){
        try(InputStream serviceAccount = credentials.getInputStream()){

            FirebaseOptions options = FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(serviceAccount)).build();

            if(FirebaseApp.getApps().isEmpty()){
                FirebaseApp.initializeApp(options);
            }
        } catch(IOException e){
            throw new FirebaseInitializationException(
                "Firebase could not be initialized from app.firebase.credentials (set FIREBASE_CREDENTIALS).", e);
        }
    }
}
