package com.helperbot.command;

import com.helperbot.HelperBotMod;
import com.helperbot.entity.HelperEntity;
import com.helperbot.skin.HelperSkinRegistry;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class HelperWandManager {
    private static final String WAND_PREFIX = "Разметчик области: ";

    private HelperWandManager() {
    }

    public static void register() {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (hand != Hand.MAIN_HAND || player.isSpectator()) {
                return ActionResult.PASS;
            }
            String helperName = getBoundHelperName(player.getStackInHand(hand));
            if (helperName == null) {
                return ActionResult.PASS;
            }
            if (world.isClient()) {
                return ActionResult.SUCCESS;
            }
            if (world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity sp) {
                setCorner(serverWorld, sp, helperName, 1, pos);
            }
            return ActionResult.SUCCESS;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (hand != Hand.MAIN_HAND || player.isSpectator()) {
                return ActionResult.PASS;
            }
            String helperName = getBoundHelperName(player.getStackInHand(hand));
            if (helperName == null) {
                return ActionResult.PASS;
            }
            if (world.isClient()) {
                return ActionResult.SUCCESS;
            }
            if (world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity sp) {
                setCorner(serverWorld, sp, helperName, 2, hitResult.getBlockPos());
            }
            return ActionResult.SUCCESS;
        });
    }

    public static void giveWand(ServerPlayerEntity player, HelperEntity helper) {
        ItemStack wand = new ItemStack(Items.STICK);
        wand.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§b" + WAND_PREFIX + helper.getHelperLabel()));
        wand.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        if (!player.getInventory().insertStack(wand)) {
            player.dropItem(wand, false);
        }
    }

    @Nullable
    private static String getBoundHelperName(ItemStack stack) {
        if (stack.isEmpty() || !stack.isOf(Items.STICK)) {
            return null;
        }
        Text customName = stack.get(DataComponentTypes.CUSTOM_NAME);
        if (customName == null) {
            return null;
        }
        String plain = Formatting.strip(customName.getString());
        if (plain == null || !plain.startsWith(WAND_PREFIX)) {
            return null;
        }
        String name = plain.substring(WAND_PREFIX.length()).trim();
        return name.isEmpty() ? null : name;
    }

    private static void setCorner(ServerWorld world, ServerPlayerEntity player, String helperName, int corner, BlockPos pos) {
        String target = HelperSkinRegistry.normalizeExact(helperName);
        List<? extends HelperEntity> helpers = world.getEntitiesByType(HelperBotMod.HELPER_ENTITY_TYPE, e -> true);
        HelperEntity found = null;
        for (HelperEntity h : helpers) {
            if (h.getCustomName() != null && HelperSkinRegistry.normalizeExact(h.getCustomName().getString()).equals(target)) {
                found = h;
                break;
            }
        }
        if (found == null) {
            player.sendMessage(Text.literal("§cПомощник '" + helperName + "' не найден в загруженных чанках этого измерения."), false);
            return;
        }
        if (corner == 1) {
            found.setAreaPos1(pos);
        } else {
            found.setAreaPos2(pos);
        }
        String extra = "";
        if (found.hasArea()) {
            BlockPos a = found.getAreaPos1();
            BlockPos b = found.getAreaPos2();
            int dx = Math.abs(a.getX() - b.getX()) + 1;
            int dy = Math.abs(a.getY() - b.getY()) + 1;
            int dz = Math.abs(a.getZ() - b.getZ()) + 1;
            extra = " §7| Размер: §b" + dx + "×" + dy + "×" + dz + " (" + ((long) dx * dy * dz) + " бл.)";
        }
        player.sendMessage(Text.literal(
                "§a[" + found.getHelperLabel() + "] §fpos" + corner + " = §e"
                        + pos.getX() + " " + pos.getY() + " " + pos.getZ() + extra
        ), true);
    }
}
