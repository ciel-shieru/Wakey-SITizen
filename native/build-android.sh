#!/usr/bin/env bash
set -euo pipefail
output="$1"
mobile_version="$2"
work="$3"
root="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$work/src" "$work/bin" "$(dirname "$output")"
cp "$root/go.mod" "$root/go.sum" "$work/src/"
cp -R "$root/tailcatbridge" "$work/src/"
export GOBIN="$work/bin"
export PATH="$GOBIN:$PATH"
go install "golang.org/x/mobile/cmd/gomobile@$mobile_version"
go install "golang.org/x/mobile/cmd/gobind@$mobile_version"
cd "$work/src"
go get "golang.org/x/mobile/bind@$mobile_version"
"$GOBIN/gomobile" bind -target=android -androidapi=35 -o "$output" ./tailcatbridge
