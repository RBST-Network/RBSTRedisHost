# Diamond Survival coinflip pot

## Rollout

1. Build RedisHostVelocity 1.1.20 and RBSTRegionSync 1.2.17 in their respective repositories with JDK 21 and `bash ./gradlew clean build`. Run `bash test-release-118.sh` on the host project. Use the JARs under `build/libs`.
2. During maintenance, stop Diamond Survival backends, back up the RedisHost data and update the Velocity host first. Keep the same database, namespace and credentials. A standard Redis 7 server supports the embedded Lua directly. Older RedisHost builds cannot run these two scripts.
3. Install the RegionSync JAR and the matching RBST-Skripts files `Economy/coinflip.sk` and `Player/chat.sk` on each participating backend before starting them. Preserve all configs. Use a full restart.
4. Check Skript load logs. Run `/pot` in both regions. Both should show the same prize and opening countdown. Confirm that two $1M stakes pay $1.8M, a cancellation refunds the stake and Embers pay the full amount. The first $200K of tax is below the $10M floor, so the displayed prize stays at $10M.
5. Test on an isolated network first. Check private entry confirmation, a duplicate after region transfer, one payout and both winner broadcasts. Keep public traffic closed if the pot query fails.

## Rules and recovery

The shared clock starts on the first successful poll. Every 90 minutes a 60-second entry window opens. The prize is the larger of $10M and accumulated tax. Only a winning round creates the shortfall. Tax arriving during entry goes to the next draw. An empty draw returns the reserved tax to the fund. Typing POT enters once per UUID. The slash command only shows the prize and timing.

The winner receives a pending Money credit with ID `pot:<closing epoch second>`. RegionSync checks pending credits while online and on rejoin. Pending credits expire after seven days. Review the Redis payout record and Vault history before any manual repair, especially after an interrupted balance save.

RedisHost records resolved effects in its append-only log. Before reverting to an older host, stop backends, checkpoint and verify a compatible snapshot and rewritten log with no RBST_POT_COMMIT_V1 records. Keep an independent backup. Older builds cannot replay these records. Roll back the matching backend and Skript changes together.
