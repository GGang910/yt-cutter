#!/usr/bin/env bash
# 자동 테스트 결과(빌드 로그·스크린샷 등)를 ci-test 프리릴리스에 올림
# 새 버전을 배포할 때 cleanup-releases.sh가 같이 지움
set -euo pipefail

if [ "$#" -eq 0 ]; then
  echo "no files"
  exit 0
fi

if ! gh release view ci-test > /dev/null 2>&1; then
  gh release create ci-test --prerelease --latest=false --target "$GITHUB_SHA" \
    --title "CI test" \
    --notes "자동 테스트 결과를 잠깐 올려 두는 곳이에요. 새 버전을 배포하면 자동으로 지워져요." \
    || true
fi

for f in "$@"; do
  [ -f "$f" ] || continue
  gh release upload ci-test "$f" --clobber || echo "upload failed: $f"
done
