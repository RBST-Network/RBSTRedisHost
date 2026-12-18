package net.redishost.velocity;

import java.util.List;

/** Verified, exact allowlist for the Auction compatibility handlers. */
final class AuctionScriptRegistry {
    enum Kind { LOCK, UNLOCK, RENEW }
    private static final ScriptResources<Kind> SCRIPTS = new ScriptResources<>("auction-scripts", List.of(
        new ScriptResources.Spec<>(Kind.LOCK, "zauctionhouse-lock.lua", "fadd12ac6eaf2e0730bdaa2c0df7b5433fe7c63b"),
        new ScriptResources.Spec<>(Kind.UNLOCK, "zauctionhouse-unlock.lua", "6cd100842f019b246d57045bf9d7bc55bc0cc597"),
        new ScriptResources.Spec<>(Kind.RENEW, "zauctionhouse-renew.lua", "873fd5a2fd83ad10a29e271073f7ba8287bed9fe")
    ), true);

    static ScriptResources<Kind> resources() { return SCRIPTS; }
    static Kind identify(byte[] source) { return resources().identify(source); }
    static byte[] sourceForSha(String sha) { return resources().sourceForSha(sha); }
    static String sha1(byte[] source) { return ScriptResources.sha1(source); }
    private AuctionScriptRegistry() {}
}
