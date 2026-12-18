package net.redishost.velocity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Verifies packaged bytes without relying on any individual script family. */
final class ScriptResources<K extends Enum<K>> {
    record Spec<K>(K kind, String file, String sha) {}
    private record Entry<K>(K kind, byte[] body) {}
    private final Map<String, Entry<K>> entries = new HashMap<>();
    private final List<String> problems = new ArrayList<>();
    private final List<String> repaired = new ArrayList<>();
    private final Map<String, String> disabled = new HashMap<>();

    ScriptResources(String directory, List<Spec<K>> specs, boolean atomicFamily) {
        for (Spec<K> spec : specs) {
            String path = directory + "/" + spec.file();
            try (InputStream resource = ScriptResources.class.getResourceAsStream("/" + path)) {
                if (resource == null) throw new IOException("resource missing");
                byte[] body = resource.readAllBytes();
                String actual = sha1(body);
                if (!actual.equals(spec.sha())) {
                    byte[] lf = toLf(body);
                    if (!sha1(lf).equals(spec.sha()))
                        throw new IOException("SHA-1 expected " + spec.sha() + ", got " + actual);
                    body = lf;
                    repaired.add(path);
                }
                entries.put(spec.sha(), new Entry<>(spec.kind(), body));
            } catch (IOException | RuntimeException e) {
                problems.add(path + ": " + e.getMessage());
                disabled.put(spec.sha(), path);
            }
        }
        // Lock, unlock and renew are a single safety contract.
        if (atomicFamily && !problems.isEmpty()) {
            entries.clear();
            for (Spec<K> spec : specs) disabled.put(spec.sha(), directory + "/" + spec.file());
        }
    }

    List<String> problems() { return List.copyOf(problems); }
    List<String> repaired() { return List.copyOf(repaired); }
    String disabledReason(String sha) { return disabled.get(sha); }

    K identify(byte[] bytes) {
        return identify(sha1(bytes), bytes);
    }

    K identify(String sha, byte[] bytes) {
        Entry<K> entry = entries.get(sha);
        return entry != null && Arrays.equals(entry.body(), bytes) ? entry.kind() : null;
    }

    byte[] sourceForSha(String sha) {
        Entry<K> entry = entries.get(sha);
        return entry == null ? null : entry.body().clone();
    }

    static String sha1(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 unavailable", e);
        }
    }

    private static byte[] toLf(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] != '\r' || i + 1 == bytes.length || bytes[i + 1] != '\n') out.write(bytes[i]);
        }
        return out.toByteArray();
    }
}
