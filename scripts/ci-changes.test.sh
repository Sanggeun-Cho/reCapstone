#!/usr/bin/env bash
# scripts/ci-changes.sh 의 판별 규칙 테스트 (#68). 순수 bash, 외부 도구 없음.
# 사용: bash scripts/ci-changes.test.sh   (하나라도 실패하면 종료 코드 1)
set -uo pipefail

SCRIPT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/ci-changes.sh"
failed=0
passed=0

# check <ID> <이벤트> <기대 backend> <기대 frontend> [바뀐 파일...]
# 파일 목록은 표준 입력으로 한 줄에 하나씩 넘긴다. 파일이 없으면 빈 입력이다.
check() {
  local id="$1" event="$2" want_backend="$3" want_frontend="$4"
  shift 4
  local actual want
  if [ "$#" -eq 0 ]; then
    actual="$(bash "$SCRIPT" "$event" < /dev/null 2>&1)"
  else
    actual="$(printf '%s\n' "$@" | bash "$SCRIPT" "$event" 2>&1)"
  fi
  want="$(printf 'backend=%s\nfrontend=%s' "$want_backend" "$want_frontend")"
  if [ "$actual" = "$want" ]; then
    passed=$((passed + 1))
    echo "통과: ${id}"
  else
    failed=$((failed + 1))
    echo "실패: ${id}"
    echo "  기대: $(echo "$want" | tr '\n' ' ')"
    echo "  실제: $(echo "$actual" | tr '\n' ' ')"
  fi
}

# CIP-01: 프론트 파일만 바뀌면 백엔드는 건너뛰고 프론트만 돈다
check CIP-01 pull_request false true 'frontend/src/a.tsx'
# CIP-02: 백엔드 코드만 바뀌면 프론트는 건너뛴다
check CIP-02 pull_request true false 'src/main/java/A.java'
# CIP-03: OpenAPI 스냅샷이 바뀌면 둘 다 돈다(프론트 생성 타입과 맞아야 한다)
check CIP-03 pull_request true true 'docs/openapi.json'
# CIP-04: 프론트 밖 파일이 하나라도 섞이면 백엔드도 돈다
check CIP-04 pull_request true true 'frontend/x' '정책.md'
# CIP-05: 워크플로 변경은 둘 다 돈다
check CIP-05 pull_request true true '.github/workflows/ci.yml'
# CIP-06: 판별 스크립트 변경은 둘 다 돈다
check CIP-06 pull_request true true 'scripts/ci-changes.sh'
# CIP-07: push 이벤트(dev 머지 뒤)는 파일 목록과 무관하게 둘 다 돈다
check CIP-07 push true true 'frontend/src/a.tsx'
# CIP-08: 파일 목록이 비면(판별 실패) 안전 쪽으로 둘 다 돈다
check CIP-08 pull_request true true
# CIP-09: 프론트 밖 문서만 바뀌면 보수적으로 백엔드가 돈다, 프론트는 건너뛴다
check CIP-09 pull_request true false 'README.md'

echo "통과 ${passed}, 실패 ${failed}"
[ "$failed" -eq 0 ]
