package net.redishost.velocity;

import java.util.List;

/** Verified, exact allowlist for the Quest compatibility handlers. */
final class QuestScriptRegistry {
    enum Kind { CLAN_CREDIT, CURRENCY_CREDIT, PLAYER_SNAPSHOT, PLAYER_SNAPSHOT_128 }
    private static final ScriptResources<Kind> SCRIPTS = new ScriptResources<>("quest-scripts", List.of(
        new ScriptResources.Spec<>(Kind.CLAN_CREDIT, "clan_credit.lua", "57244e48f76421ee4dab92e40fb51e8ff9fb8d8d"),
        new ScriptResources.Spec<>(Kind.CURRENCY_CREDIT, "currency_credit.lua", "d2f553bff7d4f427549dabcdb2b6ae6980f0bbfe"),
        new ScriptResources.Spec<>(Kind.PLAYER_SNAPSHOT, "player_snapshot.lua", "25f7522b781b55cb3021c89def3367ca8185e27b"),
        new ScriptResources.Spec<>(Kind.PLAYER_SNAPSHOT_128, "player_snapshot_128.lua", "72aa27c37be87e22ede0da5ce91da7aa40d43a03")
    ), false);

    static ScriptResources<Kind> resources() { return SCRIPTS; }
    static Kind identify(byte[] source) { return resources().identify(source); }
    private QuestScriptRegistry() {}
}
