#!/usr/bin/env bash
# Проверяет, что версия приложения поднята относительно последнего release-тега.
# С --detect не падает, если релиз не нужен, а пишет should_release=false.
set -euo pipefail

GRADLE_FILE="app/build.gradle.kts"
DETECT=false

for arg in "$@"; do
  case "$arg" in
    --detect) DETECT=true ;;
    *) echo "::error::Неизвестный аргумент: $arg"; exit 2 ;;
  esac
done

die() {
  echo "::error::$*"
  exit 1
}

# Релиз только из main. Для workflow_run ветка лежит в head_branch события.
if [[ "${GITHUB_EVENT_NAME:-}" == "workflow_run" ]]; then
  if [[ -n "${WORKFLOW_RUN_HEAD_BRANCH:-}" && "$WORKFLOW_RUN_HEAD_BRANCH" != "main" ]]; then
    die "Релиз можно запускать только из ветки main (сейчас: ${WORKFLOW_RUN_HEAD_BRANCH})."
  fi
elif [[ -n "${GITHUB_REF:-}" && "$GITHUB_REF" != "refs/heads/main" ]]; then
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

release_exists() {
  command -v gh >/dev/null 2>&1 || return 1
  if [[ -n "${GITHUB_REPOSITORY:-}" ]]; then
    gh release view "$1" --repo "$GITHUB_REPOSITORY" >/dev/null 2>&1
  else
    gh release view "$1" >/dev/null 2>&1
  fi
}

emit() {
  local should_release="$1"
  if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
    {
      echo "should_release=$should_release"
      echo "version_name=$VERSION_NAME"
      echo "version_code=$VERSION_CODE"
      echo "tag=$TAG"
      echo "latest_tag=${LATEST_TAG:-}"
    } >> "$GITHUB_OUTPUT"
  fi
  echo "Версия: $VERSION_NAME ($VERSION_CODE), тег: $TAG, релиз: $should_release"
}

skip_release() {
  local reason="$1"
  if [[ "$DETECT" == true ]]; then
    echo "$reason — релиз не нужен."
    emit false
    exit 0
  fi
  die "$reason."
}

if release_exists "$TAG"; then
  skip_release "Релиз $TAG уже существует"
fi

# Тег мог остаться от неудачного запуска: разрешаем переиспользовать его,
# только если он указывает ровно на текущий коммит и не старше последнего.
REUSING_TAG=false
if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
  TAG_COMMIT="$(git rev-parse "refs/tags/$TAG^{commit}")"
  HEAD_COMMIT="$(git rev-parse HEAD)"
  if [[ "$TAG_COMMIT" != "$HEAD_COMMIT" ]]; then
    skip_release "Тег $TAG уже существует на другом коммите"
  fi
  REUSING_TAG=true
  echo "Тег $TAG уже указывает на текущий коммит — он будет переиспользован."
fi

if [[ -n "$LATEST_TAG" ]]; then
  LATEST_VERSION="${LATEST_TAG#v}"
  HIGHEST="$(printf '%s\n%s\n' "$LATEST_VERSION" "$VERSION_NAME" | sort -V | tail -n1)"
  if [[ "$HIGHEST" == "$LATEST_VERSION" ]]; then
    # Равенство допустимо только при повторном запуске того же релиза.
    if [[ "$REUSING_TAG" == true && "$TAG" == "$LATEST_TAG" ]]; then
      :
    else
      skip_release "Версия $VERSION_NAME не выше последнего релиза $LATEST_VERSION ($LATEST_TAG)"
    fi
  fi

  if [[ "$REUSING_TAG" == false ]]; then
    PREV_FILE="$(mktemp)"
    if git show "$LATEST_TAG:$GRADLE_FILE" > "$PREV_FILE" 2>/dev/null; then
      read -r _ PREV_CODE <<< "$(read_version "$PREV_FILE")"
      if [[ -n "$PREV_CODE" ]] && (( VERSION_CODE <= PREV_CODE )); then
        skip_release "versionCode $VERSION_CODE должен быть больше прошлого $PREV_CODE ($LATEST_TAG)"
      fi
    fi
    rm -f "$PREV_FILE"
  fi
else
  echo "Предыдущих release-тегов нет — это первый релиз."
fi

emit true