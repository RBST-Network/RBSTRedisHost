package net.redishost.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.ReentrantLock;

@Plugin(
        id = "redishost",
        name = "RedisHostVelocity",
        version = "1.1.20",
        description = "Pure Java Redis-compatible host for Minecraft Redis clients",
        authors = {"RedisHostVelocity"}
)
public final class RedisHostPlugin {
    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;
    private final ReentrantLock adminGate = new ReentrantLock();
    private volatile boolean shuttingDown;
    private RedisServer redisServer;
    private RedisHostConfig config;

    @Inject
    public RedisHostPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        CommandManager commandManager = proxy.getCommandManager();
        CommandMeta meta = commandManager.metaBuilder("redishost")
                .aliases("redishost", "redisserver")
                .plugin(this)
                .build();
        commandManager.register(meta, new RedisHostCommand());
        adminGate.lock();
        try {
            startRedis(false);
        } catch (Exception e) {
            logger.error("Failed to start RedisHostVelocity. Fix the issue, then run redishost start.", e);
        } finally {
            adminGate.unlock();
        }
    }

    private void startRedis(boolean manual) throws IOException {
        RedisHostConfig nextConfig = RedisHostConfig.load(dataDirectory);
        RedisServer next = new RedisServer(new LogSink() {
            @Override public void info(String message, Object... args) { logger.info(message, args); }
            @Override public void warn(String message, Object... args) { logger.warn(message, args); }
            @Override public void error(String message, Throwable throwable) { logger.error(message, throwable); }
        }, nextConfig, dataDirectory);
        if (manual) next.startFromDisk();
        else next.start();
        config = nextConfig;
        redisServer = next;
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        shuttingDown = true;
        adminGate.lock();
        try {
            if (redisServer != null) redisServer.shutdown();
        } finally {
            adminGate.unlock();
        }
    }

    private void runAdmin(CommandSource src, Runnable work) {
        if (!adminGate.tryLock()) {
            src.sendMessage(Component.text("§eRedisHost administration is busy; retry shortly."));
            return;
        }
        try {
            if (shuttingDown) {
                src.sendMessage(Component.text("§eVelocity is shutting down."));
                return;
            }
            work.run();
        } finally {
            adminGate.unlock();
        }
    }

    private final class RedisHostCommand implements SimpleCommand {
        @Override
        public void execute(Invocation invocation) {
            CommandSource src = invocation.source();
            String[] args = invocation.arguments();
            if (!src.hasPermission("redishost.admin")) {
                src.sendMessage(Component.text("§cNo permission."));
                return;
            }
            String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("start") || sub.equals("stop")) {
                // Drain clients and perform disk I/O off the Velocity command thread.
                Thread.startVirtualThread(() -> runAdmin(src, () -> lifecycle(src, sub)));
                return;
            }
            runAdmin(src, () -> executeCommand(src, sub));
        }

        private void lifecycle(CommandSource src, String sub) {
            try {
                if (sub.equals("stop")) {
                    if (redisServer == null) {
                        src.sendMessage(Component.text("§eRedisHost is already stopped."));
                        return;
                    }
                    redisServer.stopAndSave();
                    redisServer = null;
                    src.sendMessage(Component.text("§aRedisHost stopped. Snapshot and enabled AOF saved; Velocity is still running."));
                } else {
                    if (redisServer != null) {
                        src.sendMessage(Component.text("§eRedisHost is already started. Stop it before loading files from disk."));
                        return;
                    }
                    startRedis(true);
                    src.sendMessage(Component.text("§aRedisHost started: " + redisServer.loadStatus()));
                }
            } catch (IOException | RuntimeException e) {
                logger.warn("RedisHost {} failed", sub, e);
                src.sendMessage(Component.text("§cRedisHost " + sub + " failed: " + e.getMessage()));
            }
        }

        private void executeCommand(CommandSource src, String sub) {
            if (redisServer == null && !sub.equals("help")) {
                src.sendMessage(Component.text("§eRedisHost is stopped. Use /redishost start to load persistence from disk."));
                return;
            }
            switch (sub) {
                case "status" -> {
                    src.sendMessage(Component.text("§aRedisHostVelocity §7v1.1.20"));
                    src.sendMessage(Component.text("§7Bind: §f" + config.bindHost + ":" + config.port));
                    src.sendMessage(Component.text("§7Clients: §f" + redisServer.clients() + "§7/§f" + (redisServer.maxClients() <= 0 ? "unlimited" : redisServer.maxClients()) + " §7Subscriptions: §f" + redisServer.subscriptions()));
                    src.sendMessage(Component.text("§7Accepted: §f" + redisServer.acceptedClients() + " §7Disconnected: §f" + redisServer.disconnectedClients() + " §7Rejected: §f" + redisServer.rejectedClients() + " §7Allowlist: §f" + redisServer.allowlistRejectedClients()));
                    src.sendMessage(Component.text("§7Disconnect reasons: §fremote=" + redisServer.remoteClosedClients() + " §7io=" + redisServer.ioDisconnectedClients() + " §7protocol=" + redisServer.protocolDisconnectedClients()));
                    src.sendMessage(Component.text("§7Recovered command errors: §f" + redisServer.commandErrorsRecovered() + " §7PubSub write failures: §f" + redisServer.pubSubFailedDeliveries()));
                    src.sendMessage(Component.text("§7Load: §f" + (redisServer.ready() ? "ready" : "loading") + " §7- §f" + redisServer.loadStatus()));
                    src.sendMessage(Component.text("§7Keys: §f" + redisServer.keys() + " §7Commands: §f" + redisServer.commands()));
                    src.sendMessage(Component.text("§7Memory approx: §f" + (redisServer.memoryBytes() / 1024 / 1024) + "MB §7/ cap §f" + (config.maxMemoryBytes <= 0 ? "unlimited" : (config.maxMemoryBytes / 1024 / 1024) + "MB")));
                    src.sendMessage(Component.text("§7Persistence: §fAOF=" + config.useAof + " appendfsync=" + config.appendFsync + " snapshot=" + config.snapshotEnabled));
                    src.sendMessage(Component.text("§7Backups: §f" + (config.backupsEnabled ? "enabled" : "disabled") + " §7every §f" + config.backupIntervalHours + "h §7retention §f" + config.backupRetentionDays + "d §7dir §f" + config.backupDirectory + " §7last §f" + redisServer.lastBackupStatus()));
                    src.sendMessage(Component.text("§7AOF guard: §fsize=" + (redisServer.aofBytes() / 1024 / 1024) + "MB autoRewrite=" + config.aofAutoRewriteEnabled + " queued=" + redisServer.aofRewriteQueued() + " logged=" + redisServer.aofLoggedCommands()));
                    src.sendMessage(Component.text("§7Network: §fbacklog=" + config.acceptBacklog + " keepAlive=" + config.tcpKeepAlive + " idle=" + config.tcpKeepAliveIdleSeconds + "s interval=" + config.tcpKeepAliveIntervalSeconds + "s probes=" + config.tcpKeepAliveCount));
                    src.sendMessage(Component.text("§7Security: §fpassword=" + config.requirePassword + " allowlist=" + config.ipAllowlist.enabled() + " rules=" + config.ipAllowlist.size()));
                    src.sendMessage(Component.text("§7Recovery: §fasync=" + config.asyncStartupLoad + " delay=" + config.aofStartupDelaySeconds + "s yield=" + config.aofReplayYieldLines + "/" + config.aofReplayYieldMillis + "ms"));
                    src.sendMessage(Component.text("§7Lua scripts: §f" + redisServer.scriptValidationSummary()));
                    src.sendMessage(Component.text("§7Velenor: §f" + redisServer.velenorCompatibilitySummary()));
                }
                case "save" -> {
                    try {
                        redisServer.saveNow();
                        src.sendMessage(Component.text("§aSaved RedisHost snapshot/AOF."));
                    } catch (IOException e) {
                        src.sendMessage(Component.text("§cSave failed: " + e.getMessage()));
                    }
                }
                case "backup" -> {
                    try {
                        Path backup = redisServer.backupNow();
                        src.sendMessage(Component.text("§aCreated consistent RedisHost backup: §f" + dataDirectory.toAbsolutePath().normalize().relativize(backup.toAbsolutePath().normalize())));
                    } catch (IOException e) {
                        src.sendMessage(Component.text("§cBackup failed: " + e.getMessage()));
                    }
                }
                case "reload" -> {
                    try {
                        RedisHostConfig newConfig = RedisHostConfig.load(dataDirectory);
                        List<String> restartRequired = config.restartRequiredDifferences(newConfig);
                        if (!restartRequired.isEmpty()) {
                            src.sendMessage(Component.text("§cConfig loaded, but these changes need a Velocity restart to apply safely:"));
                            for (String reason : restartRequired) {
                                src.sendMessage(Component.text("§7- §f" + reason));
                            }
                            src.sendMessage(Component.text("§eNo live config changes were applied. Restart Velocity when ready."));
                            return;
                        }
                        redisServer.reloadConfig(newConfig);
                        config = newConfig;
                        src.sendMessage(Component.text("§aReloaded RedisHost config."));
                        src.sendMessage(Component.text("§7Hot-reloaded: password, auth requirement, max clients, TCP keepalive/buffers, allowed IPs, memory cap, AOF/snapshot/backup/recovery settings, debug."));
                        src.sendMessage(Component.text("§7Allowlist: §f" + (newConfig.ipAllowlist.enabled() ? String.join(", ", newConfig.allowedIps) : "disabled (empty)")));
                        src.sendMessage(Component.text("§7Current max clients: §f" + (redisServer.maxClients() <= 0 ? "unlimited" : redisServer.maxClients())));
                    } catch (IOException e) {
                        src.sendMessage(Component.text("§cReload failed: " + e.getMessage()));
                    } catch (Exception e) {
                        src.sendMessage(Component.text("§cReload failed: " + e.toString()));
                    }
                }
                case "velenorcheck", "bountycheck" -> {
                    VelenorCompatibilityReport report = redisServer.runVelenorCompatibilityCheck();
                    if (report.compatible()) {
                        src.sendMessage(Component.text("§aVelenor Redis compatibility passed §7(" + report.checksPassed() + "/" + report.checksRun() + " checks)."));
                        src.sendMessage(Component.text("§7Bounties: §fHSET/HGET/HGETALL/HINCRBYFLOAT/HDEL + SADD/SREM/SMEMBERS + DEL are working."));
                        src.sendMessage(Component.text("§7Persistence: §fAOF/snapshot support covers bounty hashes and contribution target sets."));
                    } else {
                        src.sendMessage(Component.text("§cVelenor Redis compatibility FAILED §7(" + report.checksPassed() + "/" + report.checksRun() + ")."));
                        for (String failure : report.failures()) src.sendMessage(Component.text("§7- §c" + failure));
                    }
                }
                case "help" -> {
                    src.sendMessage(Component.text("§e/redishost status §7- Show embedded Redis/recovery status"));
                    src.sendMessage(Component.text("§e/redishost save §7- Force snapshot/AOF flush"));
                    src.sendMessage(Component.text("§e/redishost backup §7- Create a consistent backup immediately"));
                    src.sendMessage(Component.text("§e/redishost stop §7- Save and stop the embedded Redis listener"));
                    src.sendMessage(Component.text("§e/redishost start §7- Validate disk data and start the embedded listener"));
                    src.sendMessage(Component.text("§e/redishost reload §7- Reload hot-safe config values"));
                    src.sendMessage(Component.text("§e/redishost velenorcheck §7- Verify Velenor bounty/community Redis primitives"));
                }
                default -> src.sendMessage(Component.text("§cUnknown subcommand. Use /redishost help"));
            }
        }

        @Override
        public List<String> suggest(Invocation invocation) {
            String[] args = invocation.arguments();
            if (args.length <= 1) return List.of("status", "save", "backup", "start", "stop", "reload", "velenorcheck", "bountycheck", "help");
            return List.of();
        }
    }
}
