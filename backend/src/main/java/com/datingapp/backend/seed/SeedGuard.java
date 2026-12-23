package com.datingapp.backend.seed;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The synthetic seed refuses to run unless every condition holds (all are checked, all failures reported):
 * <ol>
 *   <li>the {@code seed} profile is active and the {@code prod} profile is not;</li>
 *   <li>{@code app.seed.enabled=true} was given explicitly;</li>
 *   <li>the database is MySQL on this machine (localhost, 127.0.0.1 or ::1);</li>
 *   <li>its name is in {@code app.seed.allowed-databases} (default {@code soulm_e2e});</li>
 *   <li>it holds no account outside the test domains ({@code soulm.test}, {@code seed.soulm.test},
 *       {@code example.test}), so it never mixes with real people's data, the developer database included.</li>
 * </ol>
 * The one exception to the last rule is the owner's local developer database: with
 * {@code app.seed.developer-database=true} (default false) a database named exactly {@value #DEVELOPER_DATABASE} may hold
 * other accounts. Every other condition still applies (seed profile, no prod profile, the explicit switch, this machine,
 * listed in {@code app.seed.allowed-databases}); the switch is refused for any other database name. The seed adds rows
 * of its own only and never changes the existing ones.
 * {@code ProductionConfigValidator} also stops a production start with {@code app.seed.enabled=true}.
 */
public final class SeedGuard {

    /** The only database the developer-database switch applies to. */
    public static final String DEVELOPER_DATABASE = "soulm_schema";
    public static final Set<String> TEST_DOMAINS = Set.of("soulm.test", "seed.soulm.test", "example.test");
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]", "::1");
    private static final Pattern MYSQL_URL = Pattern.compile("^jdbc:mysql://([^/?]+)/([^?/]+)(?:\\?.*)?$");

    private SeedGuard(){
    }

    /** @throws IllegalStateException naming every failed condition */
    public static void check(Collection<String> activeProfiles, boolean enabled, String jdbcUrl, Collection<String> allowedDatabases,
            long accountsOutsideTestDomains){
        check(activeProfiles, enabled, jdbcUrl, allowedDatabases, accountsOutsideTestDomains, false);
    }

    /**
     * @param developerDatabase {@code app.seed.developer-database}: allows other accounts in {@value #DEVELOPER_DATABASE} only
     * @throws IllegalStateException naming every failed condition
     */
    public static void check(Collection<String> activeProfiles, boolean enabled, String jdbcUrl, Collection<String> allowedDatabases,
            long accountsOutsideTestDomains, boolean developerDatabase){

        boolean developerDatabaseAccepted = false;
        List<String> problems = new ArrayList<>();
        if (!activeProfiles.contains("seed")){
            problems.add("the 'seed' profile is not active");
        }
        if (activeProfiles.contains("prod")){
            problems.add("the 'prod' profile is active");
        }
        if (!enabled){
            problems.add("app.seed.enabled is not true");
        }
        Matcher url = MYSQL_URL.matcher(jdbcUrl == null ? "" : jdbcUrl.trim());
        if (!url.matches()){
            problems.add("the datasource is not a MySQL URL");
        } else {
            String hostAndPort = url.group(1).toLowerCase(Locale.ROOT);
            String host = hostAndPort.startsWith("[") ? hostAndPort.substring(0, hostAndPort.indexOf(']') + 1) : hostAndPort.replaceFirst(":\\d+$", "");
            if (!LOCAL_HOSTS.contains(host)){
                problems.add("the database is not on this machine (" + host + ")");
            }
            if (!allowedDatabases.contains(url.group(2))){
                problems.add("database '" + url.group(2) + "' is not in app.seed.allowed-databases");
            }
            if (developerDatabase){
                if (DEVELOPER_DATABASE.equals(url.group(2))){
                    developerDatabaseAccepted = true;
                } else {
                    problems.add("app.seed.developer-database applies only to '" + DEVELOPER_DATABASE + "', not '" + url.group(2) + "'");
                }
            }
        }
        if (accountsOutsideTestDomains > 0 && !developerDatabaseAccepted){
            problems.add(accountsOutsideTestDomains + " account(s) outside the test domains exist in this database");
        }
        if (!problems.isEmpty()){
            throw new IllegalStateException("The synthetic seed will not run: " + String.join("; ", problems) + ".");
        }
    }

    /** True for an address in one of {@link #TEST_DOMAINS} (or a deleted member's placeholder address). */
    public static boolean isTestAddress(String email){
        if (email == null){
            return false;
        }
        String lower = email.toLowerCase(Locale.ROOT);
        int at = lower.lastIndexOf('@');
        String domain = at < 0 ? "" : lower.substring(at + 1);
        return TEST_DOMAINS.contains(domain) || domain.equals("deleted.invalid");
    }
}
