package net.redishost.velocity;

/** Exact scripts from RBSTRedisServer RedisBridge. No general Lua interpreter. */
final class ProxyScriptRegistry {
    enum Kind { CLAIM, REFRESH, RELEASE, CONSUME_PENDING }
    static final String CLAIM = "local old=redis.call('GET',KEYS[1]); redis.call('SETEX',KEYS[1],ARGV[1],ARGV[2]); return old";
    static final String REFRESH = "local old=redis.call('GET',KEYS[1]); if not old or string.sub(old,1,string.len(ARGV[3])+1)==ARGV[3]..'|' then return redis.call('SETEX',KEYS[1],ARGV[1],ARGV[2]) end; return 0";
    static final String RELEASE = "local old=redis.call('GET',KEYS[1]); if old and string.sub(old,1,string.len(ARGV[1])+1)==ARGV[1]..'|' then return redis.call('DEL',KEYS[1]) end; return 0";
    static final String CONSUME_PENDING = "local v=redis.call('GET',KEYS[1]); if v then redis.call('DEL',KEYS[1]) end; return v";

    private static final java.util.Map<String, String> DISABLED = validate();

    private static java.util.Map<String, String> validate() {
        java.util.Map<String, String> disabled = new java.util.HashMap<>();
        verify(disabled, "CLAIM", CLAIM, "59a617bfd77c1ca313afbe0ff4f1ed8f2c06028a");
        verify(disabled, "REFRESH", REFRESH, "cc9905295dfedbe26376e700964f20bfa827c8fb");
        verify(disabled, "RELEASE", RELEASE, "0574c239581dfef3bda51d9ed04155fdadfac2e2");
        verify(disabled, "CONSUME_PENDING", CONSUME_PENDING, "2ae8cae4727b6cfa1b0c05fd7a4c744fac8390a3");
        return java.util.Map.copyOf(disabled);
    }

    private static void verify(java.util.Map<String, String> disabled, String name, String script, String expected) {
        String actual = ScriptResources.sha1(script.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!actual.equals(expected)) {
            disabled.put(expected, "ownership " + name);
            disabled.put(actual, "ownership " + name);
        }
    }

    static String disabledReason(String sha) { return DISABLED.get(sha); }
    static java.util.List<String> validationProblems() {
        return DISABLED.values().stream().distinct().sorted().toList();
    }

    static Kind identify(String script) {
        if (!DISABLED.isEmpty() && disabledReason(ScriptResources.sha1(script.getBytes(java.nio.charset.StandardCharsets.UTF_8))) != null)
            return null;
        return switch (script) {
            case CLAIM -> Kind.CLAIM;
            case REFRESH -> Kind.REFRESH;
            case RELEASE -> Kind.RELEASE;
            case CONSUME_PENDING -> Kind.CONSUME_PENDING;
            default -> null;
        };
    }
}
