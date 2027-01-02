<#
.SYNOPSIS
  Starts or stops the isolated E2E stack: a throwaway MySQL 8 (Docker, port 3307), Mailpit (SMTP 1025, UI/API 8025)
  and the backend JAR (port 8080) configured for them. The developer database (port 3306) is never touched.

.DESCRIPTION
  up    : recreates both containers (empty database every time), starts the backend with test-only settings and
          seeds the staff and member accounts the Playwright tests use. Rate-limit buckets are in memory, so every
          "up" also starts with fresh limits.
  down  : stops the backend and removes the containers.
  -Build: rebuilds the backend JAR first (./mvnw -DskipTests package).
  -Push : for a manual web push check only (frontend/docs/web-push-manual-test.md): turns Firebase on with the
          gitignored backend/src/main/resources/firebase-service-account.json (passed by path; never read or printed
          here). Without it Firebase stays off, as the Playwright tests expect.
  -Aws  : for a manual AWS Rekognition check only: photo moderation switches to Rekognition
          (app.moderation.provider=aws) and the backend gets NO placeholder AWS keys, so the AWS SDK's
          default chain uses what this shell already has (AWS_PROFILE, temporary keys with AWS_SESSION_TOKEN, or
          the default profile in ~/.aws). Without -Aws the provider is manual: moderators decide every photo. The run stops before anything starts if no source is found or if the
          keys are incomplete. Only the kind of source is printed, never a value. Each analysed photo is a paid
          Rekognition call (DetectModerationLabels).
  -Seed : after the E2E accounts, fills the database with synthetic test data (about 500 members, photos approved
          by a seed moderator, likes, matches, messages, complaints, notifications) through the application's own
          services, in a second short-lived backend process (profile seed, random port). It also hires a seed
          moderator and a seed manager with generated passwords, written only to e2e/.run/seed-credentials.properties
          (gitignored). Takes a few minutes. Not with -Aws (every photo would be a paid Rekognition call). The
          Playwright suite expects an unseeded stack: run it after a plain "up".
  selftest: checks the AWS credential handling above with fake values; starts nothing and reads no real value.

  Secrets are generated for each run and passed only to the backend process; the user's own environment
  variables (real secrets) are neither read nor changed. Firebase is off, mail goes to Mailpit, and (without
  -Aws) AWS gets deliberately invalid credentials, so every uploaded photo is left PENDING for a moderator (as
  when Rekognition is unavailable).
#>
param(
  [ValidateSet('up', 'down', 'selftest')] [string] $Action = 'up',
  [switch] $Build,
  [switch] $Push,
  [switch] $Aws,
  [switch] $Seed
)

$ErrorActionPreference = 'Continue'   # native tools write notices to stderr; failures are checked through exit codes
$root = Resolve-Path (Join-Path $PSScriptRoot '../../..')
$backend = Join-Path $root 'backend'
$run = Join-Path $PSScriptRoot '../.run'
New-Item -ItemType Directory -Force $run | Out-Null
$run = Resolve-Path $run
$pidFile = Join-Path $run 'backend.pid'
# Windows PowerShell 5.1 has no $IsWindows; PowerShell 7 (the Linux CI runner) does.
$onWindows = ($null -eq $IsWindows) -or $IsWindows
$hidden = if ($onWindows) { @{ WindowStyle = 'Hidden' } } else { @{} }
$homeDir = [Environment]::GetFolderPath('UserProfile')

function Stop-Stack {
  if (Test-Path $pidFile) {
    $backendPid = Get-Content $pidFile
    Stop-Process -Id $backendPid -Force -ErrorAction SilentlyContinue
    Remove-Item $pidFile -Force
  }
  foreach ($name in 'soulm-e2e-mysql', 'soulm-e2e-mailpit') {
    docker rm -f $name 2>$null | Out-Null
  }
}

function New-Secret([int] $bytes) {
  $buffer = New-Object byte[] $bytes
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buffer)
  return $buffer
}

$AwsVariableNames = 'AWS_ACCESS_KEY_ID', 'AWS_SECRET_ACCESS_KEY', 'AWS_SESSION_TOKEN', 'AWS_PROFILE'
$AwsPlaceholder = 'e2e-invalid'

<#
  Decides which AWS credentials the backend gets. Pure: it looks only at what it is given and returns the
  variables to set for the backend (Set) and a description of the source without any value (Source).
  Without -Aws: the placeholder keys, whatever the shell holds (the default E2E behaviour).
  With -Aws: nothing is set; the shell's own credentials reach the backend, checked first.
