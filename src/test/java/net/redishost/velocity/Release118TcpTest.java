package net.redishost.velocity;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static net.redishost.velocity.AuctionScriptTcpTest.*;

public final class Release118TcpTest {
    private static final String LOCK = "fadd12ac6eaf2e0730bdaa2c0df7b5433fe7c63b";
    private static final String RENEW = "873fd5a2fd83ad10a29e271073f7ba8287bed9fe";
    private static final String PASSWORD = "local-regression-only";
    private static byte[] source(String name) throws IOException {
        return Files.readAllBytes(Path.of("src/main/resources", name));
    }
    private static void command(Socket s, BufferedInputStream in, String expected, String... args) throws IOException {
        send(s.getOutputStream(), args);
        eq(readReply(in), expected);
    }
    private static void lua(Socket s, BufferedInputStream in, byte[] bytes, String expected, String... args) throws IOException {
        byte[][] raw = new byte[args.length + 1][];
        raw[0] = ascii(args[0]);
        raw[1] = bytes;
        for (int i = 1; i < args.length; i++) raw[i + 1] = ascii(args[i]);
        send(s.getOutputStream(), raw);
        eq(readReply(in), expected);
    }
    public static void main(String[] args) throws Exception {
        String mode = args[0];
        boolean degraded = mode.equals("corrupt");
        Path dir = Files.createTempDirectory("redishost-118-");
        int port;
        try (ServerSocket s = new ServerSocket(0)) { port = s.getLocalPort(); }
        Files.writeString(dir.resolve("config.yml"), """
                redis:
                  bind-host: 127.0.0.1
                  port: %d
                  password: %s
                safety:
                  require-password: true
                persistence:
                  use-aof: true
                  appendfsync: always
                  snapshot-enabled: true
                recovery:
                  async-startup-load: false
                """.formatted(port, PASSWORD));
        byte[] lock = source("auction-scripts/zauctionhouse-lock.lua");
        byte[] renew = source("auction-scripts/zauctionhouse-renew.lua");
        RedisHostConfig config = RedisHostConfig.load(dir);
        byte[] originalConfig = Files.readAllBytes(dir.resolve("config.yml"));
        RedisServer server = new RedisServer(ClanScriptIntegrationTest.LOG, config, dir);
        server.start();
        if (!server.ready() || server.scriptValidationSummary().startsWith("degraded") != degraded)
            throw new AssertionError("wrong readiness/health");
        if (mode.equals("crlf") && !AuctionScriptRegistry.resources().repaired().contains("auction-scripts/zauctionhouse-renew.lua"))
            throw new AssertionError("CRLF restoration was not exercised");
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            command(socket, in, "+OK", "AUTH", PASSWORD);
            command(socket, in, "+OK", "SELECT", "3");
            send(socket.getOutputStream(), ascii("SCRIPT"), ascii("LOAD"), renew);
            eq(readReply(in), degraded ? "-ERR registered auction script unavailable" : "$40\r\n" + RENEW);
            if (degraded) {
                lua(socket, in, lock, "-ERR registered Lua script unavailable", "EVAL", "2", "a:lock", "a:item", "token", "60000", "1");
            } else {
                send(socket.getOutputStream(), ascii("SCRIPT"), ascii("LOAD"), lock);
                eq(readReply(in), "$40\r\n" + LOCK);
                command(socket, in, ":1", "EVALSHA", LOCK, "2", "a:lock", "a:item", "token", "60000", "1");
                command(socket, in, ":1", "EVALSHA", RENEW, "2", "a:lock", "a:item", "token", "60000");
            }
            command(socket, in, "+PONG", "PING");
            lua(socket, in, ascii(ProxyScriptRegistry.CLAIM), "$-1", "EVAL", "1", ProxyScriptIntegrationTest.KEY, "60", ProxyScriptIntegrationTest.NA);
            command(socket, in, "$" + ProxyScriptIntegrationTest.NA.length() + "\r\n" + ProxyScriptIntegrationTest.NA, "GET", ProxyScriptIntegrationTest.KEY);
            lua(socket, in, source("quest-scripts/player_snapshot.lua"), ":1", "EVAL", "1", "player:test",
                    "gold", "vault-balance", "gold", "10", "ts.gold", "100", "updated-at", "100");
            command(socket, in, "$2\r\n10", "HGET", "player:test", "gold");
            // Basic command and Pub/Sub contract used by sync clients; not a full HuskSync integration test.
            command(socket, in, "+OK", "SETEX", "husksync:test", "60", "state");
            command(socket, in, "$5\r\nstate", "GETDEL", "husksync:test");
            try (Socket sub = new Socket("127.0.0.1", port)) {
                sub.setSoTimeout(5000);
                BufferedInputStream subIn = new BufferedInputStream(sub.getInputStream());
                command(sub, subIn, "+OK", "AUTH", PASSWORD);
                command(sub, subIn, "*3", "SUBSCRIBE", "husksync:test");
                eq(readReply(subIn), "$9\r\nsubscribe");
                eq(readReply(subIn), "$13\r\nhusksync:test");
                eq(readReply(subIn), ":1");
                command(socket, in, ":1", "PUBLISH", "husksync:test", "updated");
                eq(readReply(subIn), "*3");
                eq(readReply(subIn), "$7\r\nmessage");
                eq(readReply(subIn), "$13\r\nhusksync:test");
                eq(readReply(subIn), "$7\r\nupdated");
            }
            command(socket, in, "-ERR value is not an integer or out of range", "EVAL", "unregistered", "bad");
            command(socket, in, "+PONG", "PING");
        } finally { server.shutdown(); }
        if (!Arrays.equals(originalConfig, Files.readAllBytes(dir.resolve("config.yml"))))
            throw new AssertionError("configuration changed");
        if (degraded) {
            // A prior AOF may contain audited Lua writes even when the new JAR is damaged.
            Path aof = dir.resolve(config.aofFile);
            List<byte[]> fields = List.of(ascii("EVAL"), renew, ascii("2"), ascii("a:lock"), ascii("a:item"), ascii("token"), ascii("60000"));
            Files.writeString(aof, fields.stream().map(v -> java.util.Base64.getEncoder().encodeToString(v)).collect(Collectors.joining("\t")) + "\n",
                    StandardCharsets.US_ASCII, java.nio.file.StandardOpenOption.APPEND);
            byte[] before = Files.readAllBytes(aof);
            Path snapshot = dir.resolve(config.snapshotFile);
            byte[] snapshotBefore = Files.readAllBytes(snapshot);
            RedisDataStore blocked = new RedisDataStore(ClanScriptIntegrationTest.LOG, config, dir);
            try {
                blocked.load();
                throw new AssertionError("unsafe AOF replay was allowed");
            } catch (IOException e) {
                if (!e.getMessage().contains("requires unavailable script")) throw e;
            } finally { blocked.close(); }
            if (blocked.isReady() || !Arrays.equals(before, Files.readAllBytes(aof))
                    || !Arrays.equals(snapshotBefore, Files.readAllBytes(snapshot)))
                throw new AssertionError("unsafe AOF or snapshot changed");
        } else {
            RedisDataStore recovered = new RedisDataStore(ClanScriptIntegrationTest.LOG, config, dir);
            try {
                recovered.load();
                eq(ClanScriptIntegrationTest.read(new java.io.ByteArrayInputStream(
                        recovered.execute(3, List.of("HGET", "player:test", "gold"), false).bytes())).toString(), "10");
            } finally { recovered.close(); }
        }
        System.out.println("PASS: " + mode + " registry, RESP continuity, ownership, quest writes, Pub/Sub, persistence");
    }
}
