package com.helperbot.entity;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class HelperCraftManager {
    private static final Set<Item> SAFE_4X1_ITEMS = Set.of(
            Items.CLAY_BALL,
            Items.SNOWBALL,
            Items.QUARTZ,
            Items.GLOWSTONE_DUST,
            Items.BRICK,
            Items.NETHER_BRICK,
            Items.HONEYCOMB,
            Items.AMETHYST_SHARD,
            Items.SAND,
            Items.RED_SAND,
            Items.PRISMARINE_SHARD,
            Items.STRING
    );

    private static final List<Item[]> CLASSIC_SHAPELESS_PAIRS = List.of(
            new Item[]{Items.PAPER, Items.GUNPOWDER},
            new Item[]{Items.IRON_INGOT, Items.FLINT},
            new Item[]{Items.BLAZE_POWDER, Items.SLIME_BALL},
            new Item[]{Items.ENDER_PEARL, Items.BLAZE_POWDER}
    );

    private HelperCraftManager() {
    }

    public record ContainerRef(BlockPos pos, Inventory inventory) {
    }

    public record CraftPlan(
            CraftingRecipe recipe,
            CraftingRecipeInput input,
            Map<Item, Integer> requiredCounts,
            ItemStack result,
            int priority,
            boolean safeAuto
    ) {
    }

    public record ScanReport(
            List<ContainerRef> containers,
            Map<Item, Integer> itemCounts,
            List<Item> inputCandidates,
            List<Item> targetCandidates,
            List<CraftPlan> allPlans
    ) {
        public static final ScanReport EMPTY = new ScanReport(List.of(), Map.of(), List.of(), List.of(), List.of());
    }

    public enum CraftOutcome {
        CRAFTED,
        NO_CONTAINERS,
        NO_RECIPE,
        STORAGE_FULL,
        FAILED
    }

    public record CraftExecutionResult(CraftOutcome outcome, ItemStack craftedStack, String message) {
    }

    public static List<ContainerRef> findNearbyContainers(ServerWorld world, BlockPos center, int radius) {
        int r = Math.max(1, Math.min(12, radius));
        int vy = Math.min(4, r);
        List<ContainerRef> list = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -vy; dy <= vy; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = center.add(dx, dy, dz);
                    if (!world.isInBuildLimit(pos)) {
                        continue;
                    }
                    BlockEntity be = world.getBlockEntity(pos);
                    if (be instanceof Inventory inv && inv.size() > 0) {
                        list.add(new ContainerRef(pos.toImmutable(), inv));
                    }
                }
            }
        }
        return list;
    }

    public static List<Inventory> findOutputContainers(ServerWorld world, BlockPos depositCenter) {
        List<Inventory> chests = new ArrayList<>();
        BlockEntity mainBe = world.getBlockEntity(depositCenter);
        if (mainBe instanceof Inventory inv && inv.size() > 0) {
            chests.add(inv);
        }
        for (Direction dir : Direction.Type.HORIZONTAL) {
            BlockEntity adj = world.getBlockEntity(depositCenter.offset(dir));
            if (adj instanceof Inventory inv && inv.size() > 0 && !chests.contains(inv)) {
                chests.add(inv);
            }
        }
        return chests;
    }

    public static ScanReport scan(
            ServerWorld world,
            BlockPos center,
            int radius,
            @Nullable Item inputFilter,
            @Nullable Item targetFilter,
            @Nullable BlockPos depositPos,
            boolean outputToDeposit
    ) {
        List<ContainerRef> allContainers = findNearbyContainers(world, center, radius);
        if (allContainers.isEmpty()) {
            return ScanReport.EMPTY;
        }

        Set<BlockPos> outputChestPositions = new LinkedHashSet<>();
        if (outputToDeposit && depositPos != null) {
            outputChestPositions.add(depositPos);
            for (Direction dir : Direction.Type.HORIZONTAL) {
                outputChestPositions.add(depositPos.offset(dir));
            }
        }

        List<ContainerRef> nonOutputContainers = new ArrayList<>();
        for (ContainerRef ref : allContainers) {
            if (!outputChestPositions.contains(ref.pos())) {
                nonOutputContainers.add(ref);
            }
        }

        Map<Item, Integer> fullCounts = countItems(allContainers);
        List<Item> inputCandidates = sortedItemsByCount(fullCounts);

        List<ContainerRef> sourceToUse = nonOutputContainers.isEmpty() ? allContainers : nonOutputContainers;
        Map<Item, Integer> sourceCounts = countItems(sourceToUse);

        List<CraftPlan> plans = discoverPlans(world, sourceCounts, inputFilter, targetFilter);
        if (plans.isEmpty() && !nonOutputContainers.isEmpty() && nonOutputContainers.size() != allContainers.size()) {
            plans = discoverPlans(world, fullCounts, inputFilter, targetFilter);
            sourceToUse = allContainers;
            sourceCounts = fullCounts;
        }

        Set<Item> uniqueTargets = new LinkedHashSet<>();
        for (CraftPlan p : plans) {
            if (!p.result().isEmpty()) {
                uniqueTargets.add(p.result().getItem());
            }
        }
        List<Item> targetCandidates = new ArrayList<>(uniqueTargets);
        targetCandidates.sort(Comparator.comparing(item -> item.getName().getString().toLowerCase()));

        return new ScanReport(sourceToUse, sourceCounts, inputCandidates, targetCandidates, plans);
    }

    private static Map<Item, Integer> countItems(List<ContainerRef> containers) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (ContainerRef ref : containers) {
            Inventory inv = ref.inventory();
            int size = inv.size();
            for (int i = 0; i < size; i++) {
                ItemStack st = inv.getStack(i);
                if (!st.isEmpty() && st.getItem() != Items.AIR && isPlainStack(st)) {
                    counts.merge(st.getItem(), st.getCount(), Integer::sum);
                }
            }
        }
        return counts;
    }

    private static boolean isPlainStack(ItemStack stack) {
        return !stack.isEmpty() && !stack.isDamaged() && !stack.hasEnchantments();
    }

    private static List<Item> sortedItemsByCount(Map<Item, Integer> counts) {
        List<Item> items = new ArrayList<>(counts.keySet());
        items.sort(Comparator.comparingInt((Item it) -> -counts.getOrDefault(it, 0))
                .thenComparing(it -> it.getName().getString().toLowerCase()));
        return items;
    }

    private static List<CraftPlan> discoverPlans(
            ServerWorld world,
            Map<Item, Integer> counts,
            @Nullable Item inputFilter,
            @Nullable Item targetFilter
    ) {
        if (counts.isEmpty()) {
            return List.of();
        }

        List<CraftPlan> plans = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();

        for (Map.Entry<Item, Integer> entry : counts.entrySet()) {
            Item item = entry.getKey();
            int amount = entry.getValue();
            if (inputFilter != null && item != inputFilter) {
                continue;
            }
            if (amount >= 9) {
                tryUniformPattern(world, plans, seenKeys, item, 3, 3, fullGrid(item, 9), 9, 100, targetFilter);
            }
            if (amount >= 8) {
                tryUniformPattern(world, plans, seenKeys, item, 3, 3, hollowGrid(item), 8, 55, targetFilter);
            }
            if (amount >= 6) {
                tryUniformPattern(world, plans, seenKeys, item, 3, 2, fullGrid(item, 6), 6, 40, targetFilter);
            }
            if (amount >= 4) {
                tryUniformPattern(world, plans, seenKeys, item, 2, 2, fullGrid(item, 4), 4, 80, targetFilter);
            }
            if (amount >= 3) {
                tryUniformPattern(world, plans, seenKeys, item, 3, 1, fullGrid(item, 3), 3, 50, targetFilter);
            }
            if (amount >= 2) {
                tryUniformPattern(world, plans, seenKeys, item, 1, 2, fullGrid(item, 2), 2, 30, targetFilter);
            }
            if (amount >= 1) {
                tryUniformPattern(world, plans, seenKeys, item, 1, 1, fullGrid(item, 1), 1, 20, targetFilter);
            }
        }

        tryClassicShapeless(world, plans, seenKeys, counts, inputFilter, targetFilter);
        discoverShapedRecipes(world, plans, seenKeys, counts, inputFilter, targetFilter);

        plans.sort(Comparator.comparingInt((CraftPlan p) -> -p.priority())
                .thenComparing(p -> p.result().getItem().getName().getString().toLowerCase()));
        return plans;
    }

    private static List<ItemStack> fullGrid(Item item, int count) {
        List<ItemStack> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new ItemStack(item, 1));
        }
        return list;
    }

    private static List<ItemStack> hollowGrid(Item item) {
        List<ItemStack> list = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            list.add(i == 4 ? ItemStack.EMPTY : new ItemStack(item, 1));
        }
        return list;
    }

    private static void tryUniformPattern(
            ServerWorld world,
            List<CraftPlan> plans,
            Set<String> seenKeys,
            Item item,
            int width,
            int height,
            List<ItemStack> grid,
            int usedCount,
            int basePriority,
            @Nullable Item targetFilter
    ) {
        try {
            CraftingRecipeInput input = CraftingRecipeInput.create(width, height, grid);
            Optional<RecipeEntry<CraftingRecipe>> match = world.getRecipeManager()
                    .getFirstMatch(RecipeType.CRAFTING, input, world);
            if (match.isEmpty()) {
                return;
            }
            CraftingRecipe recipe = match.get().value();
            ItemStack result = recipe.craft(input, world.getRegistryManager());
            if (result.isEmpty()) {
                return;
            }
            Item outItem = result.getItem();
            if (outItem == item) {
                return;
            }
            if (targetFilter != null && outItem != targetFilter) {
                return;
            }
            String key = Registries.ITEM.getId(outItem) + "<-" + Registries.ITEM.getId(item) + "x" + usedCount;
            if (!seenKeys.add(key)) {
                return;
            }
            boolean safeAuto = isSafeUniformAuto(item, outItem, usedCount, result.getCount());
            int priority = basePriority + (safeAuto ? 500 : 0);
            plans.add(new CraftPlan(recipe, input, Map.of(item, usedCount), result.copy(), priority, safeAuto));
        } catch (Exception ignored) {
        }
    }

    private static boolean isSafeUniformAuto(Item input, Item output, int usedCount, int outCount) {
        if (output == Items.CRAFTING_TABLE || output == Items.CHEST || output == Items.FURNACE) {
            return false;
        }
        if (usedCount == 9 && outCount == 1) {
            return true;
        }
        if (usedCount == 4 && outCount == 1 && SAFE_4X1_ITEMS.contains(input)) {
            return true;
        }
        if (usedCount == 3 && outCount == 1 && input == Items.WHEAT && output == Items.BREAD) {
            return true;
        }
        if (usedCount == 3 && outCount == 3 && input == Items.SUGAR_CANE && output == Items.PAPER) {
            return true;
        }
        if (usedCount == 1 && input == Items.BONE && output == Items.BONE_MEAL) {
            return true;
        }
        if (usedCount == 1 && input == Items.BLAZE_ROD && output == Items.BLAZE_POWDER) {
            return true;
        }
        if (usedCount == 1 && outCount == 4
                && new ItemStack(input).isIn(ItemTags.LOGS)
                && new ItemStack(output).isIn(ItemTags.PLANKS)) {
            return true;
        }
        return false;
    }

    private static void tryClassicShapeless(
            ServerWorld world,
            List<CraftPlan> plans,
            Set<String> seenKeys,
            Map<Item, Integer> counts,
            @Nullable Item inputFilter,
            @Nullable Item targetFilter
    ) {
        trySpecificShapeless(world, plans, seenKeys, counts, inputFilter, targetFilter,
                List.of(Items.PAPER, Items.PAPER, Items.PAPER, Items.LEATHER), 60);
        trySpecificShapeless(world, plans, seenKeys, counts, inputFilter, targetFilter,
                List.of(Items.SPIDER_EYE, Items.SUGAR, Items.BROWN_MUSHROOM), 60);
        trySpecificShapeless(world, plans, seenKeys, counts, inputFilter, targetFilter,
                List.of(Items.PUMPKIN, Items.SUGAR, Items.EGG), 60);

        for (Item[] pair : CLASSIC_SHAPELESS_PAIRS) {
            trySpecificShapeless(world, plans, seenKeys, counts, inputFilter, targetFilter,
                    List.of(pair[0], pair[1]), 60);
        }
    }

    private static void trySpecificShapeless(
            ServerWorld world,
            List<CraftPlan> plans,
            Set<String> seenKeys,
            Map<Item, Integer> counts,
            @Nullable Item inputFilter,
            @Nullable Item targetFilter,
            List<Item> ingredients,
            int priority
    ) {
        Map<Item, Integer> req = new HashMap<>();
        for (Item it : ingredients) {
            req.merge(it, 1, Integer::sum);
        }
        if (inputFilter != null && !req.containsKey(inputFilter)) {
            return;
        }
        for (Map.Entry<Item, Integer> e : req.entrySet()) {
            if (counts.getOrDefault(e.getKey(), 0) < e.getValue()) {
                return;
            }
        }
        try {
            int w = ingredients.size() <= 4 ? 2 : 3;
            int h = (ingredients.size() + w - 1) / w;
            List<ItemStack> grid = new ArrayList<>(w * h);
            for (int i = 0; i < w * h; i++) {
                grid.add(i < ingredients.size() ? new ItemStack(ingredients.get(i), 1) : ItemStack.EMPTY);
            }
            CraftingRecipeInput input = CraftingRecipeInput.create(w, h, grid);
            Optional<RecipeEntry<CraftingRecipe>> match = world.getRecipeManager()
                    .getFirstMatch(RecipeType.CRAFTING, input, world);
            if (match.isEmpty()) {
                return;
            }
            CraftingRecipe recipe = match.get().value();
            ItemStack result = recipe.craft(input, world.getRegistryManager());
            if (result.isEmpty()) {
                return;
            }
            Item outItem = result.getItem();
            if (targetFilter != null && outItem != targetFilter) {
                return;
            }
            String key = Registries.ITEM.getId(outItem) + "<-shapeless:" + req.size() + ":" + ingredients.size();
            if (!seenKeys.add(key)) {
                return;
            }
            plans.add(new CraftPlan(recipe, input, req, result.copy(), priority, false));
        } catch (Exception ignored) {
        }
    }

    private static void discoverShapedRecipes(
            ServerWorld world,
            List<CraftPlan> plans,
            Set<String> seenKeys,
            Map<Item, Integer> counts,
            @Nullable Item inputFilter,
            @Nullable Item targetFilter
    ) {
        List<Item> availableItems = new ArrayList<>(counts.keySet());
        for (RecipeEntry<CraftingRecipe> entry : world.getRecipeManager().getAllOfType(RecipeType.CRAFTING)) {
            if (!(entry.value() instanceof ShapedRecipe shaped)) {
                continue;
            }
            try {
                int w = shaped.getWidth();
                int h = shaped.getHeight();
                List<Optional<Ingredient>> raw = shaped.getIngredients();
                if (w <= 0 || h <= 0 || raw.size() < w * h) {
                    continue;
                }

                Map<Item, Integer> used = new HashMap<>();
                List<ItemStack> grid = new ArrayList<>(w * h);
                boolean possible = true;
                boolean usedInputFilter = (inputFilter == null);

                for (int i = 0; i < w * h; i++) {
                    Optional<Ingredient> opt = raw.get(i);
                    if (opt.isEmpty() || opt.get().isEmpty()) {
                        grid.add(ItemStack.EMPTY);
                        continue;
                    }
                    Ingredient ing = opt.get();
                    Item chosen = null;
                    if (inputFilter != null && counts.getOrDefault(inputFilter, 0) > used.getOrDefault(inputFilter, 0)
                            && ing.test(new ItemStack(inputFilter, 1))) {
                        chosen = inputFilter;
                        usedInputFilter = true;
                    } else {
                        for (Item cand : availableItems) {
                            int have = counts.getOrDefault(cand, 0);
                            int already = used.getOrDefault(cand, 0);
                            if (have > already && ing.test(new ItemStack(cand, 1))) {
                                chosen = cand;
                                break;
                            }
                        }
                    }
                    if (chosen == null) {
                        possible = false;
                        break;
                    }
                    used.merge(chosen, 1, Integer::sum);
                    grid.add(new ItemStack(chosen, 1));
                }

                if (!possible || used.isEmpty() || !usedInputFilter) {
                    continue;
                }

                CraftingRecipeInput input = CraftingRecipeInput.create(w, h, grid);
                if (!shaped.matches(input, world)) {
                    continue;
                }
                ItemStack result = shaped.craft(input, world.getRegistryManager());
                if (result.isEmpty()) {
                    continue;
                }
                Item outItem = result.getItem();
                if (targetFilter != null && outItem != targetFilter) {
                    continue;
                }
                String key = Registries.ITEM.getId(outItem) + "<-shaped:" + w + "x" + h + ":" + used.keySet();
                if (!seenKeys.add(key)) {
                    continue;
                }
                boolean safeAuto = (used.size() == 1 && used.values().iterator().next() == 9 && result.getCount() == 1);
                int priority = safeAuto ? 590 : 35;
                plans.add(new CraftPlan(shaped, input, used, result.copy(), priority, safeAuto));
            } catch (Exception ignored) {
            }
        }
    }

    public static CraftExecutionResult executeOneCraft(
            ServerWorld world,
            HelperEntity helper,
            ScanReport report,
            @Nullable Item inputFilter,
            @Nullable Item targetFilter,
            @Nullable BlockPos depositPos,
            boolean outputToDeposit
    ) {
        if (report.containers().isEmpty()) {
            return new CraftExecutionResult(CraftOutcome.NO_CONTAINERS, ItemStack.EMPTY, "Рядом нет сундуков/бочек для крафта!");
        }

        CraftPlan chosen = selectBestPlan(report.allPlans(), inputFilter, targetFilter);
        if (chosen == null) {
            if (targetFilter != null) {
                return new CraftExecutionResult(CraftOutcome.NO_RECIPE, ItemStack.EMPTY,
                        "Не хватает ресурсов для крафта: " + targetFilter.getName().getString());
            }
            if (inputFilter != null) {
                return new CraftExecutionResult(CraftOutcome.NO_RECIPE, ItemStack.EMPTY,
                        "Нет рецепта из: " + inputFilter.getName().getString());
            }
            return new CraftExecutionResult(CraftOutcome.NO_RECIPE, ItemStack.EMPTY,
                    "В сундуках нет предметов для авто-крафта");
        }

        List<Inventory> outputChests = (outputToDeposit && depositPos != null)
                ? findOutputContainers(world, depositPos)
                : Collections.emptyList();

        if (!canStoreResult(helper, outputChests, chosen.result())) {
            return new CraftExecutionResult(CraftOutcome.STORAGE_FULL, ItemStack.EMPTY,
                    "Хранилище и инвентарь заполнены!");
        }

        if (!hasAllIngredients(report.containers(), chosen.requiredCounts())) {
            return new CraftExecutionResult(CraftOutcome.NO_RECIPE, ItemStack.EMPTY,
                    "Не хватает ингредиентов в сундуках");
        }

        if (!consumeIngredients(report.containers(), chosen.requiredCounts())) {
            return new CraftExecutionResult(CraftOutcome.FAILED, ItemStack.EMPTY,
                    "Ошибка извлечения ингредиентов");
        }

        ItemStack resultCopy = chosen.result().copy();
        storeItem(helper, outputChests, chosen.result().copy());

        DefaultedList<ItemStack> remainders = chosen.recipe().getRecipeRemainders(chosen.input());
        for (ItemStack rem : remainders) {
            if (!rem.isEmpty()) {
                storeItem(helper, outputChests, rem.copy());
            }
        }

        String outLabel = resultCopy.getCount() + "× " + resultCopy.getName().getString();
        String where = !outputChests.isEmpty() ? "на склад" : "в инвентарь";
        return new CraftExecutionResult(CraftOutcome.CRAFTED, resultCopy,
                "Скрафчено: " + outLabel + " (" + where + ")");
    }

    @Nullable
    private static CraftPlan selectBestPlan(List<CraftPlan> plans, @Nullable Item inputFilter, @Nullable Item targetFilter) {
        if (plans.isEmpty()) {
            return null;
        }
        if (targetFilter != null) {
            return plans.get(0);
        }
        for (CraftPlan p : plans) {
            if (p.safeAuto()) {
                return p;
            }
        }
        if (inputFilter != null) {
            return plans.get(0);
        }
        return null;
    }

    private static boolean hasAllIngredients(List<ContainerRef> containers, Map<Item, Integer> required) {
        for (Map.Entry<Item, Integer> e : required.entrySet()) {
            int need = e.getValue();
            int found = 0;
            for (ContainerRef ref : containers) {
                Inventory inv = ref.inventory();
                for (int i = 0; i < inv.size(); i++) {
                    ItemStack st = inv.getStack(i);
                    if (!st.isEmpty() && st.isOf(e.getKey()) && isPlainStack(st)) {
                        found += st.getCount();
                        if (found >= need) {
                            break;
                        }
                    }
                }
                if (found >= need) {
                    break;
                }
            }
            if (found < need) {
                return false;
            }
        }
        return true;
    }

    private static boolean consumeIngredients(List<ContainerRef> containers, Map<Item, Integer> required) {
        for (Map.Entry<Item, Integer> e : required.entrySet()) {
            int remaining = e.getValue();
            Item item = e.getKey();
            for (ContainerRef ref : containers) {
                Inventory inv = ref.inventory();
                for (int i = 0; i < inv.size() && remaining > 0; i++) {
                    ItemStack st = inv.getStack(i);
                    if (!st.isEmpty() && st.isOf(item) && isPlainStack(st)) {
                        int take = Math.min(remaining, st.getCount());
                        st.decrement(take);
                        if (st.isEmpty()) {
                            inv.setStack(i, ItemStack.EMPTY);
                        }
                        inv.markDirty();
                        remaining -= take;
                    }
                }
                if (remaining <= 0) {
                    break;
                }
            }
            if (remaining > 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean canStoreResult(HelperEntity helper, List<Inventory> outputChests, ItemStack stack) {
        int remaining = stack.getCount();
        for (Inventory chest : outputChests) {
            remaining = remainingAfterInsertDryRun(chest, stack, remaining);
            if (remaining <= 0) {
                return true;
            }
        }
        return remainingAfterInsertDryRun(helper.getStorage(), stack, remaining) <= 0;
    }

    private static int remainingAfterInsertDryRun(Inventory inv, ItemStack stack, int remaining) {
        int left = remaining;
        for (int i = 0; i < inv.size() && left > 0; i++) {
            ItemStack dst = inv.getStack(i);
            if (dst.isEmpty()) {
                left -= Math.min(left, Math.min(stack.getMaxCount(), inv.getMaxCountPerStack()));
            } else if (ItemStack.areItemsAndComponentsEqual(dst, stack) && dst.getCount() < dst.getMaxCount()) {
                left -= Math.min(left, dst.getMaxCount() - dst.getCount());
            }
        }
        return left;
    }

    private static void storeItem(HelperEntity helper, List<Inventory> outputChests, ItemStack stack) {
        for (Inventory chest : outputChests) {
            if (stack.isEmpty()) {
                return;
            }
            helper.insertIntoInventory(chest, stack);
        }
        if (!stack.isEmpty()) {
            ItemStack leftover = helper.getStorage().addStack(stack);
            if (!leftover.isEmpty()) {
                helper.dropStack((ServerWorld) helper.getEntityWorld(), leftover);
            }
        }
    }
}
