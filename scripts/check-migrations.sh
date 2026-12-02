#!/usr/bin/env bash
# 마이그레이션 보호 (#24). 기준 브랜치에 이미 있는 Flyway 버전 마이그레이션(V*.sql)은 고치거나 지우거나 이름을 바꿀 수 없다.
# 새 파일만 추가할 수 있고, 새 버전 번호는 기준 브랜치의 최대 번호보다 커야 한다.
#
# 사용: scripts/check-migrations.sh [기준 ref]   (기본값 origin/dev)
# 기준 ref와 HEAD의 히스토리가 있어야 한다(CI는 checkout fetch-depth: 0).
set -euo pipefail

BASE="${1:-origin/dev}"
DIR="src/main/resources/db/migration"
failed=0

fail() {
  local file="$1" msg="$2"
  failed=1
  if [ -n "${GITHUB_ACTIONS:-}" ]; then
    echo "::error file=${file}::${msg}"
  else
    echo "실패: ${file}: ${msg}"
  fi
}

# Flyway 버전: V<버전>__설명.sql 에서 <버전>. 1_1 은 1.1 과 같다
version_of() {
  basename "$1" | sed -nE 's/^V([0-9]+([._][0-9]+)*)__.*\.sql$/\1/p' | tr '_' '.'
}

# 1) 기준 브랜치에 있던 V*.sql이 바뀌었는가 (세 점 비교: 갈라진 지점부터 HEAD까지)
while IFS=$'\t' read -r status old new; do
  [ -z "${status:-}" ] && continue
  case "$status" in
    A) ;;
    *)
      if [[ "$(basename "$old")" == V*.sql ]]; then
        case "$status" in
          M) fail "$old" "이미 들어간 마이그레이션을 고쳤습니다. 되돌리고, 바꿀 내용은 새 V 파일로 추가하세요." ;;
          D) fail "$old" "이미 들어간 마이그레이션을 지웠습니다. 되돌리고, 바꿀 내용은 새 V 파일로 추가하세요." ;;
          R*) fail "$old" "이미 들어간 마이그레이션의 이름을 바꿨습니다(${new:-?}). 되돌리세요." ;;
          *) fail "$old" "이미 들어간 마이그레이션이 바뀌었습니다(상태 ${status}). 되돌리세요." ;;
        esac
      fi
      ;;
  esac
done < <(git diff --name-status --find-renames "${BASE}...HEAD" -- "$DIR")

# 2) 새 V 파일의 번호가 기준 브랜치의 최대 번호보다 큰가
base_max=""
while read -r f; do
  v="$(version_of "$f")"
  [ -z "$v" ] && continue
  if [ -z "$base_max" ] || [ "$(printf '%s\n%s\n' "$base_max" "$v" | sort -V | tail -1)" = "$v" ]; then
    base_max="$v"
  fi
done < <(git ls-tree --name-only "${BASE}" "$DIR/")

while read -r f; do
  [ -z "$f" ] && continue
  [[ "$(basename "$f")" == V*.sql ]] || continue
  v="$(version_of "$f")"
  if [ -z "$v" ]; then
    fail "$f" "파일 이름이 Flyway 형식(V<번호>__<설명>.sql)이 아닙니다."
    continue
  fi
  if [ -n "$base_max" ] && { [ "$v" = "$base_max" ] || [ "$(printf '%s\n%s\n' "$base_max" "$v" | sort -V | tail -1)" != "$v" ]; }; then
    fail "$f" "새 마이그레이션 번호 V${v} 가 ${BASE}의 최대 번호 V${base_max} 보다 크지 않습니다. ${BASE}를 반영하고 번호를 올리세요."
  fi
done < <(git diff --name-only --diff-filter=A "${BASE}...HEAD" -- "$DIR")

if [ "$failed" -ne 0 ]; then
  exit 1
fi
echo "마이그레이션 보호 통과 (기준 ${BASE}, 기준 최대 버전 V${base_max:-없음})"
