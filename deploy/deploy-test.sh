#!/usr/bin/env bash
# 기존 meetudy 서버의 DB/비밀파일을 보존하며 준비된 릴리스를 한 번 배포한다.
set -euo pipefail
umask 077

release=${1:?Usage: deploy-test.sh COMMIT-RUN-ATTEMPT}
[[ "$release" =~ ^[0-9a-f]{40}-[0-9]+-[0-9]+$ ]] || { echo 'Invalid release id' >&2; exit 1; }
root=${MEETUDY_DEPLOY_ROOT:-"$HOME/meetudy"}
cd "$root"
root=$(pwd -P)
candidate="$root/releases/$release"
test -d "$candidate"
for program in sudo flock gzip curl python3 sha256sum; do
  command -v "$program" > /dev/null || { echo "Missing program: $program" >&2; exit 1; }
done
for file in compose.server.yml compose.app.yml .env.db-admin .env.app .env.migration; do
  test -s "$root/$file" || { echo "Missing server file: $file" >&2; exit 1; }
done

# SSH가 끊기거나 재시도되어도 같은 서버에서 두 배포가 DB를 동시에 변경하지 않는다.
exec 9> "$root/.deploy.lock"
flock -n 9 || { echo 'Another deployment is running' >&2; exit 1; }
(cd "$candidate" && sha256sum --check SHA256SUMS)

base=(sudo -n docker compose --project-name meetudy --project-directory "$root" --env-file "$root/.env.db-admin" -f "$root/compose.server.yml" -f "$root/compose.app.yml")
image="meetudy-backend:$release"
sudo -n docker info > /dev/null
test "$("${base[@]}" ps --status running -q mysql | wc -l)" -eq 1 || { echo 'Existing MySQL must be running' >&2; exit 1; }

# 빌드 실패 시 서비스에 영향을 주지 않도록 중단 전에 이미지를 완성한다.
sudo -n docker build --tag "$image" "$candidate"
cat > "$candidate/release.yml" <<EOF
services:
  app:
    image: $image
  migration:
    volumes:
      - $candidate/build/libs:/deploy:ro
EOF
next=("${base[@]}" -f "$candidate/compose.migration.yml" -f "$candidate/release.yml")
"${next[@]}" config --quiet
"${next[@]}" pull migration

phase=before-stop
trap 'code=$?; if ((code != 0)); then echo "Deployment failed during $phase. No automatic DB restore. Inspect the logs before restarting or retrying; MySQL DDL may already have committed." >&2; fi' EXIT
phase=stop-app
"${base[@]}" stop app

# 서버 데이터를 로컬 데이터로 교체하지 않는다. 변경 전 서버 DB만 비공개 파일로 백업한다.
phase=backup
mkdir -p "$root/backups"
backup="$root/backups/$release.sql.gz"
test ! -e "$backup" || { echo 'Backup already exists; use a new workflow run' >&2; exit 1; }
"${base[@]}" exec -T mysql sh -ec '
  export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
  exec mysqldump -uroot --single-transaction --quick --hex-blob --no-tablespaces --set-gtid-purged=OFF "$MYSQL_DATABASE"
' | gzip > "$backup.partial"
gzip -t "$backup.partial"
mv "$backup.partial" "$backup"

phase=migration
"${next[@]}" run --rm --no-deps migration

phase=start-app
"${next[@]}" up -d --no-deps --no-build app

phase=verify-api
ready=false
for attempt in $(seq 1 60); do
  if curl --silent --show-error --fail --max-time 5 --get \
      'http://127.0.0.1:8080/api/midpoints' \
      --data-urlencode 'stations=강남,왕십리,사당' --data-urlencode 'limit=5' \
      --output "$candidate/health.json" 2>/dev/null &&
      python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); assert d["success"] is True and len(d["data"]["candidates"]) == 5' "$candidate/health.json" 2>/dev/null; then
    ready=true
    break
  fi
  sleep 2
done
if [[ "$ready" != true ]]; then
  "${next[@]}" logs --tail=100 app
  "${next[@]}" stop app
  echo 'New API did not become ready; application stopped. Database and backup retained.' >&2
  exit 1
fi

# 성공한 릴리스만 기록한다. 이후 운영 명령도 이 override를 포함해야 같은 이미지를 사용한다.
printf '%s\n' "$release" > "$root/current-release.tmp"
mv "$root/current-release.tmp" "$root/current-release"
phase=complete
printf 'Deployment succeeded: %s\nBackup: %s\n' "$release" "$backup"
