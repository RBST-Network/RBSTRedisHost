# RedisHostVelocity 1.1.18

- Preserve byte-exact Lua resources on Windows and Linux. The audited
  zAuctionHouse RENEW SHA-1 remains `873fd5a2fd83ad10a29e271073f7ba8287bed9fe`.
  The original LF source is correct; CRLF checkout conversion changes the digest.
  A packaged CRLF resource is accepted only if removing CR bytes adjacent to LF
  produces the exact audited digest. The client-side allowlist remains exact.
- Validate bundled auction, clans, quests, RegionSync and embedded ownership
  scripts before readiness; `/redishost status` now shows their health. An
  invalid auction script disables the three related locking operations, not
  unrelated handlers. Correctly framed commands receive RESP errors.
- If replay requires a known disabled script, startup stops before the AOF
  writer opens. It does not skip that write, replace the AOF, or fall back
  to an older snapshot. Correct and verify the JAR before retrying.
- Existing AOF and snapshot formats, defaults, backup paths and data directory
  remain unchanged. Keep AOF enabled and use a staging copy for acceptance.

Run `bash test-release-118.sh` on JDK 21. The suite covers canonical, CRLF and
invalid fixtures, ownership, RegionSync, quest credits, AuctionHouse locks,
basic sync-client Redis operations and AOF compatibility. This is not a live
HuskSync, Minecraft, or provider-network test.
