package com.datingapp.backend.config;

import com.datingapp.backend.exception.FirebaseInitializationException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class FirebaseConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(FirebaseConfig.class);

    @Test
    void isSkippedWhenDisabled(){
        runner.withPropertyValues("app.firebase.enabled=false")
            .run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).doesNotHaveBean(FirebaseConfig.class);
            });
    }

    @Test
    void isEnabledByDefaultAndFailsStartupWhenTheKeyIsMissing(){
        // Same behaviour as before the change: an enabled Firebase without a readable key stops the app.
        runner.withPropertyValues("app.firebase.credentials=classpath:no-such-firebase-key.json")
            .run(context -> {
                assertThat(context).hasFailed();
                assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(java.io.FileNotFoundException.class);
                assertThat(context.getStartupFailure()).rootCause().isNotNull();
                assertThat(findCause(context.getStartupFailure(), FirebaseInitializationException.class)).isTrue();
            });
    }

    private static boolean findCause(Throwable error, Class<? extends Throwable> type){
        for (Throwable current = error; current != null; current = current.getCause()){
            if (type.isInstance(current)){
                return true;
            }
        }
        return false;
    }
}
