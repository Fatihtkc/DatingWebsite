package com.datingapp.backend.seed;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The synthetic seed runs only on an approved local test database, never in production. */
class SeedGuardTest {

    private static final List<String> ALLOWED = List.of("soulm_e2e");
    private static final String E2E = "jdbc:mysql://localhost:3307/soulm_e2e";

    @Test
    void theE2eDatabaseWithTheSeedProfileIsAccepted(){
        assertThatCode(() -> SeedGuard.check(List.of("e2e", "seed"), true, E2E, ALLOWED, 0)).doesNotThrowAnyException();
        assertThatCode(() -> SeedGuard.check(List.of("seed"), true, "jdbc:mysql://127.0.0.1/soulm_e2e?useSSL=false", ALLOWED, 0)).doesNotThrowAnyException();
    }

    @Test
    void productionOrAMissingSwitchIsRefused(){
        assertThatThrownBy(() -> SeedGuard.check(List.of("prod", "seed"), true, E2E, ALLOWED, 0)).hasMessageContaining("'prod' profile is active");
        assertThatThrownBy(() -> SeedGuard.check(List.of("e2e"), true, E2E, ALLOWED, 0)).hasMessageContaining("'seed' profile is not active");
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), false, E2E, ALLOWED, 0)).hasMessageContaining("app.seed.enabled");
    }

    @Test
    void onlyAnAllowedDatabaseOnThisMachine(){
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), true, "jdbc:mysql://db.example.com:3306/soulm_e2e", ALLOWED, 0))
            .hasMessageContaining("not on this machine");
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), true, "jdbc:mysql://localhost:3306/soulm_schema", ALLOWED, 0))
            .as("the developer database").hasMessageContaining("'soulm_schema' is not in app.seed.allowed-databases");
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), true, "jdbc:postgresql://localhost/soulm_e2e", ALLOWED, 0))
            .hasMessageContaining("not a MySQL URL");
    }

    @Test
    void aDatabaseWithRealAccountsIsRefusedAndEveryProblemIsNamed(){
        assertThatThrownBy(() -> SeedGuard.check(List.of("prod"), false, "jdbc:mysql://db.example.com/live", ALLOWED, 3))
            .hasMessageContaining("3 account(s) outside the test domains")
            .hasMessageContaining("'seed' profile").hasMessageContaining("'prod' profile").hasMessageContaining("app.seed.enabled")
            .hasMessageContaining("not on this machine").hasMessageContaining("'live'");
    }

    @Test
    void theDeveloperDatabaseOnlyWithItsOwnSwitchAndEveryOtherCondition(){
        String dev = "jdbc:mysql://localhost:3306/soulm_schema";
        List<String> both = List.of("soulm_e2e", "soulm_schema");
        assertThatCode(() -> SeedGuard.check(List.of("dev", "seed"), true, dev, both, 14, true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> SeedGuard.check(List.of("dev", "seed"), true, dev, both, 14, false))
            .as("without the switch").hasMessageContaining("14 account(s) outside the test domains");
        assertThatThrownBy(() -> SeedGuard.check(List.of("dev", "seed"), true, dev, ALLOWED, 14, true))
            .as("not listed").hasMessageContaining("'soulm_schema' is not in app.seed.allowed-databases");
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), true, "jdbc:mysql://localhost:3306/soulm_schema_copy", List.of("soulm_schema_copy"), 3, true))
            .as("another name").hasMessageContaining("applies only to 'soulm_schema'").hasMessageContaining("3 account(s)");
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), true, "jdbc:mysql://db.example.com:3306/soulm_schema", both, 3, true))
            .as("another machine").hasMessageContaining("not on this machine");
        assertThatThrownBy(() -> SeedGuard.check(List.of("prod", "seed"), true, dev, both, 3, true)).hasMessageContaining("'prod' profile is active");
        assertThatThrownBy(() -> SeedGuard.check(List.of("seed"), false, dev, both, 3, true)).hasMessageContaining("app.seed.enabled");
        assertThatThrownBy(() -> SeedGuard.check(List.of("dev"), true, dev, both, 3, true)).hasMessageContaining("'seed' profile is not active");
    }

    @Test
    void testAddressesAreRecognisedByTheirDomain(){
        assertThat(SeedGuard.isTestAddress("seed-001@seed.soulm.test")).isTrue();
        assertThat(SeedGuard.isTestAddress("e2e-ayla@soulm.test")).isTrue();
        assertThat(SeedGuard.isTestAddress("x@EXAMPLE.TEST")).isTrue();
        assertThat(SeedGuard.isTestAddress("deleted-4@deleted.invalid")).isTrue();
        assertThat(SeedGuard.isTestAddress("someone@gmail.com")).isFalse();
        assertThat(SeedGuard.isTestAddress("evil@soulm.test.example.com")).isFalse();
        assertThat(SeedGuard.isTestAddress(null)).isFalse();
    }
}