#>
function Get-AwsPlan([bool] $UseRealAws, [hashtable] $Environment, [bool] $SharedFilesExist) {
  if (-not $UseRealAws) {
    return @{
      Set      = [ordered]@{ AWS_ACCESS_KEY_ID = $AwsPlaceholder; AWS_SECRET_ACCESS_KEY = $AwsPlaceholder }
      Source   = 'deliberately invalid test credentials (uploaded photos stay PENDING)'
      Provider = 'manual'
    }
  }
  $id = $Environment['AWS_ACCESS_KEY_ID']
  $secret = $Environment['AWS_SECRET_ACCESS_KEY']
  if ($id -eq $AwsPlaceholder -or $secret -eq $AwsPlaceholder) {
    throw '-Aws: this shell still holds the E2E placeholder AWS keys. Remove AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY from it first.'
  }
  $hasId = -not [string]::IsNullOrEmpty($id)
  $hasSecret = -not [string]::IsNullOrEmpty($secret)
  if ($hasId -ne $hasSecret) {
    throw '-Aws: set both AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY in this shell, or neither.'
  }
  if ($hasId) {
    # The SDK reads environment keys before any profile, so they win over AWS_PROFILE.
    if ([string]::IsNullOrEmpty($Environment['AWS_SESSION_TOKEN'])) {
      $source = 'long-term keys from this shell (temporary keys or AWS_PROFILE are preferred)'
    } else {
      $source = 'temporary keys from this shell (with AWS_SESSION_TOKEN)'
    }
  } elseif (-not [string]::IsNullOrEmpty($Environment['AWS_PROFILE'])) {
    $source = 'the profile named by AWS_PROFILE in this shell'
  } elseif ($SharedFilesExist) {
    $source = 'the default profile in the shared AWS files (~/.aws)'
  } else {
    throw '-Aws: no AWS credentials found. Set AWS_PROFILE (for example after "aws sso login") or temporary keys in this shell, then run again.'
  }
  return @{ Set = [ordered]@{}; Source = $source; Provider = 'aws' }
}

