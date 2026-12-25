package com.helperbot.command;

import com.helperbot.HelperBotMod;
import com.helperbot.entity.HelperCraftManager;
import com.helperbot.entity.HelperEntity;
import com.helperbot.entity.HelperTask;
import com.helperbot.network.HelperNetworking;
import com.helperbot.skin.HelperSkinRegistry;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.BlockStateArgumentType;
import net.minecraft.command.argument.ItemStackArgumentType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class HelperCommands {
    private HelperCommands() {
    }

    public static void register(
            CommandDispatcher<ServerCommandSource> dispatcher,
            CommandRegistryAccess registryAccess,
            CommandManager.RegistrationEnvironment environment
    ) {
        dispatcher.register(CommandManager.literal("helper")
                .then(CommandManager.literal("menu")
                        .executes(ctx -> openSpawnMenu(ctx.getSource())))
                .then(CommandManager.literal("gui")
                        .executes(ctx -> openSpawnMenu(ctx.getSource())))
                .then(CommandManager.literal("panel")
                        .executes(ctx -> openHelpersListPanel(ctx.getSource())))
                .then(CommandManager.literal("skins")
                        .executes(ctx -> listSkins(ctx.getSource())))
                .then(CommandManager.literal("spawn")
                        .executes(ctx -> openSpawnMenu(ctx.getSource()))
                        .then(CommandManager.argument("name", StringArgumentType.greedyString())
                                .suggests(HelperCommands::suggestRawSkinNames)
                                .executes(ctx -> spawnHelperCommand(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("skin")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .then(CommandManager.argument("skin", StringArgumentType.greedyString())
                                        .suggests(HelperCommands::suggestRawSkinChoices)
                                        .executes(ctx -> setHelperSkin(
                                                ctx.getSource(),
                                                unquote(StringArgumentType.getString(ctx, "name")),
                                                unquote(StringArgumentType.getString(ctx, "skin"))
                                        )))))
                .then(CommandManager.literal("wand")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .executes(ctx -> giveAreaWand(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name"))))))
                .then(CommandManager.literal("autotorch")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .then(CommandManager.literal("on")
                                        .executes(ctx -> setAutoTorch(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                                .then(CommandManager.literal("off")
                                        .executes(ctx -> setAutoTorch(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false)))))
                .then(CommandManager.literal("sealfluids")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .then(CommandManager.literal("on")
                                        .executes(ctx -> setSealFluids(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                                .then(CommandManager.literal("off")
                                        .executes(ctx -> setSealFluids(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false)))))
                .then(CommandManager.literal("durability")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .then(CommandManager.literal("on")
                                        .executes(ctx -> setToolDurability(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                                .then(CommandManager.literal("off")
                                        .executes(ctx -> setToolDurability(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false)))))
                .then(CommandManager.literal("minemode")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .then(CommandManager.literal("quarry")
                                        .executes(ctx -> setMineModeQuarry(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                .then(CommandManager.literal("vein")
                                        .executes(ctx -> setMineModeVein(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                .then(CommandManager.literal("info")
                                        .executes(ctx -> showMineModeInfo(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                .then(CommandManager.literal("stair")
                                        .executes(ctx -> setMineModeStair(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), -58))
                                        .then(CommandManager.argument("targetY", IntegerArgumentType.integer(-63, 319))
                                                .executes(ctx -> setMineModeStair(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), IntegerArgumentType.getInteger(ctx, "targetY")))))
                                .then(CommandManager.literal("tunnel")
                                        .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 1, 2, 32))
                                        .then(CommandManager.literal("1x2")
                                                .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 1, 2, 32))
                                                .then(CommandManager.argument("length", IntegerArgumentType.integer(1, 128))
                                                        .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 1, 2, IntegerArgumentType.getInteger(ctx, "length")))))
                                        .then(CommandManager.literal("2x2")
                                                .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 2, 2, 32))
                                                .then(CommandManager.argument("length", IntegerArgumentType.integer(1, 128))
                                                        .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 2, 2, IntegerArgumentType.getInteger(ctx, "length")))))
                                        .then(CommandManager.literal("3x3")
                                                .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 3, 3, 32))
                                                .then(CommandManager.argument("length", IntegerArgumentType.integer(1, 128))
                                                        .executes(ctx -> setMineModeTunnel(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 3, 3, IntegerArgumentType.getInteger(ctx, "length"))))))))
                .then(CommandManager.literal("deposit")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .then(CommandManager.literal("set")
                                        .executes(ctx -> setDepositPos(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), null))
                                        .then(CommandManager.argument("pos", BlockPosArgumentType.blockPos())
                                                .executes(ctx -> setDepositPos(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), BlockPosArgumentType.getBlockPos(ctx, "pos")))))
                                .then(CommandManager.literal("now")
                                        .executes(ctx -> depositNow(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                .then(CommandManager.literal("info")
                                        .executes(ctx -> showDepositInfo(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                .then(CommandManager.literal("clear")
                                        .executes(ctx -> clearDepositPos(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))))
                .then(CommandManager.literal("inv")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .suggests(HelperCommands::suggestHelperNames)
                                .executes(ctx -> openHelperInv(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name"))))))
                .then(CommandManager.literal("list")
                        .executes(ctx -> listHelpers(ctx.getSource())))
.then(CommandManager.literal("tp")
        .then(CommandManager.argument("name", StringArgumentType.string())
                .suggests(HelperCommands::suggestHelperNames)
                .executes(ctx -> teleportHelper(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name"))))))
.then(CommandManager.literal("remove")
        .then(CommandManager.argument("name", StringArgumentType.string())
                .suggests(HelperCommands::suggestHelperNames)
                .executes(ctx -> removeHelper(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name"))))))
.then(CommandManager.literal("autotp")
        .then(CommandManager.argument("name", StringArgumentType.string())
                .suggests(HelperCommands::suggestHelperNames)
                .then(CommandManager.literal("on")
                        .executes(ctx -> setAutoTeleport(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                .then(CommandManager.literal("off")
                        .executes(ctx -> setAutoTeleport(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false)))))
.then(CommandManager.literal("armor")
        .then(CommandManager.argument("name", StringArgumentType.string())
                .suggests(HelperCommands::suggestHelperNames)
                .then(CommandManager.literal("hide")
                        .executes(ctx -> setArmorHidden(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                .then(CommandManager.literal("show")
                        .executes(ctx -> setArmorHidden(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false)))
                .then(CommandManager.literal("toggle")
                        .executes(ctx -> toggleArmorHidden(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))))
.then(CommandManager.literal("area")
        .then(CommandManager.argument("name", StringArgumentType.string())
                .suggests(HelperCommands::suggestHelperNames)
                .then(CommandManager.literal("pos1")
                        .executes(ctx -> setAreaCorner(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 1, null))
                        .then(CommandManager.argument("pos", BlockPosArgumentType.blockPos())
                                .executes(ctx -> setAreaCorner(
                                        ctx.getSource(),
                                        unquote(StringArgumentType.getString(ctx, "name")),
                                        1,
                                        BlockPosArgumentType.getBlockPos(ctx, "pos")))))
                .then(CommandManager.literal("pos2")
                        .executes(ctx -> setAreaCorner(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 2, null))
                        .then(CommandManager.argument("pos", BlockPosArgumentType.blockPos())
                                .executes(ctx -> setAreaCorner(
                                        ctx.getSource(),
                                        unquote(StringArgumentType.getString(ctx, "name")),
                                        2,
                                        BlockPosArgumentType.getBlockPos(ctx, "pos")))))
                .then(CommandManager.literal("info")
                        .executes(ctx -> showAreaInfo(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("clear")
                        .executes(ctx -> clearArea(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("border")
                        .then(CommandManager.literal("on")
                                .executes(ctx -> setAreaBorder(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                        .then(CommandManager.literal("off")
                                .executes(ctx -> setAreaBorder(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false))))))
.then(CommandManager.literal("mineblock")
        .then(CommandManager.argument("name", StringArgumentType.string())
                .suggests(HelperCommands::suggestHelperNames)
                .then(CommandManager.literal("add")
                        .then(CommandManager.argument("block", BlockStateArgumentType.blockState(registryAccess))
                                .executes(ctx -> addMineBlock(
                                        ctx.getSource(),
                                        unquote(StringArgumentType.getString(ctx, "name")),
                                        BlockStateArgumentType.getBlockState(ctx, "block").getBlockState().getBlock()))))
                .then(CommandManager.literal("addhand")
                        .executes(ctx -> addMineBlockFromHand(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("remove")
                        .then(CommandManager.argument("block", BlockStateArgumentType.blockState(registryAccess))
                                .executes(ctx -> removeMineBlock(
                                        ctx.getSource(),
                                        unquote(StringArgumentType.getString(ctx, "name")),
                                        BlockStateArgumentType.getBlockState(ctx, "block").getBlockState().getBlock()))))
                .then(CommandManager.literal("clear")
                        .executes(ctx -> clearMineBlocks(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("list")
                        .executes(ctx -> listMineBlocks(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("blacklist")
                        .then(CommandManager.literal("add")
                                .then(CommandManager.argument("block", BlockStateArgumentType.blockState(registryAccess))
                                        .executes(ctx -> addBlacklistBlock(
                                                ctx.getSource(),
                                                unquote(StringArgumentType.getString(ctx, "name")),
                                                BlockStateArgumentType.getBlockState(ctx, "block").getBlockState().getBlock()))))
                        .then(CommandManager.literal("addhand")
                                .executes(ctx -> addBlacklistFromHand(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                        .then(CommandManager.literal("remove")
                                .then(CommandManager.argument("block", BlockStateArgumentType.blockState(registryAccess))
                                        .executes(ctx -> removeBlacklistBlock(
                                                ctx.getSource(),
                                                unquote(StringArgumentType.getString(ctx, "name")),
                                                BlockStateArgumentType.getBlockState(ctx, "block").getBlockState().getBlock()))))
                        .then(CommandManager.literal("clear")
                                .executes(ctx -> clearBlacklist(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                        .then(CommandManager.literal("list")
                                .executes(ctx -> listBlacklist(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name"))))))))
            .then(CommandManager.literal("task")
                    .then(CommandManager.argument("name", StringArgumentType.string())
                            .suggests(HelperCommands::suggestHelperNames)
                            .then(CommandManager.literal("idle")
                                    .executes(ctx -> setSimpleTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), HelperTask.IDLE)))
                            .then(CommandManager.literal("follow")
                                    .executes(ctx -> setFollowTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("chunkload")
                                    .executes(ctx -> setSimpleTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), HelperTask.CHUNKLOAD)))
                            .then(CommandManager.literal("fight")
                                    .executes(ctx -> setSimpleTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), HelperTask.FIGHT)))
                            .then(CommandManager.literal("raidfarm")
                                    .executes(ctx -> setSimpleTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), HelperTask.RAID_FARM)))
                            .then(CommandManager.literal("fishing")
                                    .executes(ctx -> setSimpleTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), HelperTask.FISHING)))
                            .then(CommandManager.literal("craft")
                                    .executes(ctx -> setSimpleTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), HelperTask.CRAFT)))
                            .then(CommandManager.literal("mine")
                                    .executes(ctx -> setMineTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), 6))
                                    .then(CommandManager.argument("radius", IntegerArgumentType.integer(1, 16))
                                            .executes(ctx -> setMineTask(
                                                    ctx.getSource(),
                                                    unquote(StringArgumentType.getString(ctx, "name")),
                                                    IntegerArgumentType.getInteger(ctx, "radius")
                                            ))))
                            .then(CommandManager.literal("build")
                                    .then(CommandManager.literal("wall")
                                            .executes(ctx -> setBuildTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), "wall", 5, 3))
                                            .then(CommandManager.argument("length", IntegerArgumentType.integer(1, 20))
                                                    .then(CommandManager.argument("height", IntegerArgumentType.integer(1, 15))
                                                            .executes(ctx -> setBuildTask(
                                                                    ctx.getSource(),
                                                                    unquote(StringArgumentType.getString(ctx, "name")),
                                                                    "wall",
                                                                    IntegerArgumentType.getInteger(ctx, "length"),
                                                                    IntegerArgumentType.getInteger(ctx, "height")
                                                            )))))
                                    .then(CommandManager.literal("floor")
                                            .executes(ctx -> setBuildTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), "floor", 5, 5))
                                            .then(CommandManager.argument("width", IntegerArgumentType.integer(1, 20))
                                                    .then(CommandManager.argument("length", IntegerArgumentType.integer(1, 20))
                                                            .executes(ctx -> setBuildTask(
                                                                    ctx.getSource(),
                                                                    unquote(StringArgumentType.getString(ctx, "name")),
                                                                    "floor",
                                                                    IntegerArgumentType.getInteger(ctx, "width"),
                                                                    IntegerArgumentType.getInteger(ctx, "length")
                                                            )))))
                                    .then(CommandManager.literal("box")
                                            .executes(ctx -> setBuildTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), "box", 5, 5))
                                            .then(CommandManager.argument("size", IntegerArgumentType.integer(3, 15))
                                                    .executes(ctx -> {
                                                        int size = IntegerArgumentType.getInteger(ctx, "size");
                                                        return setBuildTask(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), "box", size, size);
                                                    }))))))
            .then(CommandManager.literal("chunkradius")
                    .then(CommandManager.argument("name", StringArgumentType.string())
                            .suggests(HelperCommands::suggestHelperNames)
                            .then(CommandManager.argument("radius", IntegerArgumentType.integer(1, 5))
                                    .executes(ctx -> setChunkRadius(
                                            ctx.getSource(),
                                            unquote(StringArgumentType.getString(ctx, "name")),
                                            IntegerArgumentType.getInteger(ctx, "radius")
                                    )))))
            .then(CommandManager.literal("raidpause")
                    .then(CommandManager.argument("name", StringArgumentType.string())
                            .suggests(HelperCommands::suggestHelperNames)
                            .then(CommandManager.argument("seconds", IntegerArgumentType.integer(5, 60))
                                    .executes(ctx -> setRaidPause(
                                            ctx.getSource(),
                                            unquote(StringArgumentType.getString(ctx, "name")),
                                            IntegerArgumentType.getInteger(ctx, "seconds")
                                    )))))
            .then(CommandManager.literal("xp")
                    .then(CommandManager.argument("name", StringArgumentType.string())
                            .suggests(HelperCommands::suggestHelperNames)
                            .executes(ctx -> showHelperXp(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name"))))
                            .then(CommandManager.literal("take")
                                    .executes(ctx -> takeHelperXp(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))))
            .then(CommandManager.literal("craft")
                    .then(CommandManager.argument("name", StringArgumentType.string())
                            .suggests(HelperCommands::suggestHelperNames)
                            .then(CommandManager.literal("scan")
                                    .executes(ctx -> craftScan(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("start")
                                    .executes(ctx -> craftStart(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("stop")
                                    .executes(ctx -> craftStop(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("once")
                                    .executes(ctx -> craftOnce(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("info")
                                    .executes(ctx -> showCraftInfo(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("clear")
                                    .executes(ctx -> clearCraftFilters(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                            .then(CommandManager.literal("radius")
                                    .then(CommandManager.argument("radius", IntegerArgumentType.integer(1, 12))
                                            .executes(ctx -> setCraftRadius(
                                                    ctx.getSource(),
                                                    unquote(StringArgumentType.getString(ctx, "name")),
                                                    IntegerArgumentType.getInteger(ctx, "radius")
                                            ))))
                            .then(CommandManager.literal("output")
                                    .then(CommandManager.literal("storage")
                                            .executes(ctx -> setCraftOutput(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), true)))
                                    .then(CommandManager.literal("inv")
                                            .executes(ctx -> setCraftOutput(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), false))))
                            .then(CommandManager.literal("input")
                                    .then(CommandManager.literal("any")
                                            .executes(ctx -> setCraftInputItem(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), null)))
                                    .then(CommandManager.literal("hand")
                                            .executes(ctx -> setCraftInputFromHand(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                    .then(CommandManager.argument("item", ItemStackArgumentType.itemStack(registryAccess))
                                            .executes(ctx -> setCraftInputItem(
                                                    ctx.getSource(),
                                                    unquote(StringArgumentType.getString(ctx, "name")),
                                                    ItemStackArgumentType.getItemStackArgument(ctx, "item").getItem()
                                            ))))
                            .then(CommandManager.literal("target")
                                    .then(CommandManager.literal("auto")
                                            .executes(ctx -> setCraftTargetItem(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")), null)))
                                    .then(CommandManager.literal("hand")
                                            .executes(ctx -> setCraftTargetFromHand(ctx.getSource(), unquote(StringArgumentType.getString(ctx, "name")))))
                                    .then(CommandManager.argument("item", ItemStackArgumentType.itemStack(registryAccess))
                                            .executes(ctx -> setCraftTargetItem(
                                                    ctx.getSource(),
                                                    unquote(StringArgumentType.getString(ctx, "name")),
                                                    ItemStackArgumentType.getItemStackArgument(ctx, "item").getItem()
                                            )))))));
}

private static int openSpawnMenu(ServerCommandSource source) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    if (!ServerPlayNetworking.canSend(player, HelperNetworking.OpenSpawnMenuS2CPayload.ID)) {
        source.sendError(Text.literal("Клиент не поддерживает меню выбора скина. Используйте /helper spawn <имя>"));
        return 0;
    }
    ServerPlayNetworking.send(player, new HelperNetworking.OpenSpawnMenuS2CPayload());
    return 1;
}

private static int openHelpersListPanel(ServerCommandSource source) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    if (!ServerPlayNetworking.canSend(player, HelperNetworking.HelperListS2CPayload.ID)) {
        source.sendError(Text.literal("Клиент не поддерживает меню списка помощников. Используйте /helper list"));
        return 0;
    }
    HelperNetworking.sendHelperList(player);
    return 1;
}

private static int listSkins(ServerCommandSource source) {
    List<HelperSkinRegistry.SkinEntry> skins = HelperSkinRegistry.getAll();
    if (skins.isEmpty()) {
        source.sendFeedback(() -> Text.literal("§7Дополнительные скины не найдены. Добавьте PNG в папку skins/ перед сборкой мода (сейчас доступен только Стив)."), false);
        return 1;
    }
    source.sendFeedback(() -> Text.literal("§b--- Доступные скины (" + skins.size() + ") ---"), false);
    for (HelperSkinRegistry.SkinEntry s : skins) {
        String model = s.slim() ? "slim" : "wide";
        source.sendFeedback(() -> Text.literal("§e" + s.name() + " §7(" + model + ")"), false);
    }
    source.sendFeedback(() -> Text.literal("§7Подсказка: §fH§7 — меню призыва, §fJ§7 — список всех помощников и их инвентарей."), false);
    return 1;
}

private static int spawnHelperCommand(ServerCommandSource source, String rawName) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    String cleanName = unquote(rawName);
    return spawnHelperInternal(
            source.getWorld(),
            player,
            cleanName,
            null,
            null,
            msg -> source.sendFeedback(() -> msg, false),
            source::sendError
    );
}

public static void spawnHelperFromPacket(ServerWorld world, ServerPlayerEntity player, String rawName, String skinId, boolean slim) {
    String cleanName = unquote(rawName);
    if (cleanName.isEmpty()) {
        HelperSkinRegistry.SkinEntry chosen = HelperSkinRegistry.resolveForSpawn("", skinId, slim);
        cleanName = HelperSkinRegistry.DEFAULT_ID.equals(chosen.id()) ? "Бот" : chosen.name();
    }
    spawnHelperInternal(
            world,
            player,
            cleanName,
            skinId,
            slim,
            msg -> player.sendMessage(msg, false),
            err -> player.sendMessage(Text.literal("§c").append(err), false)
    );
}

private static int spawnHelperInternal(
        ServerWorld world,
        ServerPlayerEntity player,
        String name,
        @Nullable String explicitSkinId,
        @Nullable Boolean explicitSlim,
        Consumer<Text> onSuccess,
        Consumer<Text> onError
) {
    if (name.isEmpty()) {
        onError.accept(Text.literal("Имя помощника не может быть пустым."));
        return 0;
    }
    if (name.length() > 32) {
        onError.accept(Text.literal("Имя помощника слишком длинное (макс. 32 символа)."));
        return 0;
    }
    if (findHelperByName(world, name) != null) {
        onError.accept(Text.literal("Помощник с именем '" + name + "' уже существует!"));
        return 0;
    }

    HelperEntity helper = HelperBotMod.HELPER_ENTITY_TYPE.create(world, SpawnReason.COMMAND);
    if (helper == null) {
        onError.accept(Text.literal("Не удалось создать помощника."));
        return 0;
    }

    HelperSkinRegistry.SkinEntry skin = HelperSkinRegistry.resolveForSpawn(name, explicitSkinId, explicitSlim);
    helper.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), player.getYaw(), 0.0f);
    helper.setCustomName(Text.literal(name));
    helper.setCustomNameVisible(true);
    helper.setSkin(skin.id(), skin.slim());
    helper.setHomePos(player.getBlockPos());
    helper.setFollowTarget(player.getUuid());
    world.spawnEntity(helper);
    HelperNetworking.syncSkinToPlayer(helper, player);
    HelperNetworking.syncSkinToTracking(helper);

    String modelLabel = skin.slim() ? "slim" : "wide";
    onSuccess.accept(Text.literal(
            "§aПомощник '§e" + name + "§a' создан! Скин: §b" + skin.name() + " §7(" + modelLabel + ")§a. ПКМ — открыть 100-слотовый инвентарь."
    ));
    return 1;
}

private static int setHelperSkin(ServerCommandSource source, String name, String skinQuery) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    HelperSkinRegistry.SkinEntry resolved = HelperSkinRegistry.resolveForSpawn(helper.getHelperLabel(), skinQuery, null);
    helper.setSkin(resolved.id(), resolved.slim());
    HelperNetworking.syncSkinToTracking(helper);
    if (source.getPlayer() != null) {
        HelperNetworking.syncSkinToPlayer(helper, source.getPlayer());
    }
    String modelLabel = resolved.slim() ? "slim" : "wide";
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fНовый скин: §b" + resolved.name() + " §7(" + modelLabel + ")"), false);
    return 1;
}

private static int giveAreaWand(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    HelperWandManager.giveWand(player, helper);
    source.sendFeedback(() -> Text.literal(
            "§a[" + helper.getHelperLabel() + "] §fВыдан разметчик! §eЛКМ§f по блоку = pos1, §eПКМ§f = pos2."
    ), false);
    return 1;
}

private static int setAreaBorder(ServerCommandSource source, String name, boolean enabled) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setShowAreaBorder(enabled);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fПодсветка границ области: " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), false);
    return 1;
}

private static int setAutoTorch(ServerCommandSource source, String name, boolean enabled) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setAutoTorch(enabled);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fАвтоустановка факелов: " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), false);
    return 1;
}

private static int setSealFluids(ServerCommandSource source, String name, boolean enabled) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setSealFluids(enabled);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fАвтозатыкание воды и лавы: " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), false);
    return 1;
}

private static int setToolDurability(ServerCommandSource source, String name, boolean enabled) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setToolDurability(enabled);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fИзнос инструментов (защита на 2 ед.): " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), false);
    return 1;
}

private static int setMineModeQuarry(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setMineModeQuarry();
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fРежим копки: §eКарьер (сверху вниз)"), false);
    return 1;
}

private static int setMineModeVein(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setMineModeVein();
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fРежим копки: §eЖилы целиком (Veinmining)"), false);
    return 1;
}

private static int setMineModeStair(ServerCommandSource source, String name, int targetY) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    ServerPlayerEntity player = source.getPlayer();
    Direction facing = player != null ? player.getHorizontalFacing() : helper.getHorizontalFacing();
    helper.setMineModeStair(targetY, facing);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fРежим копки: §eЛестница вниз до Y=" + targetY + " §7(" + facing.getId() + ")"), false);
    return 1;
}

private static int setMineModeTunnel(ServerCommandSource source, String name, int width, int height, int length) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    ServerPlayerEntity player = source.getPlayer();
    Direction facing = player != null ? player.getHorizontalFacing() : helper.getHorizontalFacing();
    helper.setMineModeTunnel(width, height, length, facing);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fРежим копки: §eТуннель " + width + "×" + height + ", длина " + length + " §7(" + facing.getId() + ")"), false);
    return 1;
}

private static int showMineModeInfo(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    String details = switch (helper.getMineMode()) {
        case "tunnel" -> "Туннель " + helper.getTunnelWidth() + "×" + helper.getTunnelHeight() + " (длина " + helper.getTunnelLength() + ", " + helper.getMineFacing().getId() + ")";
        case "stair" -> "Лестница вниз до Y=" + helper.getStairTargetY() + " (" + helper.getMineFacing().getId() + ")";
        case "vein" -> "Жилы целиком (Veinmining)";
        default -> "Карьер (сверху вниз)";
    };
    source.sendFeedback(() -> Text.literal(
            "§b[" + helper.getHelperLabel() + "] Режим: §e" + details
                    + "\n§7Факелы: " + (helper.isAutoTorch() ? "§aВКЛ" : "§cВЫКЛ")
                    + " §7| Жидкости: " + (helper.isSealFluids() ? "§aВКЛ" : "§cВЫКЛ")
                    + " §7| Износ (защита ≤2): " + (helper.isToolDurability() ? "§aВКЛ" : "§cВЫКЛ")
                    + "\n§7Белый список: §f" + helper.getMineFilter().size()
                    + " §7| Чёрный список: §f" + helper.getMineBlacklist().size()
    ), false);
    return 1;
}

private static int setDepositPos(ServerCommandSource source, String name, @Nullable BlockPos explicitPos) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    ServerWorld world = source.getWorld();
    BlockPos found = explicitPos;
    if (found == null) {
        BlockPos origin = BlockPos.ofFloored(source.getPosition());
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    BlockPos candidate = origin.add(dx, dy, dz);
                    BlockEntity be = world.getBlockEntity(candidate);
                    if (be instanceof Inventory) {
                        double d = candidate.getSquaredDistance(origin);
                        if (d < bestDistSq) {
                            bestDistSq = d;
                            found = candidate;
                        }
                    }
                }
            }
        }
        if (found == null) {
            source.sendError(Text.literal("Рядом нет сундука/бочки (в пределах 5 блоков). Встаньте ближе или укажите X Y Z."));
            return 0;
        }
    }
    final BlockPos finalPos = found;
    helper.setDepositPos(finalPos);
    String warn = (world.getBlockEntity(finalPos) instanceof Inventory) ? "" : " §e(Внимание: на этих координатах пока нет контейнера!)";
    source.sendFeedback(() -> Text.literal(
            "§a[" + helper.getHelperLabel() + "] §fСклад для выгрузки установлен: §e"
                    + finalPos.getX() + " " + finalPos.getY() + " " + finalPos.getZ() + " §7(автовыгрузка при ≥90/100)" + warn
    ), false);
    return 1;
}

private static int depositNow(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    if (helper.getDepositPos() == null) {
        source.sendError(Text.literal("Склад не задан! Сначала используйте /helper deposit " + quoteIfNeeded(name) + " set"));
        return 0;
    }
    helper.startDepositNow();
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fПошёл выгружать добычу на склад."), false);
    return 1;
}

private static int showDepositInfo(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    BlockPos dp = helper.getDepositPos();
    int used = helper.countUsedStorageSlots();
    if (dp == null) {
        source.sendFeedback(() -> Text.literal("§7[" + helper.getHelperLabel() + "] Склад не задан. Занято слотов: §e" + used + "/100"), false);
    } else {
        source.sendFeedback(() -> Text.literal(
                "§b[" + helper.getHelperLabel() + "] Склад: §e" + dp.getX() + " " + dp.getY() + " " + dp.getZ()
                        + " §7| Занято: §f" + used + "/100 §7(выгрузка при ≥" + HelperEntity.DEPOSIT_THRESHOLD + ")"
        ), false);
    }
    return 1;
}

private static int clearDepositPos(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.clearDepositPos();
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fАвтовыгрузка на склад отключена."), false);
    return 1;
}

private static int setArmorHidden(ServerCommandSource source, String name, boolean hidden) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setArmorHidden(hidden);
    HelperNetworking.syncSkinToTracking(helper);
    if (source.getPlayer() != null) {
        HelperNetworking.syncSkinToPlayer(helper, source.getPlayer());
    }
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fТекстура брони: " + (hidden ? "§cСКРЫТА" : "§aВИДНА")), false);
    return 1;
}

private static int toggleArmorHidden(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    return setArmorHidden(source, name, !helper.isArmorHidden());
}

private static int setAreaCorner(ServerCommandSource source, String name, int corner, @Nullable BlockPos explicitPos) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    BlockPos pos = explicitPos != null ? explicitPos : BlockPos.ofFloored(source.getPosition());
    if (corner == 1) {
        helper.setAreaPos1(pos);
    } else {
        helper.setAreaPos2(pos);
    }
    source.sendFeedback(() -> Text.literal(
            "§a[" + helper.getHelperLabel() + "] §fТочка pos" + corner + " установлена: §e"
                    + pos.getX() + " " + pos.getY() + " " + pos.getZ()
    ), false);
    if (helper.hasArea()) {
        showAreaInfo(source, name);
    }
    return 1;
}

private static int showAreaInfo(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    if (!helper.hasArea()) {
        source.sendFeedback(() -> Text.literal("§7[" + helper.getHelperLabel() + "] Область не задана (используется радиус копки)."), false);
        return 1;
    }
    BlockPos a = helper.getAreaPos1();
    BlockPos b = helper.getAreaPos2();
    int dx = Math.abs(a.getX() - b.getX()) + 1;
    int dy = Math.abs(a.getY() - b.getY()) + 1;
    int dz = Math.abs(a.getZ() - b.getZ()) + 1;
    long volume = (long) dx * dy * dz;
    source.sendFeedback(() -> Text.literal(
            "§b[" + helper.getHelperLabel() + "] Область: §e" + dx + "×" + dy + "×" + dz + " §7(" + volume + " блоков) "
                    + "§f[" + a.getX() + "," + a.getY() + "," + a.getZ() + "] → [" + b.getX() + "," + b.getY() + "," + b.getZ() + "]"
                    + " §7| Подсветка: " + (helper.isShowAreaBorder() ? "§aВКЛ" : "§cВЫКЛ")
    ), false);
    return 1;
}

private static int clearArea(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.clearArea();
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fОбласть копки сброшена — снова копает по радиусу."), false);
    return 1;
}

private static int openHelperInv(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    if (player.squaredDistanceTo(helper) > 144.0) {
        source.sendError(Text.literal("Подойдите ближе к помощнику (в пределах 12 блоков) или телепортируйте его через /helper tp " + quoteIfNeeded(name)));
        return 0;
    }
    helper.openInventoryScreen(player);
    return 1;
}

private static int listHelpers(ServerCommandSource source) {
    ServerWorld world = source.getWorld();
    List<? extends HelperEntity> helpers = world.getEntitiesByType(HelperBotMod.HELPER_ENTITY_TYPE, e -> true);

    if (helpers.isEmpty()) {
        source.sendFeedback(() -> Text.literal("§7В этом измерении нет активных помощников."), false);
        return 1;
    }

    source.sendFeedback(() -> Text.literal("§b--- Список помощников (" + helpers.size() + ") ---"), false);
    for (HelperEntity h : helpers) {
        BlockPos p = h.getBlockPos();
        HelperSkinRegistry.SkinEntry skin = HelperSkinRegistry.getById(h.getSkinId());
        String skinName = skin != null ? skin.name() : "Стив";
        source.sendFeedback(() -> Text.literal(
                "§e" + h.getHelperLabel() + " §7| §b" + skinName + " §7| §f" + h.getTask().getDisplayName()
                        + " §7| §a[" + p.getX() + ", " + p.getY() + ", " + p.getZ() + "]"
        ), false);
    }
    return 1;
}

private static int teleportHelper(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }

    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден в загруженных чанках."));
        return 0;
    }

    helper.requestTeleport(player.getX(), player.getY(), player.getZ());
    helper.setHomePos(player.getBlockPos());
    source.sendFeedback(() -> Text.literal("§aПомощник '§e" + name + "§a' телепортирован к вам."), false);
    return 1;
}

private static int removeHelper(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.discard();
    source.sendFeedback(() -> Text.literal("§cПомощник '§e" + name + "§c' удалён."), false);
    return 1;
}

private static int setAutoTeleport(ServerCommandSource source, String name, boolean enabled) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.setAutoTeleport(enabled);
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fАвто-телепорт при следовании: " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), false);
    return 1;
}

private static int addMineBlock(ServerCommandSource source, String name, Block block) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    Identifier id = Registries.BLOCK.getId(block);
    helper.addMineBlock(block);
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fДобавлен в белый список копки: §e" + id), false);
    return 1;
}

private static int addMineBlockFromHand(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    ItemStack hand = player.getMainHandStack();
    if (hand.isEmpty() || !(hand.getItem() instanceof BlockItem blockItem)) {
        source.sendError(Text.literal("Возьмите нужный блок в основную руку!"));
        return 0;
    }
    return addMineBlock(source, name, blockItem.getBlock());
}

private static int removeMineBlock(ServerCommandSource source, String name, Block block) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    Identifier id = Registries.BLOCK.getId(block);
    if (helper.removeMineBlock(block)) {
        source.sendFeedback(() -> Text.literal("§e[" + name + "] §fУбран из белого списка: §c" + id), false);
    } else {
        source.sendFeedback(() -> Text.literal("§7[" + name + "] Блока " + id + " не было в белом списке."), false);
    }
    return 1;
}

private static int clearMineBlocks(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.clearMineFilter();
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fБелый список очищен — копает все обычные блоки (кроме чёрного списка)."), false);
    return 1;
}

private static int listMineBlocks(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    Set<Identifier> filter = helper.getMineFilter();
    if (filter.isEmpty()) {
        source.sendFeedback(() -> Text.literal("§7[" + name + "] Белый список пуст (копает все обычные блоки)."), false);
    } else {
        source.sendFeedback(() -> Text.literal("§b[" + name + "] Белый список (" + filter.size() + "): §e" + filter), false);
    }
    return 1;
}

private static int addBlacklistBlock(ServerCommandSource source, String name, Block block) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    Identifier id = Registries.BLOCK.getId(block);
    helper.addMineBlacklistBlock(block);
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fДобавлен в чёрный список (не копать): §c" + id), false);
    return 1;
}

private static int addBlacklistFromHand(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    ItemStack hand = player.getMainHandStack();
    if (hand.isEmpty() || !(hand.getItem() instanceof BlockItem blockItem)) {
        source.sendError(Text.literal("Возьмите ненужный блок в основную руку!"));
        return 0;
    }
    return addBlacklistBlock(source, name, blockItem.getBlock());
}

private static int removeBlacklistBlock(ServerCommandSource source, String name, Block block) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    Identifier id = Registries.BLOCK.getId(block);
    if (helper.removeMineBlacklistBlock(block)) {
        source.sendFeedback(() -> Text.literal("§e[" + name + "] §fУбран из чёрного списка: §a" + id), false);
    } else {
        source.sendFeedback(() -> Text.literal("§7[" + name + "] Блока " + id + " не было в чёрном списке."), false);
    }
    return 1;
}

private static int clearBlacklist(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.clearMineBlacklist();
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fЧёрный список очищен."), false);
    return 1;
}

private static int listBlacklist(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    Set<Identifier> list = helper.getMineBlacklist();
    if (list.isEmpty()) {
        source.sendFeedback(() -> Text.literal("§7[" + name + "] Чёрный список пуст."), false);
    } else {
        source.sendFeedback(() -> Text.literal("§b[" + name + "] Чёрный список (" + list.size() + "): §c" + list), false);
    }
    return 1;
}

private static int setFollowTask(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }

    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.setFollowTarget(player.getUuid());
    helper.assignTask(HelperTask.FOLLOW, helper.getBlockPos());
    String tpState = helper.isAutoTeleport() ? "§aВКЛ" : "§cВЫКЛ";
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fТеперь следует за вами! Авто-телепорт: " + tpState), false);
    return 1;
}

private static int setSimpleTask(ServerCommandSource source, String name, HelperTask task) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.assignTask(task, helper.getBlockPos());
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fНазначено задание: §e" + task.getDisplayName()), false);
    return 1;
}

private static int setChunkRadius(ServerCommandSource source, String name, int radius) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.setChunkloadRadius(radius);
    int side = helper.getChunkloadRadius() * 2 + 1;
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fРадиус прогрузки: §e" + side + "×" + side + " §7чанков (r=" + helper.getChunkloadRadius() + ")"), false);
    return 1;
}

private static int setRaidPause(ServerCommandSource source, String name, int seconds) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.setRaidPauseSeconds(seconds);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fПауза между рейдами: §e" + helper.getRaidPauseSeconds() + " сек."), false);
    return 1;
}

private static int craftScan(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    HelperCraftManager.ScanReport rep = helper.refreshCraftScan(source.getWorld());
    source.sendFeedback(() -> Text.literal(
            "§b[" + helper.getHelperLabel() + "] Скан крафта (r=" + helper.getCraftRadius() + "): §fсундуков=§e"
                    + rep.containers().size() + "§f, предметов=§e" + rep.inputCandidates().size()
                    + "§f, рецептов=§a" + rep.targetCandidates().size()
    ), false);
    return 1;
}

private static int craftStart(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.assignTask(HelperTask.CRAFT, helper.getBlockPos());
    HelperCraftManager.ScanReport rep = helper.refreshCraftScan(source.getWorld());
    source.sendFeedback(() -> Text.literal(
            "§a[" + helper.getHelperLabel() + "] §fАвтокрафт запущен (сундуков: " + rep.containers().size()
                    + ", рецептов: " + rep.targetCandidates().size() + ")."
    ), false);
    return 1;
}

private static int craftStop(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    if (helper.getTask() == HelperTask.CRAFT) {
        helper.assignTask(HelperTask.IDLE, helper.getBlockPos());
    }
    source.sendFeedback(() -> Text.literal("§e[" + helper.getHelperLabel() + "] §fАвтокрафт остановлен."), false);
    return 1;
}

private static int craftOnce(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    HelperCraftManager.CraftExecutionResult res = helper.craftOnceNow(source.getWorld());
    String color = res.outcome() == HelperCraftManager.CraftOutcome.CRAFTED ? "§a" : "§e";
    source.sendFeedback(() -> Text.literal(color + "[" + helper.getHelperLabel() + "] " + res.message()), false);
    return 1;
}

private static int showCraftInfo(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    String inName = helper.getCraftInputItem() != null ? helper.getCraftInputItem().getName().getString() : "Любой";
    String outName = helper.getCraftTargetItem() != null ? helper.getCraftTargetItem().getName().getString() : "Авто";
    String dest = helper.isCraftToDeposit() ? "На склад (depositPos)" : "В инвентарь (100 слотов)";
    source.sendFeedback(() -> Text.literal(
            "§b[" + helper.getHelperLabel() + "] Крафт: §fрадус=§e" + helper.getCraftRadius()
                    + " §7| Вход: §f" + inName + " §7| Цель: §a" + outName
                    + "\n§7Выход: §f" + dest + " §7| Скрафчено всего: §e" + helper.getCraftTotalCrafted()
    ), false);
    return 1;
}

private static int clearCraftFilters(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setCraftInputItem(null);
    helper.setCraftTargetItem(null);
    helper.refreshCraftScan(source.getWorld());
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fФильтры крафта сброшены (Вход: Любой, Цель: Авто)."), false);
    return 1;
}

private static int setCraftRadius(ServerCommandSource source, String name, int radius) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setCraftRadius(radius);
    HelperCraftManager.ScanReport rep = helper.refreshCraftScan(source.getWorld());
    source.sendFeedback(() -> Text.literal(
            "§a[" + helper.getHelperLabel() + "] §fРадиус анализа сундуков: §e" + helper.getCraftRadius()
                    + " бл. §7(найдено сундуков: " + rep.containers().size() + ")"
    ), false);
    return 1;
}

private static int setCraftOutput(ServerCommandSource source, String name, boolean toDeposit) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setCraftToDeposit(toDeposit);
    String label = toDeposit ? "На склад (depositPos)" : "В инвентарь (100 слотов)";
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fКуда складывать крафт: §e" + label), false);
    return 1;
}

private static int setCraftInputItem(ServerCommandSource source, String name, @Nullable Item item) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setCraftInputItem(item);
    helper.refreshCraftScan(source.getWorld());
    String label = (item != null && item != Items.AIR) ? item.getName().getString() : "Любой";
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fВходной предмет крафта: §e" + label), false);
    return 1;
}

private static int setCraftInputFromHand(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    ItemStack hand = player.getMainHandStack();
    if (hand.isEmpty()) {
        source.sendError(Text.literal("Возьмите входной предмет в основную руку!"));
        return 0;
    }
    return setCraftInputItem(source, name, hand.getItem());
}

private static int setCraftTargetItem(ServerCommandSource source, String name, @Nullable Item item) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }
    helper.setCraftTargetItem(item);
    helper.refreshCraftScan(source.getWorld());
    String label = (item != null && item != Items.AIR) ? item.getName().getString() : "Авто";
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fЦель крафта: §a" + label), false);
    return 1;
}

private static int setCraftTargetFromHand(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    ItemStack hand = player.getMainHandStack();
    if (hand.isEmpty()) {
        source.sendError(Text.literal("Возьмите целевой предмет в основную руку!"));
        return 0;
    }
    return setCraftTargetItem(source, name, hand.getItem());
}

private static int showHelperXp(ServerCommandSource source, String name) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    int xp = helper.getStoredXp();
    source.sendFeedback(() -> Text.literal("§b[" + helper.getHelperLabel() + "] §fНакоплено опыта: §a" + xp + " §7(забрать: /helper xp " + quoteIfNeeded(name) + " take)"), false);
    return 1;
}

private static int takeHelperXp(ServerCommandSource source, String name) {
    ServerPlayerEntity player = source.getPlayer();
    if (player == null) {
        source.sendError(Text.literal("Эту команду может вызывать только игрок."));
        return 0;
    }
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    int xp = helper.takeStoredXp();
    if (xp <= 0) {
        source.sendFeedback(() -> Text.literal("§7[" + helper.getHelperLabel() + "] У помощника пока нет накопленного опыта."), false);
        return 1;
    }
    player.addExperience(xp);
    source.sendFeedback(() -> Text.literal("§a[" + helper.getHelperLabel() + "] §fПередано опыта: §e" + xp), false);
    return 1;
}

private static int setMineTask(ServerCommandSource source, String name, int radius) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    helper.setMineRadius(radius);
    helper.assignTask(HelperTask.MINE, helper.getBlockPos());
    String filterInfo = helper.getMineFilter().isEmpty()
            ? "все обычные блоки"
            : "только выбранные блоки (" + helper.getMineFilter().size() + " шт.)";
    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fНачал копку (радиус " + radius + ", " + filterInfo + "). Добычу складывает в свой инвентарь."), false);
    return 1;
}

private static int setBuildTask(ServerCommandSource source, String name, String shape, int p1, int p2) {
    HelperEntity helper = findHelperByName(source.getWorld(), name);
    if (helper == null) {
        source.sendError(Text.literal("Помощник '" + name + "' не найден."));
        return 0;
    }

    ServerPlayerEntity player = source.getPlayer();
    Direction facing = player != null ? player.getHorizontalFacing() : helper.getHorizontalFacing();
    helper.setHomePos(helper.getBlockPos());
    helper.configureBuild(shape, p1, p2, facing);
    helper.assignTask(HelperTask.BUILD, helper.getBlockPos());

    source.sendFeedback(() -> Text.literal("§a[" + name + "] §fНачал строительство (" + shape + " " + p1 + "x" + p2 + "). Положите блоки ему в инвентарь (ПКМ)!"), false);
    return 1;
}

    private static CompletableFuture<Suggestions> suggestHelperNames(CommandContext<ServerCommandSource> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        List<? extends HelperEntity> helpers = ctx.getSource().getWorld().getEntitiesByType(HelperBotMod.HELPER_ENTITY_TYPE, e -> true);
        for (HelperEntity h : helpers) {
            if (h.getCustomName() != null) {
                String raw = h.getCustomName().getString();
                String quoted = quoteIfNeeded(raw);
                if (raw.toLowerCase(Locale.ROOT).startsWith(remaining) || quoted.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(quoted);
                }
            }
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestRawSkinNames(CommandContext<ServerCommandSource> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (HelperSkinRegistry.SkinEntry s : HelperSkinRegistry.getAll()) {
            if (s.name().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(s.name());
            }
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestRawSkinChoices(CommandContext<ServerCommandSource> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        if ("auto".startsWith(remaining)) {
            builder.suggest("auto");
        }
        if ("default".startsWith(remaining)) {
            builder.suggest("default");
        }
        for (HelperSkinRegistry.SkinEntry s : HelperSkinRegistry.getAll()) {
            if (s.name().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(s.name());
            }
        }
        return builder.buildFuture();
    }

    private static String unquote(String input) {
        if (input == null) {
            return "";
        }
        String s = input.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return s;
    }

    private static String quoteIfNeeded(String value) {
        boolean needsQuotes = value.isEmpty();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean allowed = (c >= '0' && c <= '9')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || c == '_' || c == '-' || c == '.' || c == '+';
            if (!allowed) {
                needsQuotes = true;
                break;
            }
        }
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static HelperEntity findHelperByName(ServerWorld world, String name) {
        String target = HelperSkinRegistry.normalizeExact(name);
        List<? extends HelperEntity> helpers = world.getEntitiesByType(HelperBotMod.HELPER_ENTITY_TYPE, e -> true);
        for (HelperEntity h : helpers) {
            if (h.getCustomName() != null && HelperSkinRegistry.normalizeExact(h.getCustomName().getString()).equals(target)) {
                return h;
            }
        }
        return null;
    }
}
