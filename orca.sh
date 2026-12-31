#!/usr/bin/env bash
set -euo pipefail

# Orca 작업 트리 준비. 빌드와 테스트는 실행하지 않는다.
cd "${ORCA_WORKTREE_PATH:-$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)}"

echo "[orca] setup: $(pwd)"

if ! git submodule status -- git.schema >/dev/null 2>&1; then
  echo "[orca] git.schema 서브모듈 포인터가 없습니다." >&2
  exit 1
fi

git submodule update --init --checkout --recursive
bash ./scripts/verify_schema_checkout.sh
