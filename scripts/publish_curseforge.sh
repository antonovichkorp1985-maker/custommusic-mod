#!/usr/bin/env bash
# Локальная публикация релиза на CurseForge (запасной путь, пока GitHub Actions отключён на аккаунте).
#
# Использование:
#   export CF_API_TOKEN="<Core API токен автора CurseForge>"
#   export CF_PROJECT_ID="<числовой id проекта>"
#   export GH_TOKEN="<токен GitHub с доступом к приватному репо>"   # нужен для скачивания ассета
#   ./publish_curseforge.sh <owner>/<repo> <тег релиза>
#
# Пример:
#   ./publish_curseforge.sh antonovichkorp1985-maker/custommusic-mod v1.0.3
#
# Файл появляется на CurseForge со статусом pending moderation (модерацию API не обходит).
set -euo pipefail

REPO="${1:?нужен owner/repo}"
TAG="${2:?нужен тег релиза}"
: "${CF_API_TOKEN:?не задан CF_API_TOKEN}"
: "${CF_PROJECT_ID:?не задан CF_PROJECT_ID}"
: "${GH_TOKEN:?не задан GH_TOKEN}"

case "$TAG" in
  *-forge-1.20.1*) MC="1.20.1"; LOADER="Forge"; JAVA="Java 17" ;;
  *-forge-1.19.2*) MC="1.19.2"; LOADER="Forge"; JAVA="Java 17" ;;
  *)               MC="1.21.1"; LOADER="NeoForge"; JAVA="Java 21" ;;
esac
echo "MC=$MC LOADER=$LOADER JAVA=$JAVA"

work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
cd "$work"

# changelog и ассеты из релиза
curl -sfL -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/$REPO/releases/tags/$TAG" > release.json
python3 - <<'PY'
import json
d = json.load(open('release.json'))
open('changelog.md','w').write(d.get('body') or '')
for a in d['assets']:
    print(a['name'], a['url'], sep='\t')
PY > assets.tsv
mkdir -p assets
while IFS=$'\t' read -r name url; do
  curl -sfL -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/octet-stream" "$url" -o "assets/$name"
done < assets.tsv

# числовые id версии игры / лоадера / Java из CurseForge Core API
VERSIONS=$(curl -sf -H "x-api-token: $CF_API_TOKEN" "https://api.curseforge.com/v1/games/1/versions")
mc_id=$(echo "$VERSIONS" | jq -r --arg v "$MC" '.data[] | select(.name==$v and .type==1) | .id' | head -1)
loader_id=$(echo "$VERSIONS" | jq -r --arg l "$LOADER" '.data[] | select(.name==$l and .type==6) | .id' | head -1)
java_id=$(echo "$VERSIONS" | jq -r --arg j "$JAVA" '.data[] | select(.name==$j) | .id' | head -1)
[ -n "$mc_id" ] && [ -n "$loader_id" ] || { echo "не удалось определить id версии/лоадера"; exit 1; }
GV="[$mc_id, $loader_id$( [ -n "$java_id" ] && echo ", $java_id" )]"
echo "gameVersions=$GV"

for f in assets/*.jar; do
  name=$(basename "$f")
  jq -n --argjson pid "$CF_PROJECT_ID" --arg dn "$name" --arg cl "$(cat changelog.md)" --argjson gv "$GV" \
    '{changelog:$cl, changelogType:"markdown", displayName:$dn, gameVersions:$gv, releaseType:"release", projectId:$pid}' > metadata.json
  resp=$(curl -s -w '\n%{http_code}' -H "x-api-token: $CF_API_TOKEN" \
    -F "metadata=@metadata.json;type=application/json" \
    -F "file=@$f;type=application/java-archive" \
    "https://api.curseforge.com/v1/games/1/files")
  code=$(echo "$resp" | tail -1); body=$(echo "$resp" | head -n -1)
  echo "HTTP $code: $body"
  [ "$code" = "200" ] || { echo "CurseForge отклонил $name"; exit 1; }
  echo "OK: $name загружен (pending moderation)"
done
