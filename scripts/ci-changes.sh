#!/usr/bin/env bash
# CI 경로별 실행 판별 (#68). 바뀐 파일 목록을 보고 백엔드 잡과 프론트 잡이 돌아야 하는지 정한다.
#
# 사용: <바뀐 파일 목록, 한 줄에 하나> | scripts/ci-changes.sh <이벤트 이름>
# 출력: 표준 출력에 정확히 두 줄 (GITHUB_OUTPUT 형식). 경고도 표준 출력·오류로 내지 않는다.
#   backend=true|false
#   frontend=true|false
#
# 규칙: 판별이 애매하면 모두 돈다(안전 쪽).
#   - pull_request가 아니면(push 등) 모두 돈다.
#   - 파일 목록이 비어 있으면(판별 실패) 모두 돈다.
#   - 백엔드: frontend/ 밖 파일이 하나라도 있으면 돈다.
#   - 프론트: frontend/**, docs/openapi.json, .github/workflows/**, scripts/ci-changes.sh 가 있으면 돈다.
set -uo pipefail

event="${1:-}"
backend=false
frontend=false
seen=false

if [ "$event" != "pull_request" ]; then
  backend=true
  frontend=true
else
  while IFS= read -r file || [ -n "$file" ]; do
    file="${file%$'\r'}"
    [ -n "$file" ] || continue
    seen=true
    case "$file" in
      frontend/*)
        frontend=true
        ;;
      docs/openapi.json | .github/workflows/* | scripts/ci-changes.sh)
        backend=true
        frontend=true
        ;;
      *)
        backend=true
        ;;
    esac
  done

  # 읽은 파일이 하나도 없으면 판별에 실패한 것으로 보고 모두 돈다
  if [ "$seen" = false ]; then
    backend=true
    frontend=true
  fi
fi

echo "backend=${backend}"
echo "frontend=${frontend}"
