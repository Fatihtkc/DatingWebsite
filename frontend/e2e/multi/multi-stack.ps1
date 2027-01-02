<#
.SYNOPSIS
  Starts or stops a two-instance test stack: one throwaway MySQL 8 (Docker, port 3308), one shared Redis 7
  (Docker, port 6380), Mailpit (SMTP 1026, UI 8026) and TWO backend processes from the same JAR, on ports 8081 and
  8082, both with app.rate-limit.store=redis. `node e2e/multi/verify.mjs` then checks rate limits, presence and
  chat frames across them. The developer database (port 3306) is never used, nor the single-instance E2E stack.

.DESCRIPTION
  up    : recreates the containers (empty database and Redis every time), starts both backends with test-only
          settings and seeds the E2E accounts (e2e/stack/seed.sql).
  down  : stops both backends and removes the containers.
  -Build: rebuilds the backend JAR first (./mvnw -DskipTests package).

  Secrets are generated for each run and passed only to the backend processes (both get the same ones: a token
  issued by one instance must be accepted by the other). Firebase is off; AWS gets invalid credentials.
#>
param(
  [ValidateSet('up', 'down')] [string] $Action = 'up',
  [switch] $Build
)

$ErrorActionPreference = 'Continue'
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..\..')
$backend = Join-Path $root 'backend'
$stack = Join-Path $PSScriptRoot '..\stack'
$run = Join-Path $PSScriptRoot '..\.run\multi'
New-Item -ItemType Directory -Force $run | Out-Null
$run = Resolve-Path $run
$ports = @(8081, 8082)

function Stop-Stack {
  foreach ($port in $ports) {
    $pidFile = Join-Path $run "backend-$port.pid"
    if (Test-Path $pidFile) {
      Stop-Process -Id (Get-Content $pidFile) -Force -ErrorAction SilentlyContinue
      Remove-Item $pidFile -Force
    }
  }
  foreach ($name in 'soulm-mi-mysql', 'soulm-mi-redis', 'soulm-mi-mailpit') {
    docker rm -f -v $name 2>$null | Out-Null   # -v: the anonymous volume goes too
  }
}

function New-Secret([int] $bytes) {
  $buffer = New-Object byte[] $bytes
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buffer)
  return $buffer
}

if ($Action -eq 'down') { Stop-Stack; Write-Host 'Two-instance stack stopped.'; exit 0 }

Stop-Stack

$jar = Join-Path $backend 'target\backend-0.0.1-SNAPSHOT.jar'
if ($Build -or -not (Test-Path $jar)) {
  Push-Location $backend
  & .\mvnw.cmd -q -DskipTests package
  if ($LASTEXITCODE -ne 0) { throw 'Backend build failed.' }
  Pop-Location
}

