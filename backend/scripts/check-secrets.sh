#!/usr/bin/env bash
# Secret hygiene and rotation check for the SoulM backend. Run from anywhere inside the repository:
#
#   bash backend/scripts/check-secrets.sh            (Git Bash on Windows, or any bash)
#
# It NEVER prints a secret value. Output contains only file paths, line numbers, property names,
# environment-variable names, counts and a status. Nothing is written to disk, and no value or hash of
# an old secret is kept anywhere (Phase 11).
#
# Checks:
#   1. Tracked and staged config files contain no literal secret values.
#   2. Local, untracked config files contain no secret keys at all (secrets come from the environment).
#   3. A built JAR (backend/target/*.jar), if present, contains no local config or Firebase key
#      and no literal secret values.
#   4. The secret environment variables are set.
#   5. Git history (every ref): the four secret properties and the README setup text only ever hold
#      placeholders (${ENV}) or ***REMOVED***, never a plain-text value.
#
# Exit code: 0 when every check passes, 1 otherwise.

set -u
set -o pipefail
set +x   # never trace: a trace would print values

ROOT="$(git rev-parse --show-toplevel 2>/dev/null)" || { echo "Run this inside the repository."; exit 2; }
cd "$ROOT" || exit 2

FAILURES=0
pass() { printf '  [OK]   %s\n' "$1"; }
fail() { printf '  [FAIL] %s\n' "$1"; FAILURES=$((FAILURES + 1)); }
warn() { printf '  [WARN] %s\n' "$1"; }

# Property keys that hold secrets, by suffix (case-insensitive).
SECRET_KEY_RE='(password|secret|secretkey|private[-_.]?key|api[-_.]?key|access[-_.]?key(id)?)$'
# Public test fixtures, documented as such inside the file.
ALLOWLIST_RE='^backend/src/test/resources/application-test\.properties$'

