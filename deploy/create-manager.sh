#!/usr/bin/env bash
# Creates the first manager account. Refuses when there is one already (managers hire the others in the application).
set -euo pipefail
cd "$(dirname "$0")"
read -r -p "First name: " first; read -r -p "Last name: " last; read -r -p "E-mail: " email; read -r -p "Phone: " phone
read -r -s -p "Password (12+ characters, upper and lower case, a digit): " password; echo
printf '%s\n' "$first" "$last" "$email" "$phone" "$password" | docker compose run --rm --no-deps -T backend --app.first-manager=true
