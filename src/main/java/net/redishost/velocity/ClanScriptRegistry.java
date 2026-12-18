package net.redishost.velocity;

import java.util.List;

/** Verified, exact allowlist for the Clan compatibility handlers. */
final class ClanScriptRegistry {
    enum Kind { PROBE, SNAPSHOT, CHAT, MUTATE }
    private static final ScriptResources<Kind> SCRIPTS = new ScriptResources<>("clan-scripts", List.of(
        new ScriptResources.Spec<>(Kind.PROBE, "probe.lua", "2af5982cecebd66d2c293d553b95c472618786d1"),
        new ScriptResources.Spec<>(Kind.SNAPSHOT, "clan_snapshot_staging.lua", "929fb175734bc99ba7097c1537ecf11bd9aa9339"),
        new ScriptResources.Spec<>(Kind.CHAT, "clan_chat_roster_staging.lua", "2f0118a26c572e77a1be6cd3715435cccb6ce1e9"),
        new ScriptResources.Spec<>(Kind.MUTATE, "clan_join_staging.lua", "656dee6284bf8f787e64db81d0c85dc8f045187b")
    ), false);

    static ScriptResources<Kind> resources() { return SCRIPTS; }
    static Kind identify(byte[] source) { return resources().identify(source); }
    private ClanScriptRegistry() {}
}
