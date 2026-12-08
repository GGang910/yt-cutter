#!/usr/bin/env bash
# 오래된 릴리스 정리: PC(v1.2.3)·안드로이드(android-v1.2.3) 각각 가장 최신 하나만 남기고,
# 자동 테스트용(ci-test)은 지움. 태그도 같이 지움
set -euo pipefail

tags=$(gh release list --limit 200 --json tagName --jq '.[].tagName')

latest_pc=$(printf '%s\n' "$tags" | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sort -V | tail -n 1 || true)
latest_android=$(printf '%s\n' "$tags" | grep -E '^android-v[0-9]+\.[0-9]+\.[0-9]+$' \
  | sed 's/^android-//' | sort -V | tail -n 1 | sed 's/^/android-/' || true)
echo "keep: ${latest_pc:-(none)} ${latest_android:-(none)}"

for t in $tags; do
  if [ "$t" = "$latest_pc" ] || [ "$t" = "$latest_android" ]; then
    continue
  fi
  if [[ "$t" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || [[ "$t" =~ ^android-v[0-9]+\.[0-9]+\.[0-9]+$ ]] || [ "$t" = "ci-test" ]; then
    echo "delete: $t"
    gh release delete "$t" --cleanup-tag --yes || echo "failed to delete $t"
  fi
done
