#!/usr/bin/env bash
# Проверяет, что версия приложения в main поднята относительно последнего
# release-тега. Используется workflow релиза.
set -euo pipefail

GRADLE_FILE="app/build.gradle.kts"

die() {
  echo "::error::$*"
  exit 1
}

if [[ -n "${GITHUB_REF:-}" && "$GITHUB_REF" != "refs/heads/main" ]]; then
  die "Релиз можно запускать только из ветки main (сейчас: ${GITHUB_REF})."
fi

read_version() {
  local file="$1"
  local name code
  name=$(sed -nE 's/.*versionName[[:space:]]*=[[:space:]]*"([^"]+)".*/\1/p' "$file" | head -n1)
  code=$(sed -nE 's/.*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/p' "$file" | head -n1)
  printf '%s %s\n' "${name:-}" "${code:-}"
}

read -r VERSION_NAME VERSION_CODE <<< "$(read_version "$GRADLE_FILE")"

[[ -n "$VERSION_NAME" ]] || die "Не найден versionName в $GRADLE_FILE."
[[ -n "$VERSION_CODE" ]] || die "Не найден versionCode в $GRADLE_FILE."
[[ "$VERSION_NAME" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] \
  || die "versionName должен быть в формате X.Y.Z (сейчас: $VERSION_NAME)."

TAG="v$VERSION_NAME"
LATEST_TAG="$(git tag --list 'v[0-9]*' --sort=-v:refname | head -n1)"

# Тег мог остаться от неудачного запуска (например, релиз не создался из-за
# сбоя сети). Разрешаем переиспользовать его, только если он указывает ровно
# на текущий коммит; саму проверку «релиз уже существует» делает workflow.
REUSING_TAG=false
if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
  TAG_COMMIT="$(git rev-parse "refs/tags/$TAG^{commit}")"
  HEAD_COMMIT="$(git rev-parse HEAD)"
  if [[ "$TAG_COMMIT" != "$HEAD_COMMIT" ]]; then
    die "Тег $TAG уже существует на другом коммите."
  fi
  REUSING_TAG=true
  echo "Тег $TAG уже указывает на текущий коммит — он будет переиспользован."
fi

if [[ -n "$LATEST_TAG" && "$REUSING_TAG" == false ]]; then
  LATEST_VERSION="${LATEST_TAG#v}"
  HIGHEST="$(printf '%s\n%s\n' "$LATEST_VERSION" "$VERSION_NAME" | sort -V | tail -n1)"
  if [[ "$HIGHEST" == "$LATEST_VERSION" ]]; then
    die "Версия $VERSION_NAME не выше последнего релиза $LATEST_VERSION ($LATEST_TAG). Поднимите versionName, прежде чем выпускать релиз."
  fi

  PREV_FILE="$(mktemp)"
  if git show "$LATEST_TAG:$GRADLE_FILE" > "$PREV_FILE" 2>/dev/null; then
    read -r _ PREV_CODE <<< "$(read_version "$PREV_FILE")"
    if [[ -n "$PREV_CODE" ]] && (( VERSION_CODE <= PREV_CODE )); then
      die "versionCode $VERSION_CODE должен быть больше прошлого $PREV_CODE ($LATEST_TAG)."
    fi
  fi
  rm -f "$PREV_FILE"
elif [[ -z "$LATEST_TAG" ]]; then
  echo "Предыдущих release-тегов нет — это первый релиз."
fi

if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  {
    echo "version_name=$VERSION_NAME"
    echo "version_code=$VERSION_CODE"
    echo "tag=$TAG"
    echo "latest_tag=${LATEST_TAG:-}"
  } >> "$GITHUB_OUTPUT"
fi

echo "Версия: $VERSION_NAME ($VERSION_CODE), тег: $TAG"