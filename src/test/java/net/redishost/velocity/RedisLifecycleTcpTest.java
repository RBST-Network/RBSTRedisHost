package net.redishost.velocity;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import static net.redishost.velocity.AuctionScriptTcpTest.*;

public final class RedisLifecycleTcpTest {
    private static final String PASSWORD = "local-lifecycle-fixture";

    public static void main(String[] args) throws Exception {
        check(true);
        check(false);
        System.out.println("PASS: stop checkpoints, stop failure leaves listener live, disk start, invalid import rejection, non-destructive config reload");
    }

    private static void check(boolean aofEnabled) throws Exception {
        Path dir = Files.createTempDirectory("redishost-lifecycle-");
        int port;
        try (ServerSocket probe = new ServerSocket(0)) { port = probe.getLocalPort(); }
        Files.writeString(dir.resolve("config.yml"), """
                redis:
                  bind-host: 127.0.0.1
                  port: %d
                  password: %s
                safety:
                  require-password: true
                persistence:
                  use-aof: %b
                  snapshot-enabled: true
                  appendfsync: everysec
                recovery:
                  async-startup-load: false
                """.formatted(port, PASSWORD, aofEnabled));
        RedisHostConfig config = RedisHostConfig.load(dir);
        Path snapshot = dir.resolve(config.snapshotFile);
        Path aof = dir.resolve(config.aofFile);
        Path authority = aofEnabled ? aof : snapshot;
        RedisServer boot = new RedisServer(ClanScriptIntegrationTest.LOG, config, dir);
        expectFailure(boot::startFromDisk, "requires");
        assertClosed(port);
        boot = new RedisServer(ClanScriptIntegrationTest.LOG, config, dir);
        boot.start();
        try {
            command(port, "+OK", "SET", "live-key", "saved");
            boot.reloadConfig(config);
            command(port, "$5\r\nsaved", "GET", "live-key");
            // Obstruct the temporary snapshot file. A failed save must not take Redis offline.
            Path obstructed = snapshot.resolveSibling(snapshot.getFileName() + ".tmp");
            Files.createDirectory(obstructed);
            expectFailure(boot::stopAndSave, obstructed.getFileName().toString());
            command(port, "+PONG", "PING");
            Files.delete(obstructed);
            command(port, "+OK", "SET", "final-key", "last-write");
            try (Socket existing = new Socket("127.0.0.1", port)) {
                existing.setSoTimeout(3000);
                BufferedInputStream in = new BufferedInputStream(existing.getInputStream());
                send(existing.getOutputStream(), "AUTH", PASSWORD);
                eq(readReply(in), "+OK");
                boot.stopAndSave();
                if (existing.getInputStream().read() != -1) throw new AssertionError("Existing client was not disconnected");
            }
        } finally { boot.shutdown(); }
        assertClosed(port);
        if (!Files.isRegularFile(snapshot)) throw new AssertionError("Stop did not write snapshot");
        byte[] saved = Files.readAllBytes(authority);
        byte[] savedSnapshot = Files.readAllBytes(snapshot);
        if (aofEnabled) Files.writeString(aof, "!brokenBase64\n", StandardOpenOption.APPEND);
        else Files.writeString(snapshot, "not a snapshot");
        byte[] broken = Files.readAllBytes(authority);
        RedisServer bad = new RedisServer(ClanScriptIntegrationTest.LOG, config, dir);
        expectFailure(bad::startFromDisk, aofEnabled ? "AOF" : null);
        assertClosed(port);
        if (!Arrays.equals(broken, Files.readAllBytes(authority))) throw new AssertionError("Failed start altered input");
        if (aofEnabled && !Arrays.equals(savedSnapshot, Files.readAllBytes(snapshot))) throw new AssertionError("Failed start altered fallback snapshot");
        Files.write(authority, saved);
        RedisServer restored = new RedisServer(ClanScriptIntegrationTest.LOG, config, dir);
        restored.startFromDisk();
        try {
            command(port, "$5\r\nsaved", "GET", "live-key");
            command(port, "$10\r\nlast-write", "GET", "final-key");
            command(port, "+OK", "SET", "after-restart", "writable");
            restored.stopAndSave();
        } finally { restored.shutdown(); }
        assertClosed(port);
    }

    private static void command(int port, String expected, String... args) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            send(socket.getOutputStream(), "AUTH", PASSWORD);
            eq(readReply(in), "+OK");
            send(socket.getOutputStream(), args);
            eq(readReply(in), expected);
        }
    }

    private static void assertClosed(int port) throws IOException {
        try (Socket ignored = new Socket("127.0.0.1", port)) {
            throw new AssertionError("Listener is open");
        } catch (ConnectException expected) { }
    }

    private static void expectFailure(IoAction action, String message) throws IOException {
        try {
            action.run();
            throw new AssertionError("Expected operation to fail");
        } catch (IOException e) {
            if (message != null && !e.toString().contains(message)) throw e;
        }
    }

    @FunctionalInterface private interface IoAction { void run() throws IOException; }
}
