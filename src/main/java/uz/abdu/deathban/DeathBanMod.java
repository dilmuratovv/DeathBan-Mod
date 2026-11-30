package uz.abdu.deathban;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Optional;
import java.util.UUID;

@Mod(DeathBanMod.MODID)
public class DeathBanMod {
    public static final String MODID = "deathban";
    private static final long BASE_BAN_MINUTES = 5L;
    private static final long MILLIS_PER_MINUTE = 60_000L;

    public DeathBanMod() {
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        DeathBanData data = DeathBanData.get(server.overworld());
        DeathBanData.PlayerRecord record = data.recordDeath(player.getUUID(), BASE_BAN_MINUTES * MILLIS_PER_MINUTE);
        long banMinutes = BASE_BAN_MINUTES * record.deaths;

        // Disconnect after death processing completes so items drop and death message broadcasts normally,
        // then move the player to initial world spawn so they do not revive in lava or the void.
        server.execute(() -> {
            resetToWorldSpawn(server, player);
            if (!player.hasDisconnected()) {
                player.connection.disconnect(Component.literal(
                        "§cSiz o'ldingiz! (#" + record.deaths + ")\n" +
                        "§e" + banMinutes + " daqiqadan keyin qayta kira olasiz."
                ));
            }
        });
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        DeathBanData data = DeathBanData.get(server.overworld());
        DeathBanData.PlayerRecord record = data.getRecord(player.getUUID());
        long now = System.currentTimeMillis();

        if (record.banUntilMillis > now) {
            long remainingMillis = record.banUntilMillis - now;
            player.connection.disconnect(Component.literal(
                    "§cSiz o'lganingiz uchun vaqtinchalik bandadasiz! (#" + record.deaths + ")\n" +
                    "§eQolgan vaqt: §f" + formatDuration(remainingMillis)
            ));
            return;
        }

        if (record.banUntilMillis > 0L) {
            data.clearBan(player.getUUID());
            if (player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                player.setGameMode(GameType.SURVIVAL);
            }
            resetToWorldSpawn(server, player);
        }
    }

    private static void resetToWorldSpawn(MinecraftServer server, ServerPlayer player) {
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.clearFire();
        player.fallDistance = 0.0F;
        player.removeAllEffects();
        player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5, 0.0F, 0.0F);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("revive")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(ctx -> handleRevive(ctx, StringArgumentType.getString(ctx, "player"))))
        );

        event.getDispatcher().register(
                Commands.literal("deathban")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .executes(ctx -> handleReset(ctx, StringArgumentType.getString(ctx, "player")))))
                        .then(Commands.literal("info")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .executes(ctx -> handleInfo(ctx, StringArgumentType.getString(ctx, "player")))))
        );
    }

    private int handleRevive(CommandContext<CommandSourceStack> ctx, String playerName) {
        MinecraftServer server = ctx.getSource().getServer();
        Optional<UUID> uuid = resolveUuid(server, playerName);
        if (uuid.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("O'yinchi topilmadi: " + playerName));
            return 0;
        }
        DeathBanData.get(server.overworld()).clearBan(uuid.get());
        ctx.getSource().sendSuccess(() -> Component.literal("§a" + playerName + " tiriltirildi (ban olib tashlandi)."), true);
        return 1;
    }

    private int handleReset(CommandContext<CommandSourceStack> ctx, String playerName) {
        MinecraftServer server = ctx.getSource().getServer();
        Optional<UUID> uuid = resolveUuid(server, playerName);
        if (uuid.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("O'yinchi topilmadi: " + playerName));
            return 0;
        }
        DeathBanData.get(server.overworld()).resetPlayer(uuid.get());
        ctx.getSource().sendSuccess(() -> Component.literal("§a" + playerName + " o'limlar soni 0 ga tushirildi."), true);
        return 1;
    }

    private int handleInfo(CommandContext<CommandSourceStack> ctx, String playerName) {
        MinecraftServer server = ctx.getSource().getServer();
        Optional<UUID> uuid = resolveUuid(server, playerName);
        if (uuid.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("O'yinchi topilmadi: " + playerName));
            return 0;
        }
        DeathBanData.PlayerRecord record = DeathBanData.get(server.overworld()).getRecord(uuid.get());
        long remaining = Math.max(0L, record.banUntilMillis - System.currentTimeMillis());
        String status = remaining > 0 ? ("Bandada (" + formatDuration(remaining) + " qoldi)") : "Ban yo'q";
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§e" + playerName + " — O'limlar: §f" + record.deaths + " §e| Holat: §f" + status
        ), false);
        return 1;
    }

    private Optional<UUID> resolveUuid(MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            return Optional.of(online.getUUID());
        }
        if (server.getProfileCache() != null) {
            Optional<GameProfile> cached = server.getProfileCache().get(name);
            if (cached.isPresent()) {
                return Optional.of(cached.get().getId());
            }
        }
        return Optional.empty();
    }

    private static String formatDuration(long millis) {
        long totalSeconds = Math.max(1L, (millis + 999L) / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return String.format("%d soat %02d daqiqa %02d soniya", hours, minutes, seconds);
        }
        return String.format("%02d daqiqa %02d soniya", minutes, seconds);
    }
}
