# Secret configuration and rotation

The backend reads every secret **only from environment variables**. No properties file in the repository holds a real value, and none can enter the packaged JAR: `application-dev*.properties`, `*.example` files and Firebase keys are excluded in `backend/pom.xml`.

Older commits contain literal values for `jwt.secret`, `app.security.otp-secret`, `spring.datasource.password` and `spring.mail.password`, and some of those commits are on GitHub, including `origin/main`. **Treat those four values as compromised and rotate them.** Cleaning the git history is a separate, later step that needs its own approval. Rotation is what makes the leaked values useless.

## Environment variables

| Variable | Property | Required | Format |
|---|---|---|---|
| `JWT_SECRET` | `jwt.secret` | yes | Base64 that decodes to **at least 64 bytes** (HS512) |
| `OTP_SECRET` | `app.security.otp-secret` | yes | At least 32 characters |
| `DB_PASSWORD` | `spring.datasource.password` | yes | Password of the database account in `spring.datasource.username` |
| `MAIL_USERNAME` | `spring.mail.username` | yes | SMTP account (the Gmail address) |
| `MAIL_PASSWORD` | `spring.mail.password` | yes | Gmail **app password** |
| `FIREBASE_CREDENTIALS` | `app.firebase.credentials` | for a packaged JAR | Spring resource location, e.g. `file:C:/secrets/firebase.json`. Defaults to the classpath file during `spring-boot:run` and IDE runs. |
| `SPRING_PROFILES_ACTIVE` | | for IDE runs and JARs | `dev` locally, `prod` in production. `./mvnw spring-boot:run` sets `dev` itself. |

If a required variable is missing, the application stops at startup and the error names the missing placeholder. If a value is present but unusable (too short, not Base64, still a `CHANGE_ME` template), the error names the property. **Values are never printed** (`config/RequiredSecretsValidator`).

### Production deployment values (Phase 10, not secrets)

The `prod` profile also needs these; they have no default, and `config/ProductionConfigValidator` refuses unsafe ones at start (the error names the property, never the value). Template: `backend/src/main/resources/application-prod.properties.example`.

| Variable | Property | Rule |
|---|---|---|
| `DB_URL` | `spring.datasource.url` | JDBC URL of the production database |
| `DB_USERNAME` | `spring.datasource.username` | Database account (password: `DB_PASSWORD`) |
| `CORS_ALLOWED_ORIGIN` | `app.cors.allowed-origins` | One https origin, not localhost, no wildcard |
| `FRONTEND_URL` | `app.frontend-url` | https; base of the password-reset link |
| `TRUSTED_PROXIES` | `server.tomcat.remoteip.internal-proxies` | Java regex of the reverse-proxy addresses, for example `10\.0\.0\.5|10\.0\.0\.6`. Never `.*`. |

**About `TRUSTED_PROXIES`.** Tomcat believes `X-Forwarded-For` and `X-Forwarded-Proto` only from these addresses. Too narrow (the proxy is not listed): every client appears with the proxy's address, so all of them share one rate-limit bucket and the login lockout per IP, and HTTPS requests look like HTTP (redirect loop). Too wide (`.*` or a public range): any client can claim any address and dodge per-IP limits. List exactly the proxy (or load-balancer) addresses the application sees as its peer.

## Setting variables on Windows without leaking them

Do **not** type values on a command line: `setx NAME value` and inline assignments are saved in PowerShell's history. Use one of these instead:

- **System dialog:** Start → "Edit environment variables for your account" → New.
- **PowerShell, generated secret** (the value is never shown or saved in history):

  ```powershell
  $bytes = New-Object byte[] 64
  [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  [Environment]::SetEnvironmentVariable('JWT_SECRET', [Convert]::ToBase64String($bytes), 'User')

  $bytes = New-Object byte[] 48
  [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  [Environment]::SetEnvironmentVariable('OTP_SECRET', [Convert]::ToBase64String($bytes), 'User')
  ```

