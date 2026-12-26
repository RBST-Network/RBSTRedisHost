package net.redishost.velocity;

import java.util.List;

/** Verified, exact allowlist for the RegionSync compatibility handlers. */
final class RegionSyncScriptRegistry {
    enum Kind { PREPARE, ABSOLUTE, DELTA, UNLOCK, SALE, CLAIM, STARTER, IMPORT_IP, OFFICIAL_CLAN, DISCORD, POT_SETTLE, POT_ROUND }
    private static final ScriptResources<Kind> SCRIPTS = new ScriptResources<>("regionsync-scripts", List.of(
        new ScriptResources.Spec<>(Kind.POT_SETTLE, "pot_settle.lua", "9c5c3b789b0070b89a9891782ca2b87ef5683793"),
        new ScriptResources.Spec<>(Kind.POT_ROUND, "pot_round.lua", "e05ba97f0e871cc14b20eea69e51f47a96837d32"),
        new ScriptResources.Spec<>(Kind.PREPARE, "prepare.lua", "0700f72797f87c402ac6c0a971e051d6c7af8734"),
        new ScriptResources.Spec<>(Kind.ABSOLUTE, "absolute.lua", "cf3c4426bc714048aced06d81a09bffbbbab1352"),
        new ScriptResources.Spec<>(Kind.DELTA, "delta.lua", "7413ec7bbfa1f3b1edbcea8bc98434c9c89f7a6c"),
        new ScriptResources.Spec<>(Kind.UNLOCK, "unlock.lua", "5c714dd8ed5b943a1f472132e06290c53ab22693"),
        new ScriptResources.Spec<>(Kind.SALE, "sale.lua", "5e1f653e2776b4a0fc77d938d82a44afbc032230"),
        new ScriptResources.Spec<>(Kind.CLAIM, "claim.lua", "2e13dcb8f6453089da56028b82a994df34c419be"),
        new ScriptResources.Spec<>(Kind.STARTER, "starter.lua", "93d7fe1ccc49c5b790c713823f4878b40aff2615"),
        new ScriptResources.Spec<>(Kind.IMPORT_IP, "import_ip.lua", "410bc6fb92055f1262625577f7130e3d21664a41"),
        new ScriptResources.Spec<>(Kind.OFFICIAL_CLAN, "official_clan.lua", "452327552525afd5d7c134ef8a688e85bc404dc3"),
        new ScriptResources.Spec<>(Kind.DISCORD, "discord.lua", "2b1c55605ba1439724c1cf1616e1e4b97a143d10")
    ), false);

    static ScriptResources<Kind> resources() { return SCRIPTS; }
    static Kind identify(byte[] source) { return resources().identify(source); }
    private RegionSyncScriptRegistry() {}
}
