#!/bin/bash
set -euo pipefail

export PATH="$HOME/.local/bin:/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
export TZ=Asia/Seoul

# Inherited Git overrides must not redirect writes into the source repository.
for variable in "${!GIT_@}"; do
    unset "$variable"
done
export GIT_TERMINAL_PROMPT=0

fail() {
    printf '%s\n' "$1" >&2
    exit 1
}

dry_run=false
if [[ "${1:-}" == --dry-run ]]; then
    dry_run=true
    shift
fi
[[ $# == 1 && "$1" != -* ]] || fail 'Usage: publish.sh [--dry-run] DIR'
repo_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
output_dir=$1
[[ -f "$output_dir/dashboard.png" && -f "$output_dir/dashboard-kindle.png" && -f "$output_dir/meta.json" ]] ||
    fail 'Publish failed: dashboard.png, dashboard-kindle.png and meta.json are required'

origin_url=$(git -C "$repo_root" config --get remote.origin.url 2>/dev/null) ||
    fail 'Publish failed: origin is not configured'
author_name=$(git -C "$repo_root" config --get user.name 2>/dev/null) ||
    fail 'Publish failed: configure Git user.name in the source repository'
author_email=$(git -C "$repo_root" config --get user.email 2>/dev/null) ||
    fail 'Publish failed: configure Git user.email in the source repository'
[[ -n "$origin_url" && -n "$author_name" && -n "$author_email" ]] ||
    fail 'Publish failed: origin and Git identity must not be empty'

temporary=$(mktemp -d "${TMPDIR:-/tmp}/eink-morning-publish.XXXXXX")
trap 'rm -rf -- "$temporary"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

git -C "$temporary" init --quiet --template= >/dev/null 2>&1 ||
    fail 'Publish failed: could not initialize temporary repository'
cp "$output_dir/dashboard.png" "$output_dir/dashboard-kindle.png" "$output_dir/meta.json" "$temporary/"
cat > "$temporary/index.html" <<'HTML'
<!doctype html>
<html lang="ko">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>아침 대시보드</title>
<style>body{margin:0;text-align:center;background:white}img{max-width:100%;height:auto}</style>
<img src="dashboard.png" alt="오늘의 날씨와 뉴스">
</html>
HTML
touch "$temporary/.nojekyll"
git -C "$temporary" -c core.hooksPath=/dev/null add --force -- \
    dashboard.png dashboard-kindle.png meta.json index.html .nojekyll >/dev/null 2>&1 ||
    fail 'Publish failed: could not stage dashboard'
GIT_AUTHOR_NAME="$author_name" GIT_COMMITTER_NAME="$author_name" \
GIT_AUTHOR_EMAIL="$author_email" GIT_COMMITTER_EMAIL="$author_email" \
    git -C "$temporary" -c core.hooksPath=/dev/null -c commit.gpgsign=false \
    commit --quiet -m "dashboard $(date '+%F %H:%M')" >/dev/null 2>&1 ||
    fail 'Publish failed: could not commit dashboard'

if "$dry_run"; then
    git -C "$temporary" ls-tree HEAD
else
    # Git errors can contain a credential-bearing URL, so report only a safe message.
    git -C "$temporary" -c core.hooksPath=/dev/null \
        push --quiet --force "$origin_url" HEAD:refs/heads/gh-pages \
        >/dev/null 2>&1 || fail 'Publish failed: could not push gh-pages'
    printf '%s\n' 'Published gh-pages'
fi
