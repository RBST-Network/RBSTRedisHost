# RedisHostVelocity 1.1.19

- `redishost stop` drains active Redis commands, checkpoints the live snapshot and enabled AOF, and closes Redis clients and the listener without stopping Velocity. An unsuccessful checkpoint is not reported as a stop.
- `redishost start` opens a fresh datastore from disk. With AOF enabled it requires a non-empty AOF file and rejects malformed records or playback command errors without falling back to the snapshot. With AOF disabled it requires a readable snapshot. No manual start accepts clients before recovery completes.
- Both commands require `redishost.admin` and run disk work off the Velocity command thread. `redishost reload` remains configuration-only. Velocity boot continues to start RedisHost automatically using the existing boot policy.

For a restore, pause dependent activity and take a separate backup first. Run `redishost stop` and wait for success, preserve the checkpoint, and only then replace the persistence files as a pair. Run `redishost start`, check the intended data, then verify a staff save and relog. Do not reboot Velocity during the file swap or run two authoritative instances. To roll back, repeat the stop-and-swap procedure with the preserved files. These commands do not change network routing.