$dbPassword = [Convert]::ToBase64String((New-Secret 18)) -replace '[^A-Za-z0-9]', 'x'
docker run -d --name soulm-mi-mysql -e "MYSQL_ROOT_PASSWORD=$dbPassword" -e MYSQL_DATABASE=soulm_mi -p 3308:3306 mysql:8.0 `
  --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci | Out-Null
docker run -d --name soulm-mi-redis -p 6380:6379 redis:7.4-alpine | Out-Null
docker run -d --name soulm-mi-mailpit -p 1026:1025 -p 8026:8025 axllent/mailpit | Out-Null

Write-Host 'Waiting for MySQL...'
$deadline = (Get-Date).AddMinutes(2)
do {
  Start-Sleep -Seconds 2
  docker exec -e "MYSQL_PWD=$dbPassword" soulm-mi-mysql mysql '-h127.0.0.1' -uroot -e 'SELECT 1' soulm_mi 2>$null | Out-Null
} until ($LASTEXITCODE -eq 0 -or (Get-Date) -gt $deadline)
if ($LASTEXITCODE -ne 0) { throw 'MySQL did not start.' }

# Test-only secrets for this run, the same for both instances (never written to disk).
$env:SPRING_PROFILES_ACTIVE = 'e2e'
$env:DB_PASSWORD = $dbPassword
$env:JWT_SECRET = [Convert]::ToBase64String((New-Secret 64))
$env:OTP_SECRET = [Convert]::ToBase64String((New-Secret 36))
$env:MAIL_USERNAME = 'multi@soulm.test'
$env:MAIL_PASSWORD = 'mailpit-accepts-anything'
$env:AWS_ACCESS_KEY_ID = 'multi-invalid'
$env:AWS_SECRET_ACCESS_KEY = 'multi-invalid'

$processes = @()
foreach ($port in $ports) {
  $javaArgs = @(
    '-jar', $jar,
    "--server.port=$port", "--management.server.port=$($port + 10)",
    '--spring.datasource.url=jdbc:mysql://localhost:3308/soulm_mi',
    '--spring.datasource.username=root',
    '--spring.mail.host=localhost', '--spring.mail.port=1026',
    '--spring.mail.properties.mail.smtp.auth=false', '--spring.mail.properties.mail.smtp.starttls.enable=false',
    '--app.firebase.enabled=false',
    '--app.frontend-url=http://localhost:3000',
    '--app.rate-limit.store=redis',
    '--app.redis.url=redis://localhost:6380',
    "--file.upload-dir=$(Join-Path $run "uploads-$port")",
    "--logging.file.name=$(Join-Path $run "backend-$port.log")"
  )
  $process = Start-Process java -ArgumentList $javaArgs -PassThru -WindowStyle Hidden
  $process.Id | Set-Content (Join-Path $run "backend-$port.pid")
  $processes += $process
  # The first instance runs the Flyway migrations; the second starts once the schema is there.
  if ($port -eq $ports[0]) {
    Write-Host "Waiting for the backend on $port..."
    $deadline = (Get-Date).AddMinutes(3); $up = $false
    do {
      Start-Sleep -Seconds 2
      if ($process.HasExited) { throw "The backend on $port exited. See $run\backend-$port.log" }
      try { Invoke-WebRequest "http://localhost:$port/api/users/check-user" -Method Post -ContentType 'application/json' -Body '{"email":"probe@soulm.test","username":"probe_user"}' -UseBasicParsing -TimeoutSec 3 | Out-Null; $up = $true }
      catch { if ($_.Exception.Response) { $up = $true } }
    } until ($up -or (Get-Date) -gt $deadline)
    if (-not $up) { throw "The backend on $port did not answer in time." }
  }
}
foreach ($name in 'SPRING_PROFILES_ACTIVE', 'DB_PASSWORD', 'JWT_SECRET', 'OTP_SECRET', 'MAIL_USERNAME', 'MAIL_PASSWORD', 'AWS_ACCESS_KEY_ID', 'AWS_SECRET_ACCESS_KEY') {
  Remove-Item "Env:$name" -ErrorAction SilentlyContinue
}

$port = $ports[1]
Write-Host "Waiting for the backend on $port..."
$deadline = (Get-Date).AddMinutes(3); $up = $false
do {
  Start-Sleep -Seconds 2
  if ($processes[1].HasExited) { throw "The backend on $port exited. See $run\backend-$port.log" }
  try { Invoke-WebRequest "http://localhost:$port/api/users/check-user" -Method Post -ContentType 'application/json' -Body '{"email":"probe2@soulm.test","username":"probe_user2"}' -UseBasicParsing -TimeoutSec 3 | Out-Null; $up = $true }
  catch { if ($_.Exception.Response) { $up = $true } }
} until ($up -or (Get-Date) -gt $deadline)
if (-not $up) { throw "The backend on $port did not answer in time." }

# The startup probes counted towards the shared check-user limit: start the checks from empty buckets.
docker exec soulm-mi-redis redis-cli FLUSHALL | Out-Null

# Seed accounts (same as the single-instance E2E stack).
$hashLibs = Join-Path $run 'hash-libs'
Remove-Item $hashLibs -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $hashLibs | Out-Null
Push-Location $hashLibs
$entries = jar tf $jar | Where-Object { $_ -match '^BOOT-INF/lib/(spring-security-crypto|spring-jcl|commons-logging|spring-core)-[^/]+\.jar$' }
jar xf $jar @entries
Pop-Location
$hashes = @(java -cp (Join-Path $hashLibs 'BOOT-INF/lib/*') (Join-Path $stack 'BcryptHash.java') 'E2e-Manager-Pass1' 'E2e-Moderator-Pass1' 'E2e-Member-Pass1' | Where-Object { $_ -like '$2?$*' })
if ($hashes.Count -ne 3) { throw 'Hashing the seed passwords failed.' }
$seed = (Get-Content (Join-Path $stack 'seed.sql') -Raw).Replace('{MANAGER_HASH}', $hashes[0]).Replace('{MODERATOR_HASH}', $hashes[1]).Replace('{MEMBER_HASH}', $hashes[2])
$seed | docker exec -i -e "MYSQL_PWD=$dbPassword" soulm-mi-mysql mysql -uroot soulm_mi
if ($LASTEXITCODE -ne 0) { throw 'Seeding failed.' }

Write-Host 'Two-instance stack is up: backends http://localhost:8081 and http://localhost:8082, Redis localhost:6380, MySQL localhost:3308 (soulm_mi).'
