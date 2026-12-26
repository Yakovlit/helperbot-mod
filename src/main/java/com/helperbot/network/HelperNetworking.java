package com.helperbot.network;

import com.helperbot.HelperBotMod;
import com.helperbot.command.HelperCommands;
import com.helperbot.entity.HelperEntity;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class HelperNetworking {
    private HelperNetworking() {
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.playC2S().register(SpawnHelperC2SPayload.ID, SpawnHelperC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RequestHelperListC2SPayload.ID, RequestHelperListC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(OpenHelperInventoryC2SPayload.ID, OpenHelperInventoryC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(UpdateHelperSettingC2SPayload.ID, UpdateHelperSettingC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(TeleportHelperC2SPayload.ID, TeleportHelperC2SPayload.CODEC);

        PayloadTypeRegistry.playS2C().register(OpenSpawnMenuS2CPayload.ID, OpenSpawnMenuS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SyncHelperSkinS2CPayload.ID, SyncHelperSkinS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HelperListS2CPayload.ID, HelperListS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SyncHelperPanelS2CPayload.ID, SyncHelperPanelS2CPayload.CODEC);
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(SpawnHelperC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (player != null && player.getEntityWorld() instanceof ServerWorld world) {
                    HelperCommands.spawnHelperFromPacket(world, player, payload.name(), payload.skinId(), payload.slim());
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(RequestHelperListC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (player != null) {
                    sendHelperList(player);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(OpenHelperInventoryC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (player == null) {
                    return;
                }
                HelperEntity helper = findHelperByUuid(context.server(), payload.uuid());
                if (helper == null) {
                    player.sendMessage(Text.literal("§cПомощник не найден (возможно, он удалён или его чанк не загружен)."), false);
                    sendHelperList(player);
                    return;
                }
                helper.openInventoryScreen(player, payload.initialTab());
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(UpdateHelperSettingC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (player == null) {
                    return;
                }
                HelperEntity helper = findHelperByUuid(context.server(), payload.uuid());
                if (helper == null) {
                    player.sendMessage(Text.literal("§cПомощник не найден (возможно, он удалён или его чанк не загружен)."), false);
                    player.closeHandledScreen();
                    sendHelperList(player);
                    return;
                }
                helper.applySettingFromGui(player, payload.key(), payload.value());
                HelperEntity current = findHelperByUuid(context.server(), payload.uuid());
                if (current != null) {
                    sendHelperPanel(player, current);
                } else {
                    player.closeHandledScreen();
                    sendHelperList(player);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(TeleportHelperC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (player == null) {
                    return;
                }
                HelperEntity helper = findHelperByUuid(context.server(), payload.uuid());
                if (helper == null) {
                    player.sendMessage(Text.literal("§cПомощник не найден в загруженных чанках."), false);
                    sendHelperList(player);
                    return;
                }
                ServerWorld targetWorld = player.getEntityWorld();
                String label = helper.getHelperLabel();
                if (helper.getEntityWorld() == targetWorld) {
                    helper.requestTeleport(player.getX(), player.getY(), player.getZ());
                    helper.setHomePos(player.getBlockPos());
                } else {
                    helper.teleport(targetWorld, player.getX(), player.getY(), player.getZ(), Set.of(), player.getYaw(), 0.0f, false);
                    HelperEntity moved = findHelperByUuid(context.server(), payload.uuid());
                    if (moved != null) {
                        moved.setHomePos(player.getBlockPos());
                    }
                }
                player.sendMessage(Text.literal("§aПомощник '§e" + label + "§a' телепортирован к вам."), true);
                sendHelperList(player);
            });
        });
    }

    @Nullable
    public static HelperEntity findHelperByUuid(MinecraftServer server, UUID uuid) {
        for (ServerWorld world : server.getWorlds()) {
            Entity entity = world.getEntity(uuid);
            if (entity instanceof HelperEntity helper && helper.isAlive() && !helper.isRemoved()) {
                return helper;
            }
        }
        return null;
    }

    public static void sendHelperList(ServerPlayerEntity player) {
        if (!ServerPlayNetworking.canSend(player, HelperListS2CPayload.ID)) {
            return;
        }
        MinecraftServer server = player.getEntityWorld().getServer();
        List<HelperSummary> summaries = new ArrayList<>();
        for (ServerWorld world : server.getWorlds()) {
            List<? extends HelperEntity> helpers = world.getEntitiesByType(
                    HelperBotMod.HELPER_ENTITY_TYPE,
                    e -> e.isAlive() && !e.isRemoved()
            );
            for (HelperEntity helper : helpers) {
                summaries.add(helper.buildSummary(player));
            }
        }
        summaries.sort(Comparator.comparing(s -> s.name().toLowerCase()));
        ServerPlayNetworking.send(player, new HelperListS2CPayload(summaries));
    }

    public static void sendHelperPanel(ServerPlayerEntity player, HelperEntity helper) {
        if (!ServerPlayNetworking.canSend(player, SyncHelperPanelS2CPayload.ID)) {
            return;
        }
        ServerPlayNetworking.send(player, new SyncHelperPanelS2CPayload(helper.buildPanelSnapshot(player)));
    }

    public static void syncSkinToPlayer(HelperEntity helper, ServerPlayerEntity player) {
        if (ServerPlayNetworking.canSend(player, SyncHelperSkinS2CPayload.ID)) {
            ServerPlayNetworking.send(player, new SyncHelperSkinS2CPayload(
                    helper.getId(),
                    helper.getSkinId(),
                    helper.isSlimSkin(),
                    helper.isArmorHidden()
            ));
        }
    }

    public static void syncSkinToTracking(HelperEntity helper) {
        if (!(helper.getEntityWorld() instanceof ServerWorld)) {
            return;
        }
        SyncHelperSkinS2CPayload payload = new SyncHelperSkinS2CPayload(
                helper.getId(),
                helper.getSkinId(),
                helper.isSlimSkin(),
                helper.isArmorHidden()
        );
        for (ServerPlayerEntity tracker : PlayerLookup.tracking(helper)) {
            if (ServerPlayNetworking.canSend(tracker, SyncHelperSkinS2CPayload.ID)) {
                ServerPlayNetworking.send(tracker, payload);
            }
        }
    }

    private static String safe(@Nullable String s) {
        return s == null ? "" : s;
    }

    private static void writeUuid(RegistryByteBuf buf, UUID uuid) {
        buf.writeLong(uuid.getMostSignificantBits());
        buf.writeLong(uuid.getLeastSignificantBits());
    }

    private static UUID readUuid(RegistryByteBuf buf) {
        return new UUID(buf.readLong(), buf.readLong());
    }

    public record HelperSummary(
            UUID uuid,
            String name,
            String skinId,
            boolean slim,
            boolean hideArmor,
            String taskName,
            String taskLabel,
            float health,
            float maxHealth,
            int usedSlots,
            int x,
            int y,
            int z,
            String dimension,
            int distance,
            List<ItemStack> previewItems
    ) {
        public static void write(RegistryByteBuf buf, HelperSummary s) {
            writeUuid(buf, s.uuid);
            buf.writeString(safe(s.name));
            buf.writeString(safe(s.skinId));
            buf.writeBoolean(s.slim);
            buf.writeBoolean(s.hideArmor);
            buf.writeString(safe(s.taskName));
            buf.writeString(safe(s.taskLabel));
            buf.writeFloat(s.health);
            buf.writeFloat(s.maxHealth);
            buf.writeInt(s.usedSlots);
            buf.writeInt(s.x);
            buf.writeInt(s.y);
            buf.writeInt(s.z);
            buf.writeString(safe(s.dimension));
            buf.writeInt(s.distance);
            buf.writeInt(s.previewItems.size());
            for (ItemStack stack : s.previewItems) {
                ItemStack.OPTIONAL_PACKET_CODEC.encode(buf, stack == null ? ItemStack.EMPTY : stack);
            }
        }

        public static HelperSummary read(RegistryByteBuf buf) {
            UUID uuid = readUuid(buf);
            String name = buf.readString();
            String skinId = buf.readString();
            boolean slim = buf.readBoolean();
            boolean hideArmor = buf.readBoolean();
            String taskName = buf.readString();
            String taskLabel = buf.readString();
            float health = buf.readFloat();
            float maxHealth = buf.readFloat();
            int usedSlots = buf.readInt();
            int x = buf.readInt();
            int y = buf.readInt();
            int z = buf.readInt();
            String dimension = buf.readString();
            int distance = buf.readInt();
            int itemCount = Math.max(0, Math.min(16, buf.readInt()));
            List<ItemStack> items = new ArrayList<>(itemCount);
            for (int i = 0; i < itemCount; i++) {
                items.add(ItemStack.OPTIONAL_PACKET_CODEC.decode(buf));
            }
            return new HelperSummary(
                    uuid, name, skinId, slim, hideArmor, taskName, taskLabel,
                    health, maxHealth, usedSlots, x, y, z, dimension, distance, items
            );
        }
    }

    public record HelperPanelSnapshot(
            UUID uuid,
            String name,
            String skinId,
            boolean slim,
            boolean hideArmor,
            String taskName,
            float health,
            float maxHealth,
            int usedSlots,
            int x,
            int y,
            int z,
            String dimension,
            String mineMode,
            int mineRadius,
            int tunnelWidth,
            int tunnelHeight,
            int tunnelLength,
            int stairTargetY,
            boolean autoTeleport,
            boolean autoTorch,
            boolean sealFluids,
            boolean toolDurability,
            boolean showAreaBorder,
            boolean hasArea,
            String areaText,
            boolean hasDeposit,
            String depositText,
            int whitelistCount,
            int blacklistCount,
            String buildShape,
            int buildParam1,
            int buildParam2,
            String statusMessage,
            int chunkloadRadius,
            int raidPauseSeconds,
            int craftRadius,
            String craftInputId,
            String craftInputName,
            String craftTargetId,
            String craftTargetName,
            boolean craftToDeposit,
            int craftChestsFound,
            int craftRecipesFound,
            int craftTotalCrafted,
            boolean autoBurn,
            int burnFilterCount,
            String burnListPreview,
            String burnPickName,
            int totalBurnedCount
    ) {
        public static void write(RegistryByteBuf buf, HelperPanelSnapshot s) {
            writeUuid(buf, s.uuid);
            buf.writeString(safe(s.name));
            buf.writeString(safe(s.skinId));
            buf.writeBoolean(s.slim);
            buf.writeBoolean(s.hideArmor);
            buf.writeString(safe(s.taskName));
            buf.writeFloat(s.health);
            buf.writeFloat(s.maxHealth);
            buf.writeInt(s.usedSlots);
            buf.writeInt(s.x);
            buf.writeInt(s.y);
            buf.writeInt(s.z);
            buf.writeString(safe(s.dimension));
            buf.writeString(safe(s.mineMode));
            buf.writeInt(s.mineRadius);
            buf.writeInt(s.tunnelWidth);
            buf.writeInt(s.tunnelHeight);
            buf.writeInt(s.tunnelLength);
            buf.writeInt(s.stairTargetY);
            buf.writeBoolean(s.autoTeleport);
            buf.writeBoolean(s.autoTorch);
            buf.writeBoolean(s.sealFluids);
            buf.writeBoolean(s.toolDurability);
            buf.writeBoolean(s.showAreaBorder);
            buf.writeBoolean(s.hasArea);
            buf.writeString(safe(s.areaText));
            buf.writeBoolean(s.hasDeposit);
            buf.writeString(safe(s.depositText));
            buf.writeInt(s.whitelistCount);
            buf.writeInt(s.blacklistCount);
            buf.writeString(safe(s.buildShape));
            buf.writeInt(s.buildParam1);
            buf.writeInt(s.buildParam2);
            buf.writeString(safe(s.statusMessage));
            buf.writeInt(s.chunkloadRadius);
            buf.writeInt(s.raidPauseSeconds);
            buf.writeInt(s.craftRadius);
            buf.writeString(safe(s.craftInputId));
            buf.writeString(safe(s.craftInputName));
            buf.writeString(safe(s.craftTargetId));
            buf.writeString(safe(s.craftTargetName));
            buf.writeBoolean(s.craftToDeposit);
            buf.writeInt(s.craftChestsFound);
            buf.writeInt(s.craftRecipesFound);
            buf.writeInt(s.craftTotalCrafted);
            buf.writeBoolean(s.autoBurn);
            buf.writeInt(s.burnFilterCount);
            buf.writeString(safe(s.burnListPreview));
            buf.writeString(safe(s.burnPickName));
            buf.writeInt(s.totalBurnedCount);
        }

        public static HelperPanelSnapshot read(RegistryByteBuf buf) {
            return new HelperPanelSnapshot(
                    readUuid(buf),
                    buf.readString(),
                    buf.readString(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readString(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readString(),
                    buf.readString(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readString(),
                    buf.readBoolean(),
                    buf.readString(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readString(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readString(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readString(),
                    buf.readString(),
                    buf.readString(),
                    buf.readString(),
                    buf.readBoolean(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readBoolean(),
                    buf.readInt(),
                    buf.readString(),
                    buf.readString(),
                    buf.readInt()
            );
        }
    }

    public record SpawnHelperC2SPayload(String name, String skinId, boolean slim) implements CustomPayload {
        public static final CustomPayload.Id<SpawnHelperC2SPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "spawn_helper"));

        public static final PacketCodec<RegistryByteBuf, SpawnHelperC2SPayload> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, SpawnHelperC2SPayload::name,
                PacketCodecs.STRING, SpawnHelperC2SPayload::skinId,
                PacketCodecs.BOOLEAN, SpawnHelperC2SPayload::slim,
                SpawnHelperC2SPayload::new
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record RequestHelperListC2SPayload() implements CustomPayload {
        public static final CustomPayload.Id<RequestHelperListC2SPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "request_helper_list"));

        public static final PacketCodec<RegistryByteBuf, RequestHelperListC2SPayload> CODEC =
                PacketCodec.unit(new RequestHelperListC2SPayload());

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record OpenHelperInventoryC2SPayload(UUID uuid, int initialTab) implements CustomPayload {
        public static final CustomPayload.Id<OpenHelperInventoryC2SPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "open_helper_inv"));

        public static final PacketCodec<RegistryByteBuf, OpenHelperInventoryC2SPayload> CODEC = PacketCodec.ofStatic(
                (buf, p) -> {
                    writeUuid(buf, p.uuid);
                    buf.writeInt(p.initialTab);
                },
                buf -> new OpenHelperInventoryC2SPayload(readUuid(buf), buf.readInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record UpdateHelperSettingC2SPayload(UUID uuid, String key, int value) implements CustomPayload {
        public static final CustomPayload.Id<UpdateHelperSettingC2SPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "update_helper_setting"));

        public static final PacketCodec<RegistryByteBuf, UpdateHelperSettingC2SPayload> CODEC = PacketCodec.ofStatic(
                (buf, p) -> {
                    writeUuid(buf, p.uuid);
                    buf.writeString(safe(p.key));
                    buf.writeInt(p.value);
                },
                buf -> new UpdateHelperSettingC2SPayload(readUuid(buf), buf.readString(), buf.readInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record TeleportHelperC2SPayload(UUID uuid) implements CustomPayload {
        public static final CustomPayload.Id<TeleportHelperC2SPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "teleport_helper"));

        public static final PacketCodec<RegistryByteBuf, TeleportHelperC2SPayload> CODEC = PacketCodec.ofStatic(
                (buf, p) -> writeUuid(buf, p.uuid),
                buf -> new TeleportHelperC2SPayload(readUuid(buf))
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record OpenSpawnMenuS2CPayload() implements CustomPayload {
        public static final CustomPayload.Id<OpenSpawnMenuS2CPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "open_spawn_menu"));

        public static final PacketCodec<RegistryByteBuf, OpenSpawnMenuS2CPayload> CODEC =
                PacketCodec.unit(new OpenSpawnMenuS2CPayload());

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SyncHelperSkinS2CPayload(int entityId, String skinId, boolean slim, boolean hideArmor) implements CustomPayload {
        public static final CustomPayload.Id<SyncHelperSkinS2CPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "sync_helper_skin"));

        public static final PacketCodec<RegistryByteBuf, SyncHelperSkinS2CPayload> CODEC = PacketCodec.tuple(
                PacketCodecs.INTEGER, SyncHelperSkinS2CPayload::entityId,
                PacketCodecs.STRING, SyncHelperSkinS2CPayload::skinId,
                PacketCodecs.BOOLEAN, SyncHelperSkinS2CPayload::slim,
                PacketCodecs.BOOLEAN, SyncHelperSkinS2CPayload::hideArmor,
                SyncHelperSkinS2CPayload::new
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record HelperListS2CPayload(List<HelperSummary> helpers) implements CustomPayload {
        public static final CustomPayload.Id<HelperListS2CPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "helper_list"));

        public static final PacketCodec<RegistryByteBuf, HelperListS2CPayload> CODEC = PacketCodec.ofStatic(
                (buf, p) -> {
                    buf.writeInt(p.helpers.size());
                    for (HelperSummary s : p.helpers) {
                        HelperSummary.write(buf, s);
                    }
                },
                buf -> {
                    int count = Math.max(0, Math.min(256, buf.readInt()));
                    List<HelperSummary> list = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        list.add(HelperSummary.read(buf));
                    }
                    return new HelperListS2CPayload(list);
                }
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SyncHelperPanelS2CPayload(HelperPanelSnapshot snapshot) implements CustomPayload {
        public static final CustomPayload.Id<SyncHelperPanelS2CPayload> ID =
                new CustomPayload.Id<>(Identifier.of(HelperBotMod.MOD_ID, "sync_helper_panel"));

        public static final PacketCodec<RegistryByteBuf, SyncHelperPanelS2CPayload> CODEC = PacketCodec.ofStatic(
                (buf, p) -> HelperPanelSnapshot.write(buf, p.snapshot),
                buf -> new SyncHelperPanelS2CPayload(HelperPanelSnapshot.read(buf))
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }
}
