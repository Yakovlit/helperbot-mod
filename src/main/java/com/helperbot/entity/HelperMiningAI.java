package com.helperbot.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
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
import net.minecraft.item.BlockItem;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class HelperMiningAI {
    private static final int SKIP_DURATION_TICKS = 200; // 10 секунд
    private static final int MAX_BOTTLES_PER_BURST = 16;

    private final Map<BlockPos, Long> skippedBlocks = new HashMap<>();

    public void clearSkipped() {
        this.skippedBlocks.clear();
    }

    public void skipBlock(ServerWorld world, BlockPos pos) {
        this.skippedBlocks.put(pos.toImmutable(), world.getTime() + SKIP_DURATION_TICKS);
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

    public void pruneExpiredSkips(ServerWorld world) {
        long now = world.getTime();
        Iterator<Map.Entry<BlockPos, Long>> it = this.skippedBlocks.entrySet().iterator();
        while (it.hasNext()) {
            if (now >= it.next().getValue()) {
                it.remove();
            }
        }
    }

    public boolean hasSkippedBlocks(ServerWorld world) {
        pruneExpiredSkips(world);
        return !this.skippedBlocks.isEmpty();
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

    /**
     * Приоритетная починка:
     * 1) инструмент в основной руке
     * 2) сильно изношенные инструменты с Починкой в хранилище (<=15 или <=25%)
     * 3) остальная экипировка (броня и левая рука)
     * 4) остальные повреждённые предметы с Починкой в хранилище
     */
    public int repairAllMendingGear(ServerWorld world, HelperEntity helper, int xp) {
        int remaining = xp;
        Inventory storage = helper.getStorage();

        // 1. Основная рука в первую очередь
        if (remaining > 0) {
            remaining -= repairSingleStackMending(world, helper.getMainHandStack(), remaining);
        }

        // 2. Критически изношенные предметы с Починкой в инвентаре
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

        // 3. Остальная экипировка
        for (EquipmentSlot slot : HelperEquipmentInventory.SLOTS) {
            if (slot == EquipmentSlot.MAINHAND || remaining <= 0) {
                continue;
            }
            remaining -= repairSingleStackMending(world, helper.getEquippedStack(slot), remaining);
        }

        // 4. Все остальные предметы в хранилище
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

    /**
     * Активно пытается починить конкретный инструмент с Починкой:
     * 1) использует накопленный storedXp
     * 2) притягивает/собирает сферы опыта в радиусе 10 блоков
     * 3) использует Пузырьки опыта (из инвентаря или соседних сундуков)
     */
    public boolean tryMendToolNow(ServerWorld world, HelperEntity helper, ItemStack tool, boolean emergency) {
        if (!hasMending(world, tool) || tool.getDamage() <= 0) {
            return false;
        }
        int before = tool.getDamage();
        int targetDamage = emergency ? Math.min(before, (int) Math.floor(tool.getMaxDamage() * 0.15)) : 0;

        // 1. Сначала берём накопленный опыт
        int pool = helper.takeStoredXp();
        if (pool > 0) {
            int used = repairSingleStackMending(world, tool, pool);
            pool -= used;
        }

        // 2. Если нужно ещё — собираем сферы опыта поблизости (расширенный радиус 10 бл.)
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
                int used = repairSingleStackMending(world, tool, pool);
                pool -= used;
            }
        }

        // 3. Если прочность всё ещё низкая — тратим пузырьки опыта (инвентарь, потом сундуки рядом)
        int lowThreshold = Math.max(15, tool.getMaxDamage() / 4);
        boolean shouldUseBottles = emergency || getRemainingDurability(tool) <= lowThreshold;
        int bottlesUsed = 0;
        while (shouldUseBottles && tool.getDamage() > targetDamage && bottlesUsed < MAX_BOTTLES_PER_BURST) {
            if (!consumeOneXpBottle(world, helper)) {
                break;
            }
            bottlesUsed++;
            int bottleXp = 3 + world.getRandom().nextInt(5) + world.getRandom().nextInt(5); // 3..11 (ваниль)
            pool += bottleXp;
            int used = repairSingleStackMending(world, tool, pool);
            pool -= used;
        }

        // Остаток опыта возвращаем в копилку бота (и заодно чиним броню/прочее)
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
        // Ванильная формула для инструментов: шанс траты 1 / (level + 1)
        return world.getRandom().nextInt(unbreaking + 1) == 0;
    }

    /**
     * Ванильное количество опыта за сломанную руду/блок (0 при Шёлковом касании).
     */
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
                // Нужен опыт для Починки — избегаем Шёлкового касания!
                score -= 250.0f;
            } else if (fortune > 0) {
                score += fortune * 40.0f;
            }
        }

        // Бонус за живучесть инструмента
        score += unbreaking * 6.0f;
        if (mending > 0) {
            score += 12.0f;
        }

        // Лёгкое предпочтение более целому инструменту при прочих равных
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

        // Упреждающая починка если есть Починка и прочность <= 25% (или <= 15)
        if (isLowMendingTool(world, held)) {
            tryMendToolNow(world, helper, held, getRemainingDurability(held) <= 2);
        }

        if (getRemainingDurability(held) > 2) {
            return true;
        }

        // Даже после попытки починки осталось <= 2 — бережно убираем инструмент в инвентарь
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

    // ==================== УМНЫЙ ВЫБОР БЛОКА ====================

    public boolean isSafeToBreak(ServerWorld world, HelperEntity helper, BlockPos pos) {
        BlockPos feet = helper.getBlockPos();
        // Не подкапываем блок прямо под своими ногами, если под ним лава, пустота или глубокий обрыв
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
            if (world.isInBuildLimit(n) && world.getBlockState(n).getCollisionShape(world, n).isEmpty() && world.getFluidState(n).isEmpty()) {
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
        boolean needXp = needsMendingXp(world, helper);
        BlockPos feet = helper.getBlockPos();

        BlockPos best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = cache.size() - 1; i >= 0; i--) {
            BlockPos pos = cache.get(i);
            if (!world.isInBuildLimit(pos) || !helper.isMineableForMode(world, pos, oresOnly)) {
                cache.remove(i);
                continue;
            }
            if (isSkipped(world, pos) || !isSafeToBreak(world, helper, pos)) {
                continue;
            }

            double distSq = helper.squaredDistanceTo(Vec3d.ofCenter(pos));
            double score = -distSq;

            // Бонус за тот же уровень Y (ровная зачистка слоя без беготни вверх-вниз)
            int dy = Math.abs(pos.getY() - feet.getY());
            if (dy <= 1) {
                score += 18.0;
            } else {
                score -= dy * 4.0;
            }

            // Не трогать блок прямо под собой, если рядом есть другие
            if (pos.equals(feet.down())) {
                score -= 60.0;
            }

            // Приоритет открытым блокам/рудам
            if (hasExposedFace(world, pos)) {
                score += 14.0;
            }

            // Если кирка с Починкой требует опыта — руды с опытом в приоритет!
            if (needXp) {
                Identifier id = Registries.BLOCK.getId(world.getBlockState(pos).getBlock());
                if (isXpDroppingOre(id)) {
                    score += 80.0;
                }
            }

            if (score > bestScore) {
                bestScore = score;
                best = pos;
            }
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
        Inventory storage = helper.getStorage();
        for (int i = 0; i < storage.size(); i++) {
            if (storage.getStack(i).isOf(Items.TORCH)) {
                return i;
            }
        }
        if (helper.getOffHandStack().isOf(Items.TORCH)) {
            return 100;
        }

        // Автокрафт факелов (уголь/древесный уголь + палка -> 4 факела)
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
            helper.getStorage().addStack(new ItemStack(Items.TORCH, 4));
            storage.markDirty();
            for (int i = 0; i < storage.size(); i++) {
                if (storage.getStack(i).isOf(Items.TORCH)) {
                    return i;
                }
            }
        }
        return -1;
    }

    // ==================== УМНОЕ ДВИЖЕНИЕ ПРИ КОПКЕ ====================

    public void tickSmartMovementAssist(ServerWorld world, HelperEntity helper, BlockPos targetPos, MiningCallbacks cb) {
        BlockPos feet = helper.getBlockPos();
        int stepX = Integer.signum(targetPos.getX() - feet.getX());
        int stepZ = Integer.signum(targetPos.getZ() - feet.getZ());

        // 1. Расчищаем препятствие при столкновении со стеной (сначала на уровне головы)
        if (helper.horizontalCollision && cb.canBreakObstacle()) {
            BlockPos[] obstacles = {
                    feet.add(stepX, 1, stepZ),
                    feet.add(stepX, 0, stepZ),
                    feet.add(stepX, 1, 0),
                    feet.add(stepX, 0, 0),
                    feet.add(0, 1, stepZ),
                    feet.add(0, 0, stepZ)
            };
            for (BlockPos ob : obstacles) {
                if (!ob.equals(feet) && world.isInBuildLimit(ob) && helper.isMineable(world, ob)
                        && helper.squaredDistanceTo(Vec3d.ofCenter(ob)) <= 20.25) {
                    if (cb.tryMineObstacle(ob)) {
                        return;
                    }
                }
            }
        }

        // 2. Мостик над ямой/лавой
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
        }

        // 3. Проверка на застревание и трассировка луча до цели
        int stuck = cb.updateAndGetStuckTicks();
        if (stuck < 12) {
            return;
        }

        Vec3d eye = helper.getEyePos();
        Vec3d dir = Vec3d.ofCenter(targetPos).subtract(eye);
        double len = dir.length();
        if (len > 0.5) {
            Vec3d norm = dir.normalize();
            for (double d = 1.0; d <= Math.min(3.5, len); d += 0.75) {
                BlockPos rayPos = BlockPos.ofFloored(eye.add(norm.multiply(d)));
                if (world.isInBuildLimit(rayPos) && !rayPos.equals(targetPos)) {
                    BlockState rs = world.getBlockState(rayPos);
                    if (!rs.getCollisionShape(world, rayPos).isEmpty()) {
                        if (helper.isMineable(world, rayPos)) {
                            if (cb.tryMineObstacle(rayPos)) {
                                return;
                            }
                        } else if (stuck >= 24) {
                            // Непроходимый блок (сундук / бедрок / ЧС) — пропускаем цель!
                            skipBlock(world, targetPos);
                            cb.resetStuck();
                            return;
                        }
                    }
                }
            }
        }

        // 4. Подъём вверх столбом, если цель выше
        if (targetPos.getY() > feet.getY() + 1 && cb.canScaffold()) {
            BlockPos headClear = feet.up(2);
            if (world.isInBuildLimit(headClear) && !world.getBlockState(headClear).getCollisionShape(world, headClear).isEmpty()) {
                if (helper.isMineable(world, headClear) && cb.tryMineObstacle(headClear)) {
                    return;
                }
            } else if (helper.tryPlaceTempBlock(world, feet)) {
                helper.setPosition(helper.getX(), feet.getY() + 1.02, helper.getZ());
                cb.onScaffoldPlaced();
                return;
            }
        }

        // 5. Если всё равно застрял надолго — безопасный ТП или пропуск блока
        if (stuck >= 60) {
            BlockPos safe = helper.findSafeTeleportPos(world, targetPos);
            if (safe == null && world.isInBuildLimit(targetPos.up()) && helper.isSafeTeleportSpot(world, targetPos.up())) {
                safe = targetPos.up();
            }
            if (safe != null) {
                helper.requestTeleport(safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5);
                helper.onLanding();
                helper.getNavigation().stop();
            } else {
                skipBlock(world, targetPos);
            }
            cb.resetStuck();
        }
    }

    private int getEnchantmentLevel(ServerWorld world, ItemStack stack, net.minecraft.registry.RegistryKey<net.minecraft.enchantment.Enchantment> key) {
        if (stack.isEmpty()) {
            return 0;
        }
        return world.getRegistryManager()
                .getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
                .getOptional(key)
                .map(entry -> net.minecraft.enchantment.EnchantmentHelper.getLevel(entry, stack))
                .orElse(0);
    }

    public interface MiningCallbacks {
        boolean canBreakObstacle();
        boolean tryMineObstacle(BlockPos pos);
        boolean canScaffold();
        void onScaffoldPlaced();
        int updateAndGetStuckTicks();
        void resetStuck();
    }
}
