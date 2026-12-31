#!/usr/bin/env bash
set -euo pipefail

schema=git.schema
migrations=storage/db/migration

fail() {
  printf 'Schema checkout verification failed: %s\n' "$1" >&2
  exit 1
}

gitlink=$(git ls-files --stage -- "$schema")
gitlink_pattern=$'^160000 ([[:xdigit:]]+) 0\tgit[.]schema$'
[[ "$gitlink" =~ $gitlink_pattern ]] || fail 'git.schema gitlink is missing or unmerged.'
pin=${BASH_REMATCH[1]}
[[ -e "$schema/.git" ]] || fail 'Initialize git.schema with git submodule update --init --checkout.'

# Git shell aliases can export the parent worktree's repository variables.
while IFS= read -r variable; do unset "$variable"; done < <(git rev-parse --local-env-vars)
revision=$(git -C "$schema" rev-parse --verify HEAD)
[[ "$revision" == "$pin" ]] || fail 'git.schema HEAD differs from the API repository gitlink.'

manifest=$(mktemp)
trap 'rm -f "$manifest"' EXIT
git -C "$schema" ls-tree -rz "$pin" -- "$migrations/" > "$manifest"

expected=0
while IFS=$'\t' read -r -d '' entry path; do
  [[ "$path" == *.sql ]] || continue
  filename=${path#"$migrations/"}
  read -r mode type blob <<< "$entry"
  [[ "$type" == blob && "$mode" == 100644 && "$filename" != */* ]] || fail "Unsupported migration tree entry: $filename"
  file="$schema/$path"
  [[ -f "$file" && ! -L "$file" && -s "$file" ]] || fail "Missing, empty or linked migration: $filename"
  actual_blob=$(git -C "$schema" hash-object --no-filters -- "$path")
  [[ "$actual_blob" == "$blob" ]] || fail "Migration differs from the pinned Git blob: $filename"
  expected=$((expected + 1))
done < "$manifest"

(( expected > 0 )) || fail 'The pinned commit contains no Flyway SQL.'
actual=$(find -L "$schema/$migrations" -name '*.sql' -print0 | tr -cd '\000' | wc -c)
(( actual == expected )) || fail 'Unexpected SQL exists under git.schema/storage/db/migration.'

printf 'Schema checkout verified (%s SQL files).\n' "$expected"
