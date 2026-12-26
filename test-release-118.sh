#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
classes="$work/classes"
mkdir -p "$classes"
if command -v javac >/dev/null 2>&1; then
  compiler=(javac --release 21)
else
  compiler=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
mapfile -t source_files < <(find src/main/java src/test/java -name '*.java' ! -name RedisHostPlugin.java)
"${compiler[@]}" -encoding UTF-8 -d "$classes" "${source_files[@]}"
cp -r src/main/resources/*-scripts "$classes/"
classpath() {
  if command -v cygpath >/dev/null 2>&1; then cygpath -wp "$1"; else printf '%s' "$1"; fi
}
core_cp=$(classpath "$classes")
specs=(
  net.redishost.velocity.AuctionScriptIntegrationTest
  net.redishost.velocity.AuctionScriptTcpTest
  net.redishost.velocity.ClanScriptIntegrationTest
  net.robblestone.rbstsync.ClanR9TcpTest
  net.redishost.velocity.ProxyScriptIntegrationTest
  net.redishost.velocity.QuestScriptIntegrationTest
  net.robblestone.rbstsync.RegionSync128ExactScriptsTest
  net.redishost.velocity.RegionSync128IntegrationTest
  net.redishost.velocity.PotIntegrationTest
  net.redishost.velocity.DiscordClaimIntegrationTest
  net.redishost.velocity.RedisLifecycleTcpTest
)
for spec in "${specs[@]}"; do
  java -cp "$core_cp" "$spec"
done
java -cp "$core_cp" net.redishost.velocity.Release118TcpTest canonical
for mode in crlf corrupt; do
  overlay="$work/$mode"
  mkdir -p "$overlay/auction-scripts"
  file=zauctionhouse-renew.lua
  if [ "$mode" = crlf ]; then
    sed 's/$/\r/' "src/main/resources/auction-scripts/$file" > "$overlay/auction-scripts/$file"
  else
    printf '%s\n' 'altered test fixture' > "$overlay/auction-scripts/$file"
  fi
  java -cp "$(classpath "$overlay:$classes")" net.redishost.velocity.Release118TcpTest "$mode"
done
