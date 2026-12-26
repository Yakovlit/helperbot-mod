package com.helperbot.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class HelperMiningAI {
    private static final int SOFT_SKIP_TICKS = 300;   // 15 сек (1–2 неудачи)
    private static final int HARD_SKIP_TICKS = 6000;  // 5 мин (3+ неудачи)
    private static final int MAX_FAILS_BEFORE_HARD = 3;
    private static final int MAX_TARGET_ATTEMPT_TICKS = 90; // 4.5 сек без прогресса
    private static final int MAX_BOTTLES_PER_BURST = 16;

    private final Map<BlockPos, Long> skippedBlocks = new HashMap<>();
    private final Map<BlockPos, Integer> failCounts = new HashMap<>();

    @Nullable
    private BlockPos currentTarget = null;
    private int targetAttemptTicks = 0;
    private int lastProgressTickCheck = 0;

    public void clearSkipped() {
        this.skippedBlocks.clear();
        this.failCounts.clear();
        this.currentTarget = null;
        this.targetAttemptTicks = 0;
    }

    @Nullable
    public BlockPos getCurrentTarget() {
        return this.currentTarget;
    }

    public void clearCurrentTarget() {
        this.currentTarget = null;
        this.targetAttemptTicks = 0;
    }

    public void recordProgress() {
        this.targetAttemptTicks = 0;
        this.lastProgressTickCheck = 0;
    }

    public void skipBlock(ServerWorld world, BlockPos pos) {
        BlockPos imm = pos.toImmutable();
        int fails = this.failCounts.merge(imm, 1, Integer::sum);
        long duration = fails >= MAX_FAILS_BEFORE_HARD ? HARD_SKIP_TICKS : SOFT_SKIP_TICKS;
        this.skippedBlocks.put(imm, world.getTime() + duration);
        if (imm.equals(this.currentTarget)) {
            clearCurrentTarget();
        }
    }

    public boolean isSkipped(ServerWorld world, BlockPos pos) {
        Long until = this.skippedBlocks.get(pos);
        if (until == null) {
            return false;
        }
        if (world.getTime() >= until) {
            this.skippedBlocks.remove(pos);
            return false;
        }
        return true;
    }

    public boolean isHardSkipped(ServerWorld world, BlockPos pos) {
        return isSkipped(world, pos) && this.failCounts.getOrDefault(pos, 0) >= MAX_FAILS_BEFORE_HARD;
    }

    public void pruneExpiredSkips(ServerWorld world) {
        long now = world.getTime();
        Iterator<Map.Entry<BlockPos, Long>> it = this.skippedBlocks.entrySet().iterator();
        while (it.hasNext()) {
            if (now >= it.next().getValue()) {
                it.remove();
            }
        }
    }

    public boolean hasSoftSkippedBlocks(ServerWorld world) {
        pruneExpiredSkips(world);
        for (BlockPos pos : this.skippedBlocks.keySet()) {
            if (this.failCounts.getOrDefault(pos, 0) < MAX_FAILS_BEFORE_HARD) {
                return true;
            }
        }
        return false;
    }

    /**
     * Снимает мягкий пропуск с блока с наименьшим оставшимся временем,
     * чтобы бот не завершал работу раньше времени, пока есть доступные блоки.
     */
    @Nullable
    public BlockPos releaseSoonestSoftSkip(ServerWorld world, List<BlockPos> cache, boolean oresOnly, HelperEntity helper) {
        pruneExpiredSkips(world);
        BlockPos best = null;
        long earliest = Long.MAX_VALUE;
        for (int i = cache.size() - 1; i >= 0; i--) {
            BlockPos pos = cache.get(i);
            if (!world.isInBuildLimit(pos) || !helper.isMineableForMode(world, pos, oresOnly)) {
                cache.remove(i);
                this.skippedBlocks.remove(pos);
                continue;
            }
            if (this.failCounts.getOrDefault(pos, 0) >= MAX_FAILS_BEFORE_HARD) {
                continue;
            }
            Long until = this.skippedBlocks.get(pos);
            if (until != null && until < earliest) {
                earliest = until;
                best = pos;
            }
        }
        if (best != null) {
            this.skippedBlocks.remove(best);
            this.currentTarget = best.toImmutable();
            this.targetAttemptTicks = 0;
        }
        return best;
    }

    // ==================== ПОЧИНКА И ОПЫТ ====================

    public int getRemainingDurability(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageable()) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, stack.getMaxDamage() - stack.getDamage());
    }

    public boolean hasMending(ServerWorld world, ItemStack stack) {
        return !stack.isEmpty()
                && stack.isDamageable()
                && getEnchantmentLevel(world, stack, Enchantments.MENDING) > 0;
    }

    public boolean isLowMendingTool(ServerWorld world, ItemStack stack) {
        if (!hasMending(world, stack)) {
            return false;
        }
        int rem = getRemainingDurability(stack);
        int threshold = Math.max(15, stack.getMaxDamage() / 4);
        return rem <= threshold;
    }

    public boolean needsMendingXp(ServerWorld world, HelperEntity helper) {
        if (isLowMendingTool(world, helper.getMainHandStack())) {
            return true;
        }
        Inventory storage = helper.getStorage();
        for (int i = 0; i < storage.size(); i++) {
            ItemStack st = storage.getStack(i);
            if (!st.isEmpty() && st.isDamageable() && isLowMendingTool(world, st)) {
                return true;
            }
        }
        return false;
    }

    public int repairSingleStackMending(ServerWorld world, ItemStack stack, int availableXp) {
        if (availableXp <= 0 || stack.isEmpty() || !stack.isDamageable() || stack.getDamage() <= 0) {
            return 0;
        }
        if (getEnchantmentLevel(world, stack, Enchantments.MENDING) <= 0) {
            return 0;
        }
        int currentDamage = stack.getDamage();
        int actualRepair = Math.min(currentDamage, availableXp * 2);
        if (actualRepair <= 0) {
            return 0;
        }
        int xpCost = (actualRepair + 1) / 2;
        stack.setDamage(currentDamage - actualRepair);
        return xpCost;
    }

    public int repairAllMendingGear(ServerWorld world, HelperEntity helper, int xp) {
        int remaining = xp;
        Inventory storage = helper.getStorage();

        if (remaining > 0) {
            remaining -= repairSingleStackMending(world, helper.getMainHandStack(), remaining);
        }

        boolean storageChanged = false;
        for (int i = 0; i < storage.size() && remaining > 0; i++) {
            ItemStack st = storage.getStack(i);
            if (isLowMendingTool(world, st)) {
                int used = repairSingleStackMending(world, st, remaining);
                if (used > 0) {
                    remaining -= used;
                    storageChanged = true;
                }
            }
        }

        for (EquipmentSlot slot : HelperEquipmentInventory.SLOTS) {
            if (slot == EquipmentSlot.MAINHAND || remaining <= 0) {
                continue;
            }
            remaining -= repairSingleStackMending(world, helper.getEquippedStack(slot), remaining);
        }

        for (int i = 0; i < storage.size() && remaining > 0; i++) {
            int used = repairSingleStackMending(world, storage.getStack(i), remaining);
            if (used > 0) {
                remaining -= used;
                storageChanged = true;
            }
        }

        if (storageChanged) {
            storage.markDirty();
        }
        return remaining;
    }

    public boolean tryMendToolNow(ServerWorld world, HelperEntity helper, ItemStack tool, boolean emergency) {
        if (!hasMending(world, tool) || tool.getDamage() <= 0) {
            return false;
        }
        int before = tool.getDamage();
        int targetDamage = emergency ? Math.min(before, (int) Math.floor(tool.getMaxDamage() * 0.15)) : 0;

        int pool = helper.takeStoredXp();
        if (pool > 0) {
            pool -= repairSingleStackMending(world, tool, pool);
        }

        if (tool.getDamage() > targetDamage) {
            Box wideBox = helper.getBoundingBox().expand(10.0, 6.0, 10.0);
            List<ExperienceOrbEntity> orbs = world.getEntitiesByClass(
                    ExperienceOrbEntity.class,
                    wideBox,
                    orb -> orb.isAlive() && !orb.isRemoved()
            );
            for (ExperienceOrbEntity orb : orbs) {
                pool += Math.max(1, orb.getValue());
                orb.discard();
            }
            if (pool > 0) {
                pool -= repairSingleStackMending(world, tool, pool);
            }
        }

        int lowThreshold = Math.max(15, tool.getMaxDamage() / 4);
        boolean shouldUseBottles = emergency || getRemainingDurability(tool) <= lowThreshold;
        int bottlesUsed = 0;
        while (shouldUseBottles && tool.getDamage() > targetDamage && bottlesUsed < MAX_BOTTLES_PER_BURST) {
            if (!consumeOneXpBottle(world, helper)) {
                break;
            }
            bottlesUsed++;
            int bottleXp = 3 + world.getRandom().nextInt(5) + world.getRandom().nextInt(5);
            pool += bottleXp;
            pool -= repairSingleStackMending(world, tool, pool);
        }

        if (pool > 0) {
            helper.addExperienceAndMend(world, pool);
        }

        if (bottlesUsed > 0) {
            helper.playVanillaSound(world, "entity.experience_bottle.throw", 0.5f, 0.9f + world.getRandom().nextFloat() * 0.2f);
            helper.playVanillaSound(world, "entity.experience_orb.pickup", 0.35f, 0.75f + world.getRandom().nextFloat() * 0.3f);
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, helper.getX(), helper.getY() + 1.3, helper.getZ(), 6, 0.35, 0.35, 0.35, 0.05);
        } else if (tool.getDamage() < before) {
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, helper.getX(), helper.getY() + 1.2, helper.getZ(), 3, 0.25, 0.25, 0.25, 0.05);
        }

        return tool.getDamage() < before;
    }

    private boolean consumeOneXpBottle(ServerWorld world, HelperEntity helper) {
        Inventory storage = helper.getStorage();
        for (int i = 0; i < storage.size(); i++) {
            ItemStack st = storage.getStack(i);
            if (!st.isEmpty() && st.isOf(Items.EXPERIENCE_BOTTLE)) {
                st.decrement(1);
                if (st.isEmpty()) {
                    storage.setStack(i, ItemStack.EMPTY);
                }
                storage.markDirty();
                return true;
            }
        }
        BlockPos origin = helper.getBlockPos();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    BlockEntity be = world.getBlockEntity(origin.add(dx, dy, dz));
                    if (be instanceof Inventory inv) {
                        for (int i = 0; i < inv.size(); i++) {
                            ItemStack st = inv.getStack(i);
                            if (!st.isEmpty() && st.isOf(Items.EXPERIENCE_BOTTLE)) {
                                st.decrement(1);
                                if (st.isEmpty()) {
                                    inv.setStack(i, ItemStack.EMPTY);
                                }
                                inv.markDirty();
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    public boolean shouldConsumeDurability(ServerWorld world, ItemStack tool) {
        if (tool.isEmpty() || !tool.isDamageable()) {
            return false;
        }
        int unbreaking = getEnchantmentLevel(world, tool, Enchantments.UNBREAKING);
        if (unbreaking <= 0) {
            return true;
        }
        return world.getRandom().nextInt(unbreaking + 1) == 0;
    }

    public int getBlockXpDrop(ServerWorld world, BlockState state, ItemStack tool) {
        if (!tool.isEmpty() && getEnchantmentLevel(world, tool, Enchantments.SILK_TOUCH) > 0) {
            return 0;
        }
        String path = Registries.BLOCK.getId(state.getBlock()).getPath();
        return switch (path) {
            case "coal_ore", "deepslate_coal_ore" -> world.getRandom().nextBetween(0, 2);
            case "diamond_ore", "deepslate_diamond_ore",
                 "emerald_ore", "deepslate_emerald_ore" -> world.getRandom().nextBetween(3, 7);
            case "lapis_ore", "deepslate_lapis_ore",
                 "nether_quartz_ore" -> world.getRandom().nextBetween(2, 5);
            case "redstone_ore", "deepslate_redstone_ore" -> world.getRandom().nextBetween(1, 5);
            case "nether_gold_ore" -> world.getRandom().nextBetween(0, 1);
            case "sculk" -> 1;
            case "spawner" -> world.getRandom().nextBetween(15, 43);
            default -> 0;
        };
    }

    public boolean isXpDroppingOre(Identifier id) {
        String path = id.getPath();
        return path.equals("coal_ore") || path.equals("deepslate_coal_ore")
                || path.equals("diamond_ore") || path.equals("deepslate_diamond_ore")
                || path.equals("emerald_ore") || path.equals("deepslate_emerald_ore")
                || path.equals("lapis_ore") || path.equals("deepslate_lapis_ore")
                || path.equals("nether_quartz_ore")
                || path.equals("redstone_ore") || path.equals("deepslate_redstone_ore")
                || path.equals("nether_gold_ore")
                || path.equals("sculk");
    }

    public boolean isFortuneOre(Identifier id) {
        String path = id.getPath();
        return path.endsWith("_ore") && !path.contains("ancient_debris");
    }

    public boolean isSilkTouchPreferred(Identifier id) {
        String path = id.getPath();
        return path.contains("glass")
                || path.equals("ice") || path.equals("packed_ice") || path.equals("blue_ice")
                || path.equals("glowstone")
                || path.equals("sea_lantern")
                || path.equals("ender_chest")
                || path.equals("bookshelf")
                || path.equals("amethyst_cluster")
                || path.equals("gilded_blackstone");
    }

    // ==================== ВЫБОР ИНСТРУМЕНТА И СКОРОСТЬ ====================

    public boolean isToolUsable(ServerWorld world, HelperEntity helper, ItemStack stack) {
        if (!helper.isToolDurability() || stack.isEmpty() || !stack.isDamageable()) {
            return true;
        }
        return getRemainingDurability(stack) > 2;
    }

    public float getSmartToolScore(ServerWorld world, HelperEntity helper, ItemStack stack, BlockState state) {
        if (stack.isEmpty()) {
            return 0.0f;
        }
        if (!isToolUsable(world, helper, stack)) {
            return -1000.0f;
        }

        float baseSpeed = stack.getMiningSpeedMultiplier(state);
        boolean suitable = stack.isSuitableFor(state);
        float score = suitable ? (baseSpeed + 1000.0f) : (baseSpeed > 1.0f ? baseSpeed : 0.0f);
        if (score <= 0.0f) {
            return 0.0f;
        }

        int efficiency = getEnchantmentLevel(world, stack, Enchantments.EFFICIENCY);
        int fortune = getEnchantmentLevel(world, stack, Enchantments.FORTUNE);
        int silkTouch = getEnchantmentLevel(world, stack, Enchantments.SILK_TOUCH);
        int unbreaking = getEnchantmentLevel(world, stack, Enchantments.UNBREAKING);
        int mending = getEnchantmentLevel(world, stack, Enchantments.MENDING);

        if (efficiency > 0 && baseSpeed > 1.0f) {
            score += (efficiency * efficiency + 1);
        }

        Identifier blockId = Registries.BLOCK.getId(state.getBlock());
        boolean needMendingXp = needsMendingXp(world, helper);

        if (isSilkTouchPreferred(blockId)) {
            if (silkTouch > 0) {
                score += 250.0f;
            }
        } else if (isFortuneOre(blockId)) {
            if (needMendingXp && isXpDroppingOre(blockId) && silkTouch > 0) {
                score -= 250.0f;
            } else if (fortune > 0) {
                score += fortune * 40.0f;
            }
        }

        score += unbreaking * 6.0f;
        if (mending > 0) {
            score += 12.0f;
        }

        if (stack.isDamageable()) {
            float ratio = (float) getRemainingDurability(stack) / Math.max(1, stack.getMaxDamage());
            if (ratio < 0.10f) {
                score -= 25.0f;
            } else {
                score += ratio * 3.0f;
            }
        }

        return score;
    }

    public void equipBestTool(ServerWorld world, HelperEntity helper, BlockState state) {
        ItemStack inHand = helper.getMainHandStack();
        if (isLowMendingTool(world, inHand)) {
            tryMendToolNow(world, helper, inHand, false);
        }

        float currentScore = getSmartToolScore(world, helper, inHand, state);
        int bestSlot = -1;
        float bestScore = currentScore;

        Inventory storage = helper.getStorage();
        for (int i = 0; i < storage.size(); i++) {
            ItemStack candidate = storage.getStack(i);
            float score = getSmartToolScore(world, helper, candidate, state);
            if (score > bestScore + 0.05f) {
                bestScore = score;
                bestSlot = i;
            }
        }

        if (bestSlot >= 0) {
            helper.swapMainHandWithStorage(bestSlot);
        }
    }

    public boolean protectAndMendMainHand(ServerWorld world, HelperEntity helper) {
        ItemStack held = helper.getMainHandStack();
        if (!helper.isToolDurability() || held.isEmpty() || !held.isDamageable()) {
            return true;
        }

        if (isLowMendingTool(world, held)) {
            tryMendToolNow(world, helper, held, getRemainingDurability(held) <= 2);
        }

        if (getRemainingDurability(held) > 2) {
            return true;
        }

        int emptySlot = helper.findEmptyStorageSlot();
        if (emptySlot >= 0) {
            boolean hadMending = hasMending(world, held);
            helper.swapMainHandWithStorage(emptySlot);
            String msg = hadMending
                    ? "Инструмент с Починкой у " + helper.getHelperLabel() + " сохранён (≤2 прочн., нужен опыт/пузырьки)!"
                    : "Инструмент у " + helper.getHelperLabel() + " почти сломан (≤2 прочности) — сохранён в инвентаре!";
            helper.notifyNearbyPlayers(world, msg);
            return true;
        }

        helper.notifyNearbyPlayers(world, "Инструмент у " + helper.getHelperLabel() + " почти сломан (≤2 прочности), а инвентарь полон — копка остановлена!");
        helper.assignTask(HelperTask.IDLE, helper.getBlockPos());
        return false;
    }

    public int computeBreakCooldownTicks(ServerWorld world, HelperEntity helper, BlockState state, ItemStack tool) {
        float hardness = state.getHardness(world, helper.getBlockPos());
        if (hardness <= 0.0f) {
            return 2;
        }

        float speed = tool.isEmpty() ? 1.0f : tool.getMiningSpeedMultiplier(state);
        if (speed > 1.0f && !tool.isEmpty()) {
            int efficiency = getEnchantmentLevel(world, tool, Enchantments.EFFICIENCY);
            if (efficiency > 0) {
                speed += (efficiency * efficiency + 1);
            }
        }

        StatusEffectInstance haste = helper.getStatusEffect(StatusEffects.HASTE);
        if (haste != null) {
            speed *= (1.0f + 0.2f * (haste.getAmplifier() + 1));
        }
        StatusEffectInstance fatigue = helper.getStatusEffect(StatusEffects.MINING_FATIGUE);
        if (fatigue != null) {
            float mult = switch (fatigue.getAmplifier()) {
                case 0 -> 0.3f;
                case 1 -> 0.09f;
                case 2 -> 0.0027f;
                default -> 0.00081f;
            };
            speed *= mult;
        }

        if (helper.isSubmergedInWater()) {
            speed *= 0.35f;
        }
        if (!helper.isOnGround()) {
            speed *= 0.5f;
        }

        boolean suitable = !state.isToolRequired() || (!tool.isEmpty() && tool.isSuitableFor(state));
        float damagePerTick = speed / hardness / (suitable ? 30.0f : 100.0f);
        if (damagePerTick >= 1.0f) {
            return 2;
        }
        int ticks = (int) Math.ceil(1.0f / Math.max(0.01f, damagePerTick));
        return Math.max(2, Math.min(60, ticks));
    }

    // ==================== УМНЫЙ ВЫБОР И УДЕРЖАНИЕ ЦЕЛИ ====================

    public boolean isSafeToBreak(ServerWorld world, HelperEntity helper, BlockPos pos) {
        BlockPos feet = helper.getBlockPos();
        if (pos.equals(feet.down())) {
            for (int depth = 1; depth <= 5; depth++) {
                BlockPos below = pos.down(depth);
                if (!world.isInBuildLimit(below)) {
                    return false;
                }
                if (world.getFluidState(below).isIn(FluidTags.LAVA)) {
                    return false;
                }
                if (!world.getBlockState(below).getCollisionShape(world, below).isEmpty()) {
                    return depth <= 4;
                }
            }
            return false;
        }
        return true;
    }

    public boolean hasExposedFace(ServerWorld world, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos n = pos.offset(dir);
            if (world.isInBuildLimit(n)
                    && world.getBlockState(n).getCollisionShape(world, n).isEmpty()
                    && world.getFluidState(n).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public BlockPos pickSmartBlockFromCache(
            ServerWorld world,
            HelperEntity helper,
            List<BlockPos> cache,
            boolean oresOnly
    ) {
        pruneExpiredSkips(world);

        // 1. Сначала удерживаем текущую цель, чтобы бот не метался между блоками
        if (this.currentTarget != null) {
            BlockPos cur = this.currentTarget;
            if (world.isInBuildLimit(cur)
                    && helper.isMineableForMode(world, cur, oresOnly)
                    && !isSkipped(world, cur)
                    && isSafeToBreak(world, helper, cur)
                    && helper.squaredDistanceTo(Vec3d.ofCenter(cur)) <= 256.0) {
                return cur;
            }
            clearCurrentTarget();
        }

        boolean needXp = needsMendingXp(world, helper);
        BlockPos feet = helper.getBlockPos();

        BlockPos best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = cache.size() - 1; i >= 0; i--) {
            BlockPos pos = cache.get(i);
            if (!world.isInBuildLimit(pos) || !helper.isMineableForMode(world, pos, oresOnly)) {
                cache.remove(i);
                this.skippedBlocks.remove(pos);
                this.failCounts.remove(pos);
                continue;
            }
            if (isSkipped(world, pos) || !isSafeToBreak(world, helper, pos)) {
                continue;
            }

            double distSq = helper.squaredDistanceTo(Vec3d.ofCenter(pos));
            double score = -distSq;

            int dy = Math.abs(pos.getY() - feet.getY());
            if (dy <= 1) {
                score += 22.0;
            } else {
                score -= dy * 4.5;
            }

            if (pos.equals(feet.down())) {
                score -= 65.0;
            }

            if (hasExposedFace(world, pos)) {
                score += 14.0;
            }

            if (needXp) {
                Identifier id = Registries.BLOCK.getId(world.getBlockState(pos).getBlock());
                if (isXpDroppingOre(id)) {
                    score += 85.0;
                }
            }

            if (score > bestScore) {
                bestScore = score;
                best = pos;
            }
        }

        if (best != null) {
            this.currentTarget = best.toImmutable();
            this.targetAttemptTicks = 0;
        }
        return best;
    }

    // ==================== ЖИДКОСТИ И ФАКЕЛЫ ====================

    public boolean sealNearbyFluidsSmart(ServerWorld world, HelperEntity helper, BlockPos targetPos) {
        BlockPos feet = helper.getBlockPos();
        BlockPos head = feet.up();
        BlockPos chosenFluid = null;
        boolean chosenIsLava = false;

        for (Direction dir : Direction.values()) {
            BlockPos neighbor = targetPos.offset(dir);
            if (!world.isInBuildLimit(neighbor) || neighbor.equals(feet) || neighbor.equals(head)) {
                continue;
            }
            if (world.getFluidState(neighbor).isEmpty()) {
                continue;
            }
            boolean isLava = world.getFluidState(neighbor).isIn(FluidTags.LAVA);
            if (chosenFluid == null || (isLava && !chosenIsLava)) {
                chosenFluid = neighbor;
                chosenIsLava = isLava;
            }
        }

        if (chosenFluid == null) {
            return false;
        }
        int fillerSlot = helper.findFillerBlockSlot();
        if (fillerSlot < 0) {
            return false;
        }
        ItemStack filler = helper.getStorage().getStack(fillerSlot);
        if (filler.getItem() instanceof BlockItem blockItem) {
            BlockState fillState = blockItem.getBlock().getDefaultState();
            world.setBlockState(chosenFluid, fillState);
            BlockSoundGroup sg = fillState.getSoundGroup();
            world.playSound(helper, chosenFluid, sg.getPlaceSound(), SoundCategory.BLOCKS, 0.7f, 1.0f);
            helper.swingHand(Hand.MAIN_HAND);
            filler.decrement(1);
            if (filler.isEmpty()) {
                helper.getStorage().setStack(fillerSlot, ItemStack.EMPTY);
            }
            helper.getStorage().markDirty();
            return true;
        }
        return false;
    }

    public int ensureTorchSlot(HelperEntity helper) {
        SimpleInventory storage = helper.getStorage();
        for (int i = 0; i < storage.size(); i++) {
            if (storage.getStack(i).isOf(Items.TORCH)) {
                return i;
            }
        }
        if (helper.getOffHandStack().isOf(Items.TORCH)) {
            return 100;
        }

        int fuelSlot = -1;
        int stickSlot = -1;
        for (int i = 0; i < storage.size(); i++) {
            ItemStack st = storage.getStack(i);
            if (fuelSlot < 0 && (st.isOf(Items.COAL) || st.isOf(Items.CHARCOAL))) {
                fuelSlot = i;
            }
            if (stickSlot < 0 && st.isOf(Items.STICK)) {
                stickSlot = i;
            }
        }
        if (fuelSlot >= 0 && stickSlot >= 0) {
            ItemStack fuel = storage.getStack(fuelSlot);
            ItemStack stick = storage.getStack(stickSlot);
            fuel.decrement(1);
            if (fuel.isEmpty()) storage.setStack(fuelSlot, ItemStack.EMPTY);
            stick.decrement(1);
            if (stick.isEmpty()) storage.setStack(stickSlot, ItemStack.EMPTY);
            storage.addStack(new ItemStack(Items.TORCH, 4));
            storage.markDirty();
            for (int i = 0; i < storage.size(); i++) {
                if (storage.getStack(i).isOf(Items.TORCH)) {
                    return i;
                }
            }
        }
        return -1;
    }

    // ==================== СУПЕР-УМНОЕ ДВИЖЕНИЕ (АНТИ-ЗАСТРЕВАНИЕ) ====================

    public void tickSmartMovementAssist(ServerWorld world, HelperEntity helper, BlockPos targetPos, MiningCallbacks cb) {
        this.targetAttemptTicks++;
        BlockPos feet = helper.getBlockPos();
        int stepX = Integer.signum(targetPos.getX() - feet.getX());
        int stepZ = Integer.signum(targetPos.getZ() - feet.getZ());

        // 0. Если бот в воде — помогаем всплывать и выбраться из водяной ямы
        if (helper.isSubmergedInWater() || helper.isTouchingWater()) {
            Vec3d vel = helper.getVelocity();
            helper.setVelocity(vel.x, Math.max(vel.y, 0.16), vel.z);
            helper.getJumpControl().setActive();
        }

        // 0.5. Если лава прямо рядом с ногами — пытаемся заткнуть
        if (helper.isSealFluids()) {
            for (Direction dir : Direction.Type.HORIZONTAL) {
                BlockPos adj = feet.offset(dir);
                if (world.isInBuildLimit(adj) && world.getFluidState(adj).isIn(FluidTags.LAVA)) {
                    if (helper.tryPlaceTempBlock(world, adj)) {
                        cb.onScaffoldPlaced();
                        return;
                    }
                }
            }
        }

        // 1. Слишком долго нет прогресса по цели — пробуем ТП к безопасной точке или пропускаем цель
        if (this.targetAttemptTicks >= MAX_TARGET_ATTEMPT_TICKS) {
            if (!trySafeEscapeTeleport(world, helper, targetPos)) {
                skipBlock(world, targetPos);
            }
            cb.resetStuck();
            this.targetAttemptTicks = 0;
            return;
        }

        // 2. Расчистка стенки, угла и потолка (анти-застревание в диагоналях и низких проходах)
        boolean navStalled = helper.getNavigation().isIdle() && helper.squaredDistanceTo(Vec3d.ofCenter(targetPos)) > 20.25;
        if ((helper.horizontalCollision || navStalled) && cb.canBreakObstacle()) {
            BlockPos[] obstacles = {
                    feet.add(stepX, 2, stepZ),
                    feet.add(stepX, 1, stepZ),
                    feet.add(stepX, 0, stepZ),
                    feet.add(stepX, 1, 0),
                    feet.add(stepX, 0, 0),
                    feet.add(0, 1, stepZ),
                    feet.add(0, 0, stepZ),
                    feet.up(2)
            };
            for (BlockPos ob : obstacles) {
                if (!ob.equals(feet) && !ob.equals(feet.up())
                        && world.isInBuildLimit(ob)
                        && !world.getBlockState(ob).getCollisionShape(world, ob).isEmpty()
                        && helper.isMineable(world, ob)
                        && helper.squaredDistanceTo(Vec3d.ofCenter(ob)) <= 20.25) {
                    if (cb.tryMineObstacle(ob)) {
                        return;
                    }
                }
            }
        }

        // 3. Мостик над ямой/обрывом/лавой при движении вперёд
        if (cb.canScaffold() && (stepX != 0 || stepZ != 0) && targetPos.getY() >= feet.getY() - 2) {
            BlockPos ahead = feet.add(stepX, 0, stepZ);
            BlockPos belowAhead = ahead.down();
            if (world.isInBuildLimit(belowAhead)
                    && world.getBlockState(belowAhead).isReplaceable()
                    && world.getBlockState(ahead).getCollisionShape(world, ahead).isEmpty()) {
                if (helper.tryPlaceTempBlock(world, belowAhead)) {
                    cb.onScaffoldPlaced();
                    return;
                }
            }
            // Страховочный шаг по осям, если диагональ закрыта или висит над пустотой
            if (stepX != 0 && stepZ != 0) {
                BlockPos belowX = feet.add(stepX, -1, 0);
                if (world.isInBuildLimit(belowX) && world.getBlockState(belowX).isReplaceable()
                        && world.getBlockState(feet.add(stepX, 0, 0)).getCollisionShape(world, feet.add(stepX, 0, 0)).isEmpty()) {
                    if (helper.tryPlaceTempBlock(world, belowX)) {
                        cb.onScaffoldPlaced();
                        return;
                    }
                }
            }
        }

        // 4. Ускоренная проверка застревания (если путь пуст — счётчик копится быстрее)
        int stuck = cb.updateAndGetStuckTicks(navStalled);
        if (stuck < 10) {
            return;
        }

        // 5. Трассировка луча от глаз до цели — сносим любой мешающий разрушимый блок
        Vec3d eye = helper.getEyePos();
        Vec3d dir = Vec3d.ofCenter(targetPos).subtract(eye);
        double len = dir.length();
        if (len > 0.5) {
            Vec3d norm = dir.normalize();
            for (double d = 0.8; d <= Math.min(4.0, len); d += 0.65) {
                BlockPos rayPos = BlockPos.ofFloored(eye.add(norm.multiply(d)));
                if (world.isInBuildLimit(rayPos) && !rayPos.equals(targetPos)) {
                    BlockState rs = world.getBlockState(rayPos);
                    if (!rs.getCollisionShape(world, rayPos).isEmpty()) {
                        if (helper.isMineable(world, rayPos)) {
                            if (cb.tryMineObstacle(rayPos)) {
                                return;
                            }
                        } else if (stuck >= 24) {
                            if (!trySafeEscapeTeleport(world, helper, targetPos)) {
                                skipBlock(world, targetPos);
                            }
                            cb.resetStuck();
                            return;
                        }
                    }
                }
            }
        }

        // 6. Если цель выше — аккуратно чистим потолок и столбимся ровно по центру блока
        if (targetPos.getY() > feet.getY() + 1 && cb.canScaffold()) {
            BlockPos headClear = feet.up(2);
            if (world.isInBuildLimit(headClear) && !world.getBlockState(headClear).getCollisionShape(world, headClear).isEmpty()) {
                if (helper.isMineable(world, headClear) && cb.tryMineObstacle(headClear)) {
                    return;
                }
            } else if (world.getBlockState(feet.up()).getCollisionShape(world, feet.up()).isEmpty()
                    && helper.tryPlaceTempBlock(world, feet)) {
                helper.setVelocity(0.0, 0.0, 0.0);
                helper.setPosition(feet.getX() + 0.5, feet.getY() + 1.02, feet.getZ() + 0.5);
                cb.onScaffoldPlaced();
                return;
            }
        }

        // 7. Если бот всё ещё застрял — безопасный ТП к цели или пропуск
        if (stuck >= 48) {
            if (!trySafeEscapeTeleport(world, helper, targetPos)) {
                skipBlock(world, targetPos);
            }
            cb.resetStuck();
        }
    }

    private boolean trySafeEscapeTeleport(ServerWorld world, HelperEntity helper, BlockPos targetPos) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        // Ищем безопасную точку прямо рядом с целевым блоком (сначала на том же уровне или сверху)
        for (int dy = 1; dy >= -2; dy--) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dz == 0 && dy == 0) continue;
                    BlockPos cand = targetPos.add(dx, dy, dz);
                    if (!helper.isSafeTeleportSpot(world, cand)) continue;
                    double d = cand.getSquaredDistance(targetPos);
                    if (d <= 12.0 && d < bestDist) {
                        bestDist = d;
                        best = cand;
                    }
                }
            }
        }
        if (best == null) {
            best = helper.findSafeTeleportPos(world, targetPos);
        }
        if (best == null) {
            return false;
        }
        // Не телепортируемся в ту же самую точку, где уже застряли
        if (best.equals(helper.getBlockPos())) {
            return false;
        }
        helper.requestTeleport(best.getX() + 0.5, best.getY(), best.getZ() + 0.5);
        helper.setVelocity(Vec3d.ZERO);
        helper.onLanding();
        helper.getNavigation().stop();
        return true;
    }

    private int getEnchantmentLevel(ServerWorld world, ItemStack stack, RegistryKey<Enchantment> key) {
        if (stack.isEmpty()) {
            return 0;
        }
        return world.getRegistryManager()
                .getOrThrow(RegistryKeys.ENCHANTMENT)
                .getOptional(key)
                .map(entry -> EnchantmentHelper.getLevel(entry, stack))
                .orElse(0);
    }

    public interface MiningCallbacks {
        boolean canBreakObstacle();
        boolean tryMineObstacle(BlockPos pos);
        boolean canScaffold();
        void onScaffoldPlaced();
        int updateAndGetStuckTicks(boolean navStalled);
        void resetStuck();
    }
}