# Reads `file:line:content` lines (git grep -n / grep -n -H output) on stdin and reports literal
# secrets: a value is literal when it is not empty and not a ${...} placeholder.
# Runs inside a pipeline (a subshell), so it signals findings through its exit status: 1 = found.
report_literal_secrets() {   # $1 = label for the source
  local found=0 file line content key value entry
  while IFS= read -r entry; do
    file="${entry%%:*}"; entry="${entry#*:}"
    line="${entry%%:*}"; content="${entry#*:}"
    [[ "$file" =~ $ALLOWLIST_RE ]] && continue
    content="${content%$'\r'}"
    [[ "$content" =~ ^[[:space:]]*[#!] ]] && continue
    [[ "$content" == *=* ]] || continue
    key="${content%%=*}"; key="${key//[[:space:]]/}"
    value="${content#*=}"; value="${value#"${value%%[![:space:]]*}"}"
    shopt -s nocasematch
    if [[ "$key" =~ $SECRET_KEY_RE ]] && [[ -n "$value" ]] && [[ "$value" != \$\{* ]]; then
      printf '  [FAIL] %s: literal value for %s at %s:%s\n' "$1" "'$key'" "$file" "$line"
      found=1
    fi
    shopt -u nocasematch
  done
  return $found
}

# Runs a scan pipeline and records the outcome in the parent shell.
scan() {   # $1 = label, $2 = success message, rest = command producing file:line:content
  local label="$1" ok="$2"; shift 2
  if { "$@" 2>/dev/null || true; } | report_literal_secrets "$label"; then
    pass "$ok"
  else
    FAILURES=$((FAILURES + 1))
  fi
}

echo "1. Tracked and staged configuration files"
CONFIG_GLOBS=('*.properties' '*.yml' '*.yaml' '*.env' '.env*')
scan "staged" "no literal secret values in the index (what the next commit would contain)" \
  git grep -n --cached -I -e '=' -- "${CONFIG_GLOBS[@]}"
scan "working tree" "no literal secret values in tracked working-tree files" \
  git grep -n -I -e '=' -- "${CONFIG_GLOBS[@]}"

echo "2. Local (untracked) configuration files"
LOCAL_FOUND=0
while IFS= read -r -d '' f; do
  rel="${f#./}"
  [[ "$rel" =~ $ALLOWLIST_RE ]] && continue                          # public test fixtures
  git ls-files --error-unmatch "$rel" >/dev/null 2>&1 && continue   # tracked files were checked above
  LOCAL_FOUND=1
  bad=0
  while IFS= read -r raw || [[ -n "$raw" ]]; do
    raw="${raw%$'\r'}"
    [[ "$raw" =~ ^[[:space:]]*[#!] ]] && continue
    [[ "$raw" == *=* ]] || continue
    key="${raw%%=*}"; key="${key//[[:space:]]/}"
    value="${raw#*=}"; value="${value#"${value%%[![:space:]]*}"}"
    shopt -s nocasematch
    if [[ "$key" =~ $SECRET_KEY_RE ]] && [[ -n "$value" ]] && [[ "$value" != \$\{* ]]; then
      fail "$rel defines secret key '$key' (move it to an environment variable)"
      bad=1
    fi
    shopt -u nocasematch
  done < "$f"
  [[ $bad -eq 0 ]] && pass "$rel holds no secret keys"
done < <(find ./backend -path ./backend/target -prune -o -type f \( -name 'application*.properties' -o -name 'application*.yml' \) -print0)
[[ $LOCAL_FOUND -eq 0 ]] && pass "no local configuration files found"

echo "3. Built JAR"
JAR="$(ls backend/target/*.jar 2>/dev/null | grep -v '\.original$' | head -n 1)"
if [[ -z "$JAR" ]]; then
  warn "no JAR in backend/target (build one with: cd backend && ./mvnw -DskipTests package)"
elif ! command -v jar >/dev/null 2>&1; then
  warn "the 'jar' tool (JDK) is not on PATH; cannot inspect $JAR"
else
  forbidden="$(jar tf "$JAR" | grep -iE 'application-dev|\.example$|firebase.*\.json|adminsdk.*\.json' || true)"
  if [[ -n "$forbidden" ]]; then
    while IFS= read -r entry; do fail "$JAR contains $entry"; done <<< "$forbidden"
  else
    pass "$JAR contains no local config, template or Firebase key"
  fi
  CONFIG_ENTRIES="$(jar tf "$JAR" | grep -E '^BOOT-INF/classes/[^/]+\.(properties|ya?ml)$' || true)"
  if [[ -n "$CONFIG_ENTRIES" ]]; then
    TMP="$(mktemp -d)"
    # shellcheck disable=SC2086  # entries contain no spaces
    ( cd "$TMP" && jar xf "$ROOT/$JAR" $CONFIG_ENTRIES )
    jar_config_lines() { (cd "$TMP" && grep -r -n -H -I -e '=' BOOT-INF); }
    scan "jar" "packaged configuration contains no literal secret values" jar_config_lines
    rm -rf "$TMP"
  fi
fi

echo "4. Secret environment variables"
REQUIRED_VARS=(JWT_SECRET OTP_SECRET DB_PASSWORD MAIL_USERNAME MAIL_PASSWORD)
for var in "${REQUIRED_VARS[@]}"; do
  if [[ -n "${!var:-}" ]]; then pass "$var is set"; else fail "$var is not set"; fi
done
if [[ -n "${FIREBASE_CREDENTIALS:-}" ]]; then pass "FIREBASE_CREDENTIALS is set"; else warn "FIREBASE_CREDENTIALS is not set (fine for local runs, required for a packaged JAR)"; fi

echo "5. Git history: no secret value was ever committed in plain text"
# Phase 11: the four leaked values (rotated 2026-11-23, removed from history 2026-11-25) are no longer compared
# with the environment; no value or hash of them is kept anywhere. Instead every value of the four secret
# properties ever added in any commit, on any ref, must be empty, an ${ENV} placeholder or ***REMOVED***.
# The README's database setup lines are checked the same way. Only property names and counts are printed.
SECRET_PROPS=(jwt.secret app.security.otp-secret spring.datasource.password spring.mail.password)
allowed() { [[ -z "$1" || "$1" == \$\{* || "$1" == '***REMOVED***' ]]; }
# The one allowlisted file (ALLOWLIST_RE above: the public test fixtures of the "test" profile) is left out here too.
# Until 2027-01-01 it was not, so committing it (a2ef16d) made this step report its fixture values as 4 FAILs;
# none of them equals a real secret (compared in memory, nothing printed). Exactly one path, no glob.
ALLOWLIST_PATH='backend/src/test/resources/application-test.properties'
HISTORY="$(git log --all -p --format= -- '*.properties' '*.yml' '*.yaml' '*README*' ":(exclude)$ALLOWLIST_PATH" 2>/dev/null | grep -E '^\+[^+]')"
for prop in "${SECRET_PROPS[@]}"; do
  literal=0; total=0
  while IFS= read -r raw; do
    raw="${raw#+}"; raw="${raw%$'\r'}"
    key="${raw%%=*}"; key="${key//[[:space:]]/}"
    [[ "$key" == "$prop" ]] || continue
    value="${raw#*=}"; value="${value#"${value%%[![:space:]]*}"}"; value="${value%"${value##*[![:space:]]}"}"
    total=$((total + 1))
    allowed "$value" || literal=$((literal + 1))
  done <<< "$HISTORY"
  if [[ $literal -gt 0 ]]; then
    fail "'$prop' has $literal plain-text value(s) in git history (of $total): clean the history"
  else
    pass "'$prop' is never committed in plain text ($total value(s) in history, all placeholders or removed)"
  fi
done
# README: "Replace `<user>` and `<password>` with the actual username and password ..." (README.txt, until 2026-11).
readme_literal=0
while IFS= read -r raw; do
  value="$(printf '%s' "$raw" | sed -nE 's/.*Replace `[^`]*` and `([^`]*)` with the actual username and password.*/\1/p')"
  [[ -z "$value" ]] && continue
  allowed "$value" || readme_literal=$((readme_literal + 1))
done <<< "$HISTORY"
if [[ $readme_literal -gt 0 ]]; then
  fail "README setup text names a database password in plain text $readme_literal time(s) in git history"
else
  pass "README setup text never names a database password in plain text"
fi
unset HISTORY value raw

# 6. The test profile must travel with the code: without it a clean clone cannot run `./mvnw test`. Its values are
#    public fixtures (allowlisted above), so the file is safe to commit; this only reports whether git knows it.
echo "6. Test resources a clean clone needs"
for test_file in backend/src/test/resources/application-test.properties backend/src/test/resources/docker-java.properties; do
  if git -C "$ROOT" ls-files --error-unmatch "$test_file" >/dev/null 2>&1; then
    pass "$test_file is tracked"
  elif git -C "$ROOT" check-ignore -q "$test_file"; then
    fail "$test_file is gitignored: a clean clone cannot run the tests"
  else
    warn "$test_file is not tracked yet: add it to git, or a clean clone cannot run the tests"
  fi
done

echo
if [[ $FAILURES -eq 0 ]]; then
  echo "All checks passed."
  exit 0
fi
echo "$FAILURES check(s) failed."
exit 1