function Get-CurrentAwsEnvironment {
  $current = @{}
  foreach ($name in $AwsVariableNames) { $current[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
  return $current
}

function Test-AwsSharedFiles {
  $candidates = @(
    [Environment]::GetEnvironmentVariable('AWS_SHARED_CREDENTIALS_FILE', 'Process'),
    [Environment]::GetEnvironmentVariable('AWS_CONFIG_FILE', 'Process'),
    (Join-Path $homeDir '.aws/credentials'),
    (Join-Path $homeDir '.aws/config')
  )
  foreach ($path in $candidates) { if ($path -and (Test-Path -LiteralPath $path -PathType Leaf)) { return $true } }
  return $false
}

function Invoke-SelfTest {
  $fake = 'FAKE-VALUE-not-a-real-credential-7f3a'
  $failures = New-Object System.Collections.Generic.List[string]
  function Check([string] $name, [scriptblock] $condition) {
    $ok = $false
    try { $ok = [bool](& $condition) } catch { $ok = $false }
    if ($ok) { Write-Host "  ok   $name" } else { Write-Host "  FAIL $name"; $failures.Add($name) }
  }
  function Get-Failure([scriptblock] $action) {
    try { & $action | Out-Null; return $null } catch { return $_.Exception.Message }
  }
  $none = @{ AWS_ACCESS_KEY_ID = $null; AWS_SECRET_ACCESS_KEY = $null; AWS_SESSION_TOKEN = $null; AWS_PROFILE = $null }
  $realLooking = @{ AWS_ACCESS_KEY_ID = $fake; AWS_SECRET_ACCESS_KEY = $fake; AWS_SESSION_TOKEN = $fake; AWS_PROFILE = $fake }

  Write-Host 'stack.ps1 selftest: AWS credential handling (fake values only; nothing is started)'
  $default = Get-AwsPlan $false $none $false
  Check 'default: the backend gets the placeholder access key' { $default.Set['AWS_ACCESS_KEY_ID'] -eq 'e2e-invalid' }
  Check 'default: the backend gets the placeholder secret key' { $default.Set['AWS_SECRET_ACCESS_KEY'] -eq 'e2e-invalid' }
  Check 'default: exactly those two variables are set' { $default.Set.Count -eq 2 }
  Check 'default: photos are moderated by hand (manual provider)' { $default.Provider -eq 'manual' }
  $defaultWithShellCredentials = Get-AwsPlan $false $realLooking $true
  Check 'default: the shell''s own credentials never replace the placeholders' {
    $defaultWithShellCredentials.Set['AWS_ACCESS_KEY_ID'] -eq 'e2e-invalid' -and $defaultWithShellCredentials.Set['AWS_SECRET_ACCESS_KEY'] -eq 'e2e-invalid'
  }

  $withProfile = Get-AwsPlan $true @{ AWS_PROFILE = $fake } $false
  Check '-Aws with AWS_PROFILE: no variable is set for the backend' { $withProfile.Set.Count -eq 0 }
  Check '-Aws with AWS_PROFILE: the source is the profile' { $withProfile.Source -like '*AWS_PROFILE*' }
  Check '-Aws switches photo moderation to Rekognition' { $withProfile.Provider -eq 'aws' }
  $withTemporary = Get-AwsPlan $true @{ AWS_ACCESS_KEY_ID = $fake; AWS_SECRET_ACCESS_KEY = $fake; AWS_SESSION_TOKEN = $fake } $false
  Check '-Aws with temporary keys: no variable is set, the source is temporary keys' { $withTemporary.Set.Count -eq 0 -and $withTemporary.Source -like 'temporary keys*' }
  $withFiles = Get-AwsPlan $true $none $true
  Check '-Aws with only ~/.aws files: the default profile is used' { $withFiles.Set.Count -eq 0 -and $withFiles.Source -like '*shared AWS files*' }
  Check '-Aws never sets the placeholder' {
    @($withProfile, $withTemporary, $withFiles) | ForEach-Object { $_.Set.Values } | Where-Object { $_ -eq 'e2e-invalid' } | Measure-Object | ForEach-Object { $_.Count -eq 0 }
  }

  $noSource = Get-Failure { Get-AwsPlan $true $none $false }
  Check '-Aws with no credentials at all: stops before starting' { $noSource -like '-Aws: no AWS credentials found*' }
  $partial = Get-Failure { Get-AwsPlan $true @{ AWS_ACCESS_KEY_ID = $fake } $false }
  Check '-Aws with an access key but no secret: stops' { $partial -like '-Aws: set both*' }
  $leftover = Get-Failure { Get-AwsPlan $true @{ AWS_ACCESS_KEY_ID = 'e2e-invalid'; AWS_SECRET_ACCESS_KEY = 'e2e-invalid' } $true }
  Check '-Aws with leftover placeholder keys in the shell: stops' { $leftover -like '-Aws: this shell still holds*' }

  $everyText = @($default.Source, $defaultWithShellCredentials.Source, $withProfile.Source, $withTemporary.Source, $withFiles.Source, $noSource, $partial, $leftover)
  Check 'no message or description contains a credential value' { -not ($everyText | Where-Object { $_ -like "*$fake*" }) }

  # Static check of this script: no output command prints an AWS variable or the plan's values.
  $printing = Select-String -LiteralPath $PSCommandPath -Pattern 'Write-(Host|Output|Verbose|Information|Warning)|Out-File|Set-Content|Add-Content' |
    Where-Object { $_.Line -match '\$env:AWS_|AWS_[A-Z_]+''\]|\.Set\[|\.Set\.Values|Get-CurrentAwsEnvironment' }
  Check 'the script never writes an AWS variable or plan value anywhere' { @($printing).Count -eq 0 }

  if ($failures.Count -gt 0) { Write-Host "selftest: $($failures.Count) check(s) failed."; return 1 }
  Write-Host 'selftest: all checks passed.'
  return 0
}

if ($Action -eq 'selftest') { exit (Invoke-SelfTest) }

if ($Action -eq 'down') { Stop-Stack; Write-Host 'E2E stack stopped.'; exit 0 }

# Decided before anything is stopped or started, so a missing AWS source with -Aws changes nothing.
if ($Seed -and $Aws) { throw '-Seed cannot be combined with -Aws: every seeded photo would be a paid Rekognition call.' }
$awsPlan = Get-AwsPlan $Aws.IsPresent (Get-CurrentAwsEnvironment) (Test-AwsSharedFiles)

Stop-Stack

if ($Build -or -not (Test-Path (Join-Path $backend 'target/backend-0.0.1-SNAPSHOT.jar'))) {
  Push-Location $backend
  if ($onWindows) { & .\mvnw.cmd -q -DskipTests package } else { & ./mvnw -q -DskipTests package }
  if ($LASTEXITCODE -ne 0) { throw 'Backend build failed.' }
  Pop-Location
}
# A copy: the running backend would otherwise lock the file that the next Maven build replaces.
$jar = Join-Path $run 'backend.jar'
Copy-Item (Join-Path $backend 'target/backend-0.0.1-SNAPSHOT.jar') $jar -Force

$dbPassword = [Convert]::ToBase64String((New-Secret 18)) -replace '[^A-Za-z0-9]', 'x'
docker run -d --name soulm-e2e-mysql -e "MYSQL_ROOT_PASSWORD=$dbPassword" -e MYSQL_DATABASE=soulm_e2e -p 3307:3306 mysql:8.0 `
  --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci | Out-Null
docker run -d --name soulm-e2e-mailpit -p 1025:1025 -p 8025:8025 axllent/mailpit | Out-Null

# Over TCP: the image's first-run setup server answers on the socket only, before the real server is there.
Write-Host 'Waiting for MySQL...'
$deadline = (Get-Date).AddMinutes(2)
do {
  Start-Sleep -Seconds 2
  docker exec -e "MYSQL_PWD=$dbPassword" soulm-e2e-mysql mysql '-h127.0.0.1' -uroot -e 'SELECT 1' soulm_e2e 2>$null | Out-Null
} until ($LASTEXITCODE -eq 0 -or (Get-Date) -gt $deadline)
if ($LASTEXITCODE -ne 0) { throw 'MySQL did not start.' }

# Test-only secrets for this run (never written to disk).
$env:SPRING_PROFILES_ACTIVE = 'e2e'
$env:DB_PASSWORD = $dbPassword
$jwtSecret = [Convert]::ToBase64String((New-Secret 64))
$otpSecret = [Convert]::ToBase64String((New-Secret 36))
$env:JWT_SECRET = $jwtSecret
$env:OTP_SECRET = $otpSecret
$env:MAIL_USERNAME = 'e2e@soulm.test'
$env:MAIL_PASSWORD = 'e2e-mailpit-accepts-anything'
# AWS: the placeholders by default; with -Aws nothing is set and the shell's own credentials are inherited.
foreach ($entry in $awsPlan.Set.GetEnumerator()) { Set-Item -Path "Env:$($entry.Key)" -Value $entry.Value }
Write-Host "AWS for this run: $($awsPlan.Source). Photo moderation: $($awsPlan.Provider)."
$uploads = Join-Path $run 'uploads'
$javaArgs = @(
  '-jar', $jar,
  '--spring.datasource.url=jdbc:mysql://localhost:3307/soulm_e2e',
  '--spring.datasource.username=root',
  '--spring.mail.host=localhost', '--spring.mail.port=1025',
  '--spring.mail.properties.mail.smtp.auth=false', '--spring.mail.properties.mail.smtp.starttls.enable=false',
  "--app.firebase.enabled=$(if ($Push) { 'true' } else { 'false' })",
  "--app.moderation.provider=$($awsPlan.Provider)",
  '--app.frontend-url=http://localhost:3000',
  "--file.upload-dir=$uploads",
  "--logging.file.name=$(Join-Path $run 'backend.log')"
)
if ($Push) {
  $firebaseKey = Join-Path $backend 'src/main/resources/firebase-service-account.json'
  if (-not (Test-Path $firebaseKey)) { throw 'firebase-service-account.json is missing in backend/src/main/resources (needed for -Push).' }
  $javaArgs += "--app.firebase.credentials=file:$firebaseKey"
  Write-Host 'Firebase push is ON for this run.'
}
# No stream redirection: a redirected child inherits the caller's pipes and keeps them open while it runs.
$process = Start-Process java -ArgumentList $javaArgs -PassThru @hidden
$process.Id | Set-Content $pidFile
# Only what this script set is removed: with -Aws the shell's own AWS variables are left as they were.
foreach ($name in @('SPRING_PROFILES_ACTIVE', 'DB_PASSWORD', 'JWT_SECRET', 'OTP_SECRET', 'MAIL_USERNAME', 'MAIL_PASSWORD') + @($awsPlan.Set.Keys)) {
  Remove-Item "Env:$name" -ErrorAction SilentlyContinue   # this shell only; the backend keeps its copy
}

Write-Host 'Waiting for the backend...'
$deadline = (Get-Date).AddMinutes(3)
$up = $false
do {
  Start-Sleep -Seconds 2
  if ($process.HasExited) { throw "The backend exited. See $run\backend.log" }
  try { Invoke-WebRequest 'http://localhost:8080/api/users/check-user' -Method Post -ContentType 'application/json' -Body '{"email":"probe@soulm.test","username":"probe_user"}' -UseBasicParsing -TimeoutSec 3 | Out-Null; $up = $true }
  catch { if ($_.Exception.Response) { $up = $true } }
} until ($up -or (Get-Date) -gt $deadline)
if (-not $up) { throw 'The backend did not answer in time.' }

# Seed accounts. Passwords are fixed test values (see e2e/support/accounts.ts), hashed with the backend's BCrypt.
# The encoder comes out of the JAR itself, so its version always matches the backend's.
$hashLibs = Join-Path $run 'hash-libs'
Remove-Item $hashLibs -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $hashLibs | Out-Null
Push-Location $hashLibs
$entries = jar tf $jar | Where-Object { $_ -match '^BOOT-INF/lib/(spring-security-crypto|spring-jcl|commons-logging|spring-core)-[^/]+\.jar$' }
jar xf $jar @entries
Pop-Location
# Every JAR by name: PowerShell on Linux would expand a wildcard into separate arguments.
$cp = (Get-ChildItem (Join-Path $hashLibs 'BOOT-INF/lib') -Filter *.jar).FullName -join [IO.Path]::PathSeparator
# Only the hash lines: a logging library may print a notice first.
$hashes = @(java -cp $cp (Join-Path $PSScriptRoot 'BcryptHash.java') 'E2e-Manager-Pass1' 'E2e-Moderator-Pass1' 'E2e-Member-Pass1' | Where-Object { $_ -like '$2?$*' })
if ($hashes.Count -ne 3) { throw 'Hashing the seed passwords failed.' }
# (Not $seed: PowerShell names are case-insensitive, and $Seed is the -Seed switch.)
$seedSql = (Get-Content (Join-Path $PSScriptRoot 'seed.sql') -Raw).Replace('{MANAGER_HASH}', $hashes[0]).Replace('{MODERATOR_HASH}', $hashes[1]).Replace('{MEMBER_HASH}', $hashes[2])
$seedSql | docker exec -i -e "MYSQL_PWD=$dbPassword" soulm-e2e-mysql mysql -uroot soulm_e2e
if ($LASTEXITCODE -ne 0) { throw 'Seeding failed.' }

if ($Seed) {
  # The synthetic seed: the same JAR, a second process on a random port that seeds through the services and exits.
  # It refuses anything but this local soulm_e2e database (SeedGuard). Passwords go only to the credentials file.
  Write-Host 'Seeding synthetic test data (about 500 members; this takes a few minutes)...'
  $credentials = Join-Path $run 'seed-credentials.properties'
  $seedLog = Join-Path $run 'seed.log'
  $seedArgs = @($javaArgs | Where-Object { $_ -notlike '--logging.file.name=*' }) + @(
    '--server.port=0', '--management.server.port=0',
    '--app.seed.enabled=true',
    "--app.seed.photos-dir=$(Join-Path $backend 'seed/photos')",
    "--app.seed.credentials-file=$credentials",
    "--logging.file.name=$seedLog"
  )
  $seedEnv = @{ SPRING_PROFILES_ACTIVE = 'e2e,seed'; DB_PASSWORD = $dbPassword; JWT_SECRET = $jwtSecret; OTP_SECRET = $otpSecret;
                MAIL_USERNAME = 'e2e@soulm.test'; MAIL_PASSWORD = 'e2e-mailpit-accepts-anything' }
  foreach ($entry in $seedEnv.GetEnumerator()) { Set-Item -Path "Env:$($entry.Key)" -Value $entry.Value }
  foreach ($entry in $awsPlan.Set.GetEnumerator()) { Set-Item -Path "Env:$($entry.Key)" -Value $entry.Value }
  $seedProcess = Start-Process java -ArgumentList $seedArgs -PassThru @hidden -Wait
  foreach ($name in @($seedEnv.Keys) + @($awsPlan.Set.Keys)) { Remove-Item "Env:$name" -ErrorAction SilentlyContinue }
  if ($seedProcess.ExitCode -ne 0) { throw "The synthetic seed failed (exit $($seedProcess.ExitCode)). See $seedLog" }
  # The report lists counts only (never a password).
  $lines = Get-Content $seedLog
  $start = ($lines | Select-String -SimpleMatch 'Synthetic seed finished' | Select-Object -Last 1).LineNumber
  if ($start) { $lines[($start - 1)..([Math]::Min($lines.Count - 1, $start + 18))] | Where-Object { $_ -match 'Synthetic seed finished|^\s+[a-z].*: \d+$' } | ForEach-Object { Write-Host $_ } }
  Write-Host "Seed accounts: their e-mails and generated passwords are in $credentials (gitignored; never commit or share it)."
}

Write-Host 'E2E stack is up: backend http://localhost:8080, Mailpit http://localhost:8025, MySQL localhost:3307 (soulm_e2e).'