- **PowerShell, a value you already have** (Gmail app password, DB password, typed into a hidden prompt):

  ```powershell
  $secure = Read-Host -AsSecureString 'MAIL_PASSWORD'
  [Environment]::SetEnvironmentVariable('MAIL_PASSWORD', [Net.NetworkCredential]::new('', $secure).Password, 'User')
  ```

User-level variables only reach **newly started** terminals and IDEs. Restart VS Code after setting them. In an IDE run configuration, also set `SPRING_PROFILES_ACTIVE=dev`.

## Rotation steps, in this order

| # | Secret | Steps | Effect on users |
|---|---|---|---|
| 1 | JWT signing secret | Generate a new value (above) and restart the backend. | Every access token becomes invalid. The frontend renews it silently with the refresh token: refresh tokens are random values stored in the database, not JWTs, so **nobody is logged out**. Tokens forged with the leaked secret stop working. |
| 2 | OTP HMAC secret | Generate a new value and restart. | Codes sent in the last 10 minutes stop working; people request a new code. |
| 3 | Gmail app password | Google Account → Security → 2-Step Verification → App passwords. **Create the new one first**, set `MAIL_PASSWORD`, restart, send a test e-mail (for example "forgot password"), **then delete the old app password**. | E-mail keeps working if you follow this order. |
| 4 | MySQL password | Recommended: stop using `root` for the application. Create a dedicated account (statements below), set `spring.datasource.username` in your local `application-dev.properties` and `DB_PASSWORD` in the environment, and restart. Then change the `root` password too, because the old one leaked. | The application does not start until `DB_PASSWORD` matches. Update any other tool that logs in as `root`. |

Dedicated database account. Run these in the MySQL client as an administrator. The client does not save statements containing `IDENTIFIED` in its history, but type the password there, never in a file.

```sql
CREATE USER 'soulm_app'@'localhost' IDENTIFIED BY '<new password>';
-- DDL rights are needed while the schema is managed by Hibernate/Flyway; no DROP, no global rights.
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON soulm_schema.* TO 'soulm_app'@'localhost';

ALTER USER 'root'@'localhost' IDENTIFIED BY '<new root password>';
```

Repeat every step in any other environment that ran with the old values, such as a server or CI.

## Checklist: the old secrets are no longer in use

Run `bash backend/scripts/check-secrets.sh` from Git Bash. It prints only names and statuses, never values.

- [ ] Script step 1: no literal secret values in tracked or staged files.
- [ ] Script step 2: no local configuration file defines a secret key.
- [ ] Script step 3: the JAR (`cd backend && ./mvnw -DskipTests package` first) contains no local config or Firebase key, and no literal secret values.
- [ ] Script step 4: all five variables are set.
- [ ] Script step 5 (since Phase 11, 2026-11-25): in git history, on every ref, `jwt.secret`, `app.security.otp-secret`, `spring.datasource.password` and `spring.mail.password` (and the README database setup text) only ever hold `${ENV}` placeholders or `***REMOVED***`. The four values leaked before were rotated (2026-11-23; the script then confirmed every current value differed from them) and removed from the history with git-filter-repo; no copy or hash of them is kept. Should a secret ever be committed again: rotate it first, then clean the history the same way.
- [ ] An access token copied before rotation (browser dev tools → Network → `Authorization` header) is rejected afterwards:
      `curl -i -H "Authorization: Bearer <old token>" http://localhost:8080/api/users/profile` returns `401`.
- [ ] The old Gmail app password no longer appears in the Google account, and a test e-mail arrives.
- [ ] Logging in to MySQL with the old password fails, for `root` and for any account that reused it.
- [ ] Every other environment (server, CI) has been updated.

## OTP_SECRET and two-step verification

`OTP_SECRET` also protects the stored authenticator keys. After it changes, codes from authenticator apps stop working. Recovery codes still work. Then:

- members turn two-step verification off with a recovery code and on again, or a manager resets it;
- a manager resets it for staff (Moderators, Managers), who set it up again at the next login;
- if no manager can get in, run `DELETE FROM two_factor WHERE account_type = 'MANAGER' AND account_id = <id>;` on the server and log in again.
