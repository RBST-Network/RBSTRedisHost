# RedisHostVelocity

RedisHostVelocity runs a Redis-compatible TCP service inside a Velocity proxy. It supports the Redis commands used by RBST integrations, including binary-safe storage, expiration, Pub/Sub, and specific registered Lua compatibility handlers. It is not a general Redis server or Lua interpreter.

## Build and test

Build with JDK 21:

```sh
./gradlew clean build
bash test-release-118.sh
```

On Windows, use `gradlew.bat clean build` and run the test script in Git Bash. The JAR is written to `build/libs/`. The test script runs the standalone datastore, socket, and persistence suites.

Build and runtime Java requirements are separate: the plugin targets Java 21; Velocity 4.3.0 requires Java 25. RedisHostVelocity 1.1.19 was smoke-tested on Velocity 4.3.0 build 44 with Java 25, including a write and read after restarting the proxy.

## Configure and run

1. Put the JAR in Velocity's `plugins/` directory. Start the proxy once to generate `plugins/redishost/config.yml`.
2. Set the listener address and port for your hosting setup, require a unique password, and restrict network access to trusted clients. Enable the IP allowlist using the source addresses RedisHost actually sees. See the [example config](config-stable-example.yml).
3. Restart in staging and point the Redis clients at the reachable host and port. Verify connection, writes, and persistence before changing production clients.

## Operations

Commands use the `redishost.admin` permission:

| Command | Purpose |
| --- | --- |
| `redishost status` | Show listener, recovery, and persistence status |
| `redishost backup` | Create a consistent, separate backup |
| `redishost save` | Checkpoint the active data; do not use on files being restored |
| `redishost reload` | Reload supported config values only |
| `redishost stop` / `redishost start` | Checkpoint and stop the listener, or bring it back from disk |
| `redishost velenorcheck` | Check the Redis primitives used by bounty and community features |

Keep the existing config and persistence directory when updating an installation. Back up the JAR, config, and data first, and test the new build against a copy. RedisHost reads its AOF and snapshots in its own persistence formats; do not assume files can be copied into Redis Open Source.

See the [1.1.19 release notes](RELEASE-1.1.19.md) for restore and rollback steps, and the [1.1.18 release notes](RELEASE-1.1.18.md) for startup validation and command-error handling.
