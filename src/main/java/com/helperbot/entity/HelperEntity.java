package com.helperbot.entity;

import com.helperbot.network.HelperNetworking;
import com.helperbot.screen.HelperScreenHandler;
import com.helperbot.skin.HelperSkinRegistry;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.component.type.OminousBottleAmplifierComponent;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.BreezeEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.LootTables;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.loot.context.LootContextTypes;
import net.minecraft.loot.context.LootWorldContext;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.raid.Raid;
import net.minecraft.world.Difficulty;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

public class HelperEntity extends PathAwareEntity {
    public static final int STORAGE_SIZE = 100;
    public static final int DEPOSIT_THRESHOLD = 90;

    private static final int MAX_STORED_XP = 100000;

    private static final TrackedData<String> SKIN_ID = DataTracker.registerData(HelperEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Boolean> SLIM_SKIN = DataTracker.registerData(HelperEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> HIDE_ARMOR = DataTracker.registerData(HelperEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> KNOCKED_OUT = DataTracker.registerData(HelperEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private final SimpleInventory storage = new SimpleInventory(STORAGE_SIZE);
    private final HelperEquipmentInventory equipmentInventory = new HelperEquipmentInventory(this);
    private final HelperMiningAI miningAI = new HelperMiningAI();
    private final Set<Identifier> mineFilter = new LinkedHashSet<>();
    private final Set<Identifier> mineBlacklist = new LinkedHashSet<>();

    private final Set<Identifier> burnFilter = new LinkedHashSet<>();
    private boolean autoBurn = false;
    private int burnTicker = 0;
    private int totalBurnedCount = 0;
    @Nullable
    private Identifier burnPickId = null;

    private HelperTask task = HelperTask.IDLE;
    private BlockPos homePos = BlockPos.ORIGIN;
    private boolean hasHomePos = false;
    private int chunkloadRadius = 3;

    @Nullable
    private BlockPos areaPos1 = null;
    @Nullable
    private BlockPos areaPos2 = null;
    private boolean showAreaBorder = true;
    private int borderTicker = 0;

    private String mineMode = "quarry";
    private Direction mineFacing = Direction.NORTH;
    private BlockPos mineOrigin = BlockPos.ORIGIN;
    private int tunnelWidth = 1;
    private int tunnelHeight = 2;
    private int tunnelLength = 32;
    private int stairTargetY = -58;

    private boolean autoTorch = true;
    private int torchCooldown = 0;
    @Nullable
    private BlockPos lastTorchPos = null;
    private boolean sealFluids = true;
    private boolean toolDurability = true;

    @Nullable
    private BlockPos depositPos = null;
    @Nullable
    private BlockPos depositReturnPos = null;
    private boolean depositingLoot = false;
    private int depositStuckTicks = 0;

    private final Queue<BlockPos> veinQueue = new ArrayDeque<>();
    private final List<BlockPos> cachedLayerBlocks = new ArrayList<>();
    private int cachedLayerY = Integer.MIN_VALUE;
    private boolean layerCacheValid = false;
    private int scanCursorX = 0;
    private int scanCursorZ = 0;
    private boolean scanInProgress = false;

    @Nullable
    private Vec3d lastMoveCheckPos = null;
    private int stuckTicks = 0;
    private int stuckCheckTicker = 0;
    private int obstacleCooldown = 0;
    private int scaffoldCooldown = 0;

    @Nullable
    private UUID followTargetUuid = null;
    private boolean autoTeleport = true;
    private int teleportCooldown = 0;

    @Nullable
    private UUID combatTargetUuid = null;
    @Nullable
    private BlockPos combatReturnPos = null;
    private boolean returningFromCombat = false;
    private int combatTimeout = 0;
    private int returnTimeout = 0;
    private int savedToolSlot = -1;
    private int rangedCooldown = 0;
    private int shieldRaisedTicks = 0;
    private int potionCooldown = 0;
    private int knockoutParticleTicker = 0;

    private int raidBottleCooldown = 0;
    private int raidPauseSeconds = 15;
    private boolean wasRaidRunning = false;

    private int craftRadius = 6;
    @Nullable
    private Item craftInputItem = null;
    @Nullable
    private Item craftTargetItem = null;
    private boolean craftToDeposit = true;
    private int craftCooldown = 0;
    private int craftTotalCrafted = 0;
    private HelperCraftManager.ScanReport lastCraftScan = HelperCraftManager.ScanReport.EMPTY;

    private boolean fishingCast = false;
    private int fishingWaitTicks = 0;
    @Nullable
    private BlockPos fishingWaterPos = null;

    private int storedXp = 0;
    private int xpSoundCooldown = 0;
    private int panelSyncTicker = 0;
    private String lastGuiStatus = "";

    private int mineRadius = 4;
    private int actionCooldown = 0;
    private int regenTicker = 0;
    private int pickupTicker = 0;
    private int armorTicker = 0;
    private int eatCooldown = 0;
    private int notifyCooldown = 0;

    private final Queue<BlockPos> buildQueue = new ArrayDeque<>();
    private String buildShape = "wall";
    private int buildParam1 = 5;
    private int buildParam2 = 3;
    private Direction buildFacing = Direction.NORTH;

    public HelperEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
        super(entityType, world);
        this.setPersistent();
        for (EquipmentSlot slot : HelperEquipmentInventory.SLOTS) {
            this.setEquipmentDropChance(slot, 1.0f);
        }
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(SKIN_ID, HelperSkinRegistry.DEFAULT_ID);
        builder.add(SLIM_SKIN, false);
        builder.add(HIDE_ARMOR, false);
        builder.add(KNOCKED_OUT, false);
    }

    public static DefaultAttributeContainer.Builder createHelperAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 40.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.34)
                .add(EntityAttributes.ATTACK_DAMAGE, 6.0)
                .add(EntityAttributes.FOLLOW_RANGE, 28.0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(8, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
        this.goalSelector.add(9, new LookAroundGoal(this));
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    public String getSkinId() { return this.dataTracker.get(SKIN_ID); }
    public boolean isSlimSkin() { return this.dataTracker.get(SLIM_SKIN); }
    public boolean isArmorHidden() { return this.dataTracker.get(HIDE_ARMOR); }

    public void setSkin(@Nullable String skinId, boolean slim) {
        this.dataTracker.set(SKIN_ID, (skinId == null || skinId.isBlank()) ? HelperSkinRegistry.DEFAULT_ID : skinId);
        this.dataTracker.set(SLIM_SKIN, slim);
    }

    public void setArmorHidden(boolean hidden) { this.dataTracker.set(HIDE_ARMOR, hidden); }
    public SimpleInventory getStorage() { return this.storage; }
    public HelperTask getTask() { return this.task; }
    public BlockPos getHomePos() { return this.homePos; }
    public int getMineRadius() { return this.mineRadius; }
    public String getBuildShape() { return this.buildShape; }
    public int getBuildParam1() { return this.buildParam1; }
    public int getBuildParam2() { return this.buildParam2; }
    public int getChunkloadRadius() { return this.chunkloadRadius; }
    public void setChunkloadRadius(int radius) { this.chunkloadRadius = Math.max(1, Math.min(5, radius)); }

    public int getRaidPauseSeconds() { return this.raidPauseSeconds; }
    public void setRaidPauseSeconds(int seconds) { this.raidPauseSeconds = Math.max(5, Math.min(60, seconds)); }

    public int getCraftRadius() { return this.craftRadius; }
    public void setCraftRadius(int radius) { this.craftRadius = Math.max(1, Math.min(12, radius)); }
    @Nullable public Item getCraftInputItem() { return this.craftInputItem; }
    public void setCraftInputItem(@Nullable Item item) { this.craftInputItem = (item == Items.AIR) ? null : item; }
    @Nullable public Item getCraftTargetItem() { return this.craftTargetItem; }
    public void setCraftTargetItem(@Nullable Item item) { this.craftTargetItem = (item == Items.AIR) ? null : item; }
    public boolean isCraftToDeposit() { return this.craftToDeposit; }
    public void setCraftToDeposit(boolean toDeposit) { this.craftToDeposit = toDeposit; }
    public int getCraftTotalCrafted() { return this.craftTotalCrafted; }

    public void setHomePos(BlockPos pos) {
        this.homePos = pos.toImmutable();
        this.hasHomePos = true;
        if (!hasArea() && "quarry".equals(this.mineMode)) {
            invalidateMineCache();
        }
    }

    @Nullable public BlockPos getAreaPos1() { return this.areaPos1; }
    @Nullable public BlockPos getAreaPos2() { return this.areaPos2; }
    public boolean hasArea() { return this.areaPos1 != null && this.areaPos2 != null; }

    public void setAreaPos1(BlockPos pos) {
        this.areaPos1 = pos.toImmutable();
        invalidateMineCache();
    }

    public void setAreaPos2(BlockPos pos) {
        this.areaPos2 = pos.toImmutable();
        invalidateMineCache();
    }

    public void clearArea() {
        this.areaPos1 = null;
        this.areaPos2 = null;
        invalidateMineCache();
    }

    public boolean isShowAreaBorder() { return this.showAreaBorder; }
    public void setShowAreaBorder(boolean show) { this.showAreaBorder = show; }

    public String getMineMode() { return this.mineMode; }
    public Direction getMineFacing() { return this.mineFacing; }
    public int getTunnelWidth() { return this.tunnelWidth; }
    public int getTunnelHeight() { return this.tunnelHeight; }
    public int getTunnelLength() { return this.tunnelLength; }
    public int getStairTargetY() { return this.stairTargetY; }

    public void setMineModeQuarry() {
        this.mineMode = "quarry";
        this.veinQueue.clear();
        this.lastTorchPos = null;
        invalidateMineCache();
    }

    public void setMineModeTunnel(int width, int height, int length, Direction facing) {
        this.mineMode = "tunnel";
        this.tunnelWidth = Math.max(1, Math.min(3, width));
        this.tunnelHeight = Math.max(2, Math.min(3, height));
        this.tunnelLength = Math.max(1, Math.min(128, length));
        this.mineFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        this.mineOrigin = this.getBlockPos();
        this.veinQueue.clear();
        this.lastTorchPos = null;
        invalidateMineCache();
    }

    public void setMineModeStair(int targetY, Direction facing) {
        this.mineMode = "stair";
        this.stairTargetY = Math.max(-63, Math.min(319, targetY));
        this.mineFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        this.mineOrigin = this.getBlockPos();
        this.veinQueue.clear();
        this.lastTorchPos = null;
        invalidateMineCache();
    }

    public void setMineModeVein() {
        this.mineMode = "vein";
        this.veinQueue.clear();
        this.lastTorchPos = null;
        invalidateMineCache();
    }

    public boolean isAutoTorch() { return this.autoTorch; }
    public void setAutoTorch(boolean enabled) { this.autoTorch = enabled; }
    public boolean isSealFluids() { return this.sealFluids; }
    public void setSealFluids(boolean enabled) { this.sealFluids = enabled; }
    public boolean isToolDurability() { return this.toolDurability; }
    public void setToolDurability(boolean enabled) { this.toolDurability = enabled; }

    @Nullable public BlockPos getDepositPos() { return this.depositPos; }
    public void setDepositPos(BlockPos pos) { this.depositPos = pos.toImmutable(); }
    public void clearDepositPos() {
        this.depositPos = null;
        this.depositingLoot = false;
        this.depositReturnPos = null;
        this.depositStuckTicks = 0;
    }

    public void startDepositNow() {
        if (this.depositPos == null) return;
        if (!this.depositingLoot) {
            this.depositReturnPos = this.getBlockPos();
        }
        this.depositingLoot = true;
        this.depositStuckTicks = 0;
    }

    public int countUsedStorageSlots() {
        int used = 0;
        for (int i = 0; i < this.storage.size(); i++) {
            if (!this.storage.getStack(i).isEmpty()) used++;
        }
        return used;
    }

    public void setFollowTarget(@Nullable UUID playerUuid) { this.followTargetUuid = playerUuid; }
    public boolean isAutoTeleport() { return this.autoTeleport; }
    public void setAutoTeleport(boolean enabled) { this.autoTeleport = enabled; }

    public Set<Identifier> getMineFilter() { return this.mineFilter; }
    public boolean addMineBlock(Block block) {
        boolean added = this.mineFilter.add(Registries.BLOCK.getId(block));
        if (added) invalidateMineCache();
        return added;
    }
    public boolean removeMineBlock(Block block) {
        boolean removed = this.mineFilter.remove(Registries.BLOCK.getId(block));
        if (removed) invalidateMineCache();
        return removed;
    }
    public void clearMineFilter() {
        this.mineFilter.clear();
        invalidateMineCache();
    }

    public Set<Identifier> getMineBlacklist() { return this.mineBlacklist; }
    public boolean addMineBlacklistBlock(Block block) {
        boolean added = this.mineBlacklist.add(Registries.BLOCK.getId(block));
        if (added) invalidateMineCache();
        return added;
    }
    public boolean removeMineBlacklistBlock(Block block) {
        boolean removed = this.mineBlacklist.remove(Registries.BLOCK.getId(block));
        if (removed) invalidateMineCache();
        return removed;
    }
    public void clearMineBlacklist() {
        this.mineBlacklist.clear();
        invalidateMineCache();
    }

    public void openInventoryScreen(ServerPlayerEntity player) {
        openInventoryScreen(player, HelperScreenHandler.TAB_INVENTORY);
    }

    public void openInventoryScreen(ServerPlayerEntity player, int initialTab) {
        final int clampedTab = Math.max(0, Math.min(HelperScreenHandler.TOTAL_TABS - 1, initialTab));
        PropertyDelegate props = new PropertyDelegate() {
            private int page = 0;
            private int tab = clampedTab;

            @Override
            public int get(int index) {
                return switch (index) {
                    case 1 -> HelperEntity.this.isArmorHidden() ? 1 : 0;
                    case 2 -> this.tab;
                    default -> this.page;
                };
            }

            @Override
            public void set(int index, int value) {
                if (index == 0) {
                    this.page = Math.max(0, Math.min(HelperScreenHandler.TOTAL_PAGES - 1, value));
                } else if (index == 1) {
                    HelperEntity.this.setArmorHidden(value != 0);
                    HelperNetworking.syncSkinToTracking(HelperEntity.this);
                    HelperNetworking.syncSkinToPlayer(HelperEntity.this, player);
                    HelperNetworking.sendHelperPanel(player, HelperEntity.this);
                } else if (index == 2) {
                    this.tab = Math.max(0, Math.min(HelperScreenHandler.TOTAL_TABS - 1, value));
                }
            }

            @Override
            public int size() {
                return 3;
            }
        };
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, playerInv, p) -> new HelperScreenHandler(syncId, playerInv, this.storage, this.equipmentInventory, props),
                Text.literal(getHelperLabel())
        ));
        HelperNetworking.sendHelperPanel(player, this);
    }

    public void assignTask(HelperTask newTask, BlockPos anchorPos) {
        boolean wasLoading = (this.task == HelperTask.CHUNKLOAD || this.task == HelperTask.RAID_FARM);
        boolean nowLoading = (newTask == HelperTask.CHUNKLOAD || newTask == HelperTask.RAID_FARM);
        if (this.getEntityWorld() instanceof ServerWorld serverWorld && wasLoading && !nowLoading) {
            ChunkLoadManager.releaseChunks(serverWorld, this.getUuid());
        }
        if (this.combatTargetUuid != null || this.savedToolSlot >= 0) {
            restoreSavedTool();
        }
        this.combatTargetUuid = null;
        this.combatReturnPos = null;
        this.returningFromCombat = false;
        this.returnTimeout = 0;
        this.combatTimeout = 0;
        this.depositingLoot = false;
        this.depositReturnPos = null;
        this.depositStuckTicks = 0;
        this.veinQueue.clear();
        this.lastTorchPos = null;
        this.stuckTicks = 0;
        this.stuckCheckTicker = 0;
        this.lastMoveCheckPos = null;
        this.raidBottleCooldown = 0;
        this.wasRaidRunning = false;
        this.craftCooldown = 0;
        this.fishingCast = false;
        this.fishingWaitTicks = 0;
        this.fishingWaterPos = null;
        invalidateMineCache();

        this.task = newTask;
        this.setHomePos(anchorPos);
        this.mineOrigin = anchorPos.toImmutable();
        this.actionCooldown = 0;
        this.getNavigation().stop();

        if (newTask == HelperTask.BUILD && this.buildQueue.isEmpty()) {
            this.configureBuild(this.buildShape, this.buildParam1, this.buildParam2, this.getHorizontalFacing());
        }
    }

    public void setMineRadius(int radius) {
        this.mineRadius = Math.max(1, Math.min(16, radius));
        invalidateMineCache();
    }

    public void configureBuild(String shape, int param1, int param2, Direction facing) {
        this.buildShape = shape.toLowerCase();
        this.buildParam1 = Math.max(1, Math.min(20, param1));
        this.buildParam2 = Math.max(1, Math.min(15, param2));
        this.buildFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        this.rebuildBlueprint();
    }

    private void rebuildBlueprint() {
        this.buildQueue.clear();
        Direction forward = this.buildFacing;
        Direction right = forward.rotateYClockwise();
        BlockPos start = this.homePos.offset(forward, 2);

        switch (this.buildShape) {
            case "floor" -> {
                for (int x = 0; x < this.buildParam1; x++) {
                    for (int z = 0; z < this.buildParam2; z++) {
                        this.buildQueue.add(start.offset(right, x).offset(forward, z));
                    }
                }
            }
            case "box" -> {
                int size = this.buildParam1;
                int doorX = size / 2;
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        for (int z = 0; z < size; z++) {
                            boolean isWall = x == 0 || x == size - 1 || z == 0 || z == size - 1;
                            boolean isRoof = y == size - 1;
                            boolean isDoor = z == 0 && x == doorX && (y == 0 || y == 1);
                            if ((isWall || isRoof) && !isDoor) {
                                this.buildQueue.add(start.offset(right, x).offset(forward, z).up(y));
                            }
                        }
                    }
                }
            }
            default -> {
                for (int y = 0; y < this.buildParam2; y++) {
                    for (int x = 0; x < this.buildParam1; x++) {
                        this.buildQueue.add(start.offset(right, x).up(y));
                    }
                }
            }
        }
    }

// === КОНЕЦ ЧАСТИ 1/4 ===
@Override
    protected void mobTick(ServerWorld world) {
        super.mobTick(world);

        if (!this.hasHomePos) {
            this.setHomePos(this.getBlockPos());
        }

        if (this.getY() < world.getBottomY() - 8) {
            rescueFromVoid(world);
        }

        if (this.actionCooldown > 0) this.actionCooldown--;
        if (this.notifyCooldown > 0) this.notifyCooldown--;
        if (this.teleportCooldown > 0) this.teleportCooldown--;
        if (this.eatCooldown > 0) this.eatCooldown--;
        if (this.torchCooldown > 0) this.torchCooldown--;
        if (this.rangedCooldown > 0) this.rangedCooldown--;
        if (this.potionCooldown > 0) this.potionCooldown--;
        if (this.obstacleCooldown > 0) this.obstacleCooldown--;
        if (this.scaffoldCooldown > 0) this.scaffoldCooldown--;
        if (this.raidBottleCooldown > 0) this.raidBottleCooldown--;
        if (this.craftCooldown > 0) this.craftCooldown--;
        if (this.xpSoundCooldown > 0) this.xpSoundCooldown--;
        if (this.shieldRaisedTicks > 0) {
            this.shieldRaisedTicks--;
            if (this.shieldRaisedTicks == 0 && this.isUsingItem() && this.getActiveHand() == Hand.OFF_HAND) {
                this.stopUsingItem();
            }
        }

        this.panelSyncTicker++;
        if (this.panelSyncTicker >= 10) {
            this.panelSyncTicker = 0;
            syncOpenPanels(world);
        }

        if (this.isKnockedOut()) {
            tickKnockout(world);
            return;
        }

        this.regenTicker++;
        if (this.regenTicker >= 40) {
            this.regenTicker = 0;
            if (this.getHealth() < this.getMaxHealth()) {
                this.heal(0.5f);
            }
        }

        this.pickupTicker++;
        if (this.pickupTicker >= 10) {
            this.pickupTicker = 0;
            tickPickupItems(world);
            tickPickupXpAndMend(world);
        }

        this.armorTicker++;
        if (this.armorTicker >= 20) {
            this.armorTicker = 0;
            tickAutoArmor();
        }

        this.burnTicker++;
        if (this.burnTicker >= 20) {
            this.burnTicker = 0;
            if (this.autoBurn && !this.burnFilter.isEmpty()) {
                burnMatchingItems(world, true);
            }
        }

        this.borderTicker++;
        if (this.borderTicker >= 15) {
            this.borderTicker = 0;
            tickAreaBorderParticles(world);
        }

        tickUnderWaterSurvival(world);
        tickFireLavaSurvival(world);
        if (this.eatCooldown <= 0 || this.getHealth() < this.getMaxHealth() * 0.15f) {
            tickAutoEatAndPotions(world);
        }
        tickOffhandManager(world);

        if (this.task == HelperTask.CHUNKLOAD || this.task == HelperTask.RAID_FARM) {
            ChunkLoadManager.updateChunks(world, this.getUuid(), this.getChunkPos(), this.chunkloadRadius);
        } else {
            ChunkLoadManager.releaseChunks(world, this.getUuid());
        }

        if (this.task == HelperTask.RAID_FARM) {
            this.combatTargetUuid = null;
            this.returningFromCombat = false;
            if (this.depositingLoot) {
                tickDeposit(world);
            } else {
                tickRaidFarm(world);
            }
            return;
        }

        if (this.task != HelperTask.FISHING && this.task != HelperTask.CRAFT && tickFleeCreeper(world)) {
            return;
        }

        if (this.combatTargetUuid == null && this.task != HelperTask.FISHING) {
            LivingEntity bodyguardTarget = findBodyguardTarget(world);
            if (bodyguardTarget != null) {
                enterCombat(bodyguardTarget);
            } else if (this.task != HelperTask.FIGHT) {
                double range = hasRangedWeaponAndArrows() ? 16.0 : 6.5;
                LivingEntity closeThreat = findCloseHostileThreat(world, range);
                if (closeThreat != null) {
                    enterCombat(closeThreat);
                }
            }
        }

        if (this.combatTargetUuid != null) {
            tickCombat(world);
            return;
        }

        if (this.returningFromCombat && this.combatReturnPos != null) {
            this.returnTimeout++;
            if (this.squaredDistanceTo(Vec3d.ofBottomCenter(this.combatReturnPos)) <= 9.0 || this.returnTimeout >= 120) {
                this.returningFromCombat = false;
                this.combatReturnPos = null;
                this.returnTimeout = 0;
                this.getNavigation().stop();
            } else {
                this.getNavigation().startMovingTo(
                        this.combatReturnPos.getX() + 0.5,
                        this.combatReturnPos.getY(),
                        this.combatReturnPos.getZ() + 0.5,
                        1.15
                );
                return;
            }
        }

        if (this.depositingLoot) {
            tickDeposit(world);
            return;
        }

        if (this.task == HelperTask.MINE && this.autoTorch && this.torchCooldown <= 0) {
            tickAutoTorch(world, false);
        }

        switch (this.task) {
            case IDLE -> {
            }
            case FOLLOW -> tickFollow(world);
            case CHUNKLOAD -> tickChunkLoad();
            case FIGHT -> tickFight(world);
            case MINE -> tickMine(world);
            case BUILD -> tickBuild(world);
            case RAID_FARM -> tickRaidFarm(world);
            case FISHING -> tickFishing(world);
            case CRAFT -> tickCraft(world);
        }
    }

    private void tickPickupItems(ServerWorld world) {
        Box box = this.getBoundingBox().expand(2.5, 1.5, 2.5);
        List<ItemEntity> items = world.getEntitiesByClass(
                ItemEntity.class,
                box,
                item -> item.isAlive() && !item.isRemoved() && item.age >= 10 && !item.getStack().isEmpty()
        );
        for (ItemEntity itemEntity : items) {
            ItemStack stack = itemEntity.getStack();
            ItemStack leftover = this.storage.addStack(stack.copy());
            if (leftover.isEmpty()) {
                itemEntity.discard();
            } else if (leftover.getCount() != stack.getCount()) {
                itemEntity.setStack(leftover);
            }
        }
    }

    private void tickFollow(ServerWorld world) {
        if (this.followTargetUuid == null) {
            return;
        }

        ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(this.followTargetUuid);
        if (owner == null || !owner.isAlive() || owner.isSpectator()) {
            this.getNavigation().stop();
            return;
        }

        ServerWorld ownerWorld = owner.getEntityWorld();
        if (ownerWorld != world) {
            if (this.autoTeleport && this.teleportCooldown <= 0) {
                BlockPos safePos = findSafeTeleportPos(ownerWorld, owner.getBlockPos());
                BlockPos dest = safePos != null ? safePos : owner.getBlockPos();
                this.teleport(ownerWorld, dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5, Set.of(), owner.getYaw(), 0.0f, false);
                HelperEntity moved = HelperNetworking.findHelperByUuid(world.getServer(), this.getUuid());
                if (moved != null) {
                    moved.setFollowTarget(owner.getUuid());
                    moved.setHomePos(dest);
                    moved.teleportCooldown = 40;
                    HelperNetworking.syncSkinToTracking(moved);
                }
                owner.sendMessage(Text.literal("§a[" + getHelperLabel() + "] §fПрошёл за вами через портал!"), true);
            }
            return;
        }

        this.getLookControl().lookAt(owner, 30.0f, 30.0f);
        double distSq = this.squaredDistanceTo(owner);

        if (this.autoTeleport && distSq > 256.0 && this.teleportCooldown <= 0) {
            BlockPos safePos = findSafeTeleportPos(world, owner.getBlockPos());
            if (safePos != null) {
                this.requestTeleport(safePos.getX() + 0.5, safePos.getY(), safePos.getZ() + 0.5);
                this.onLanding();
                this.getNavigation().stop();
                this.setHomePos(safePos);
                this.teleportCooldown = 20;
                return;
            } else if (owner.isOnGround() || distSq > 576.0) {
                this.requestTeleport(owner.getX(), owner.getY(), owner.getZ());
                this.onLanding();
                this.getNavigation().stop();
                this.setHomePos(owner.getBlockPos());
                this.teleportCooldown = 20;
                return;
            }
        }

        if (distSq > 9.0) {
            double speed = distSq > 64.0 ? 1.35 : 1.15;
            this.getNavigation().startMovingTo(owner, speed);
            this.setHomePos(this.getBlockPos());
        } else {
            this.getNavigation().stop();
        }
    }

    @Nullable
    BlockPos findSafeTeleportPos(ServerWorld world, BlockPos center) {
        for (int attempt = 0; attempt < 16; attempt++) {
            int dx = this.random.nextBetween(-3, 3);
            int dz = this.random.nextBetween(-3, 3);
            if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                continue;
            }
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos candidate = center.add(dx, dy, dz);
                if (isSafeTeleportSpot(world, candidate)) {
                    return candidate;
                }
            }
        }
        return isSafeTeleportSpot(world, center) ? center : null;
    }

    boolean isSafeTeleportSpot(ServerWorld world, BlockPos pos) {
        BlockPos below = pos.down();
        BlockPos above = pos.up();
        if (!world.isInBuildLimit(pos) || !world.isInBuildLimit(below) || !world.isInBuildLimit(above)) {
            return false;
        }
        boolean solidGround = !world.getBlockState(below).getCollisionShape(world, below).isEmpty();
        boolean freeFeet = world.getBlockState(pos).getCollisionShape(world, pos).isEmpty() && world.getFluidState(pos).isEmpty();
        boolean freeHead = world.getBlockState(above).getCollisionShape(world, above).isEmpty() && world.getFluidState(above).isEmpty();
        return solidGround && freeFeet && freeHead;
    }

    private void tickChunkLoad() {
        if (this.squaredDistanceTo(Vec3d.ofBottomCenter(this.homePos)) > 2.25) {
            this.getNavigation().startMovingTo(this.homePos.getX() + 0.5, this.homePos.getY(), this.homePos.getZ() + 0.5, 1.0);
        } else {
            this.getNavigation().stop();
        }
    }

    private void tickFight(ServerWorld world) {
        Box searchBox = new Box(this.homePos).expand(22.0, 14.0, 22.0);
        List<MobEntity> mobs = world.getEntitiesByClass(
                MobEntity.class,
                searchBox,
                entity -> isValidCombatTarget(entity)
                        && isHostileMob(entity)
                        && (!isPrimedCreeper(entity) || (hasRangedWeaponAndArrows() && this.squaredDistanceTo(entity) >= 56.25))
        );

        LivingEntity target = mobs.stream()
                .min(Comparator.comparingDouble(this::squaredDistanceTo))
                .orElse(null);

        if (target != null) {
            engageCombatTarget(world, target);
        } else if (this.squaredDistanceTo(Vec3d.ofBottomCenter(this.homePos)) > 16.0) {
            this.getNavigation().startMovingTo(this.homePos.getX() + 0.5, this.homePos.getY(), this.homePos.getZ() + 0.5, 1.0);
        }
    }

    private void tickMine(ServerWorld world) {
        if (this.depositPos != null && (countUsedStorageSlots() >= DEPOSIT_THRESHOLD || findEmptyStorageSlot() < 0)) {
            startDepositNow();
            return;
        }

        if (this.miningAI.isLowMendingTool(world, this.getMainHandStack())) {
            this.miningAI.tryMendToolNow(world, this, this.getMainHandStack(), false);
        }

        BlockPos targetPos = findNextMineBlock(world);
        if (targetPos == null) {
            if (this.scanInProgress) {
                return;
            }
            if (this.depositPos != null && countUsedStorageSlots() > 0) {
                startDepositNow();
            }
            this.task = HelperTask.IDLE;
            this.stuckTicks = 0;
            this.lastMoveCheckPos = null;
            this.miningAI.clearCurrentTarget();
            String scope = switch (this.mineMode) {
                case "tunnel" -> "туннель (" + this.tunnelWidth + "x" + this.tunnelHeight + ", длина " + this.tunnelLength + ")";
                case "stair" -> "лестницу вниз до Y=" + this.stairTargetY;
                case "vein" -> "все найденные жилы";
                default -> hasArea() ? "в заданной области" : ("в радиусе " + this.mineRadius);
            };
            notifyNearbyPlayers(world, "Помощник " + getHelperLabel() + " завершил копку: " + scope + ".");
            return;
        }

        BlockPos topFalling = findTopFallingBlock(world, targetPos);
        if (topFalling != null) {
            targetPos = topFalling;
        }

        Vec3d center = Vec3d.ofCenter(targetPos);
        this.getLookControl().lookAt(center.x, center.y, center.z);
        double distSq = this.squaredDistanceTo(center);

        if (distSq <= 20.25) {
            this.getNavigation().stop();
            this.stuckTicks = 0;
            this.lastMoveCheckPos = null;

            if (this.actionCooldown <= 0) {
                mineBlockDirect(world, targetPos, true);
            }
        } else {
            this.getNavigation().startMovingTo(center.x, targetPos.getY(), center.z, 1.18);
            tickMiningMovementAssist(world, targetPos);
        }
    }

    private boolean mineBlockDirect(ServerWorld world, BlockPos targetPos, boolean runModeExtras) {
        if (this.sealFluids && this.miningAI.sealNearbyFluidsSmart(world, this, targetPos)) {
            this.miningAI.recordProgress();
            this.actionCooldown = 5;
            return false;
        }

        BlockState state = world.getBlockState(targetPos);
        if (!this.miningAI.protectAndMendMainHand(world, this)) {
            return false;
        }
        this.miningAI.equipBestTool(world, this, state);
        if (!this.miningAI.protectAndMendMainHand(world, this)) {
            return false;
        }

        ItemStack tool = this.getMainHandStack();
        Block prevBlock = state.getBlock();
        Identifier prevId = Registries.BLOCK.getId(prevBlock);
        int earnedXp = this.miningAI.getBlockXpDrop(world, state, tool);

        List<ItemStack> drops = Block.getDroppedStacks(state, world, targetPos, null, this, tool);
        this.swingHand(Hand.MAIN_HAND);
        world.breakBlock(targetPos, false, this);
        this.miningAI.recordProgress();
        damageMainHandTool(world);

        for (ItemStack drop : drops) {
            ItemStack leftover = this.storage.addStack(drop);
            if (!leftover.isEmpty()) {
                Block.dropStack(world, targetPos, leftover);
            }
        }

        if (earnedXp > 0) {
            addExperienceAndMend(world, earnedXp);
        }

        if (runModeExtras) {
            if ("vein".equals(this.mineMode) && (isOreBlock(prevId) || this.mineFilter.contains(prevId))) {
                expandVein(world, targetPos, prevBlock);
            }
            if ("stair".equals(this.mineMode)) {
                ensureStairStep(world, targetPos);
            }
            if ("tunnel".equals(this.mineMode)) {
                ensureTunnelFloor(world, targetPos);
            }
            if (this.autoTorch && ("tunnel".equals(this.mineMode) || "stair".equals(this.mineMode))) {
                tickAutoTorch(world, true);
            }
        }

        this.actionCooldown = this.miningAI.computeBreakCooldownTicks(world, this, state, this.getMainHandStack());
        return true;
    }

    @Nullable
    private BlockPos findNextMineBlock(ServerWorld world) {
        if ("tunnel".equals(this.mineMode)) {
            return findNextTunnelBlock(world);
        }
        if ("stair".equals(this.mineMode)) {
            return findNextStairBlock(world);
        }
        if ("vein".equals(this.mineMode)) {
            while (!this.veinQueue.isEmpty()) {
                BlockPos queued = this.veinQueue.poll();
                if (world.isInBuildLimit(queued) && !this.miningAI.isSkipped(world, queued) && isMineable(world, queued)) {
                    return queued;
                }
            }
            return findNextCachedAreaBlock(world, true);
        }
        return findNextCachedAreaBlock(world, false);
    }

    @Nullable
    private BlockPos findNextTunnelBlock(ServerWorld world) {
        Direction forward = this.mineFacing;
        Direction right = forward.rotateYClockwise();
        for (int d = 0; d < this.tunnelLength; d++) {
            for (int y = this.tunnelHeight - 1; y >= 0; y--) {
                for (int w = 0; w < this.tunnelWidth; w++) {
                    BlockPos pos = this.mineOrigin.offset(forward, d).offset(right, w).up(y);
                    if (world.isInBuildLimit(pos)
                            && !this.miningAI.isSkipped(world, pos)
                            && isMineable(world, pos)) {
                        return pos;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private BlockPos findNextStairBlock(ServerWorld world) {
        Direction forward = this.mineFacing;
        int maxSteps = Math.max(0, this.mineOrigin.getY() - this.stairTargetY);
        for (int step = 0; step <= maxSteps; step++) {
            BlockPos floorPos = this.mineOrigin.offset(forward, step).down(step);
            for (int y = 2; y >= 0; y--) {
                BlockPos pos = floorPos.up(y);
                if (world.isInBuildLimit(pos)
                        && !this.miningAI.isSkipped(world, pos)
                        && isMineable(world, pos)) {
                    return pos;
                }
            }
        }
        return null;
    }

    @Nullable
    private BlockPos findNextCachedAreaBlock(ServerWorld world, boolean oresOnly) {
        int minX, maxX, minY, maxY, minZ, maxZ;
        if (hasArea()) {
            minX = Math.min(this.areaPos1.getX(), this.areaPos2.getX());
            maxX = Math.max(this.areaPos1.getX(), this.areaPos2.getX());
            minY = Math.min(this.areaPos1.getY(), this.areaPos2.getY());
            maxY = Math.max(this.areaPos1.getY(), this.areaPos2.getY());
            minZ = Math.min(this.areaPos1.getZ(), this.areaPos2.getZ());
            maxZ = Math.max(this.areaPos1.getZ(), this.areaPos2.getZ());
        } else {
            minX = this.homePos.getX() - this.mineRadius;
            maxX = this.homePos.getX() + this.mineRadius;
            minZ = this.homePos.getZ() - this.mineRadius;
            maxZ = this.homePos.getZ() + this.mineRadius;
            minY = this.homePos.getY() - this.mineRadius;
            maxY = this.mineFilter.isEmpty() ? this.homePos.getY() + 2 : this.homePos.getY() + this.mineRadius;
        }

        if (!this.layerCacheValid) {
            this.cachedLayerY = maxY;
            this.cachedLayerBlocks.clear();
            this.scanCursorX = minX;
            this.scanCursorZ = minZ;
            this.scanInProgress = true;
            this.layerCacheValid = true;
        }

        BlockPos best = pickClosestFromCache(world, oresOnly);
        if (best != null) {
            this.scanInProgress = false;
            return best;
        }

        int budget = 1024;
        while (this.cachedLayerY >= minY && budget > 0) {
            if (this.scanCursorX > maxX) {
                BlockPos foundInLayer = pickClosestFromCache(world, oresOnly);
                if (foundInLayer != null) {
                    this.scanInProgress = false;
                    return foundInLayer;
                }
                this.cachedLayerY--;
                this.scanCursorX = minX;
                this.scanCursorZ = minZ;
                continue;
            }

            BlockPos pos = new BlockPos(this.scanCursorX, this.cachedLayerY, this.scanCursorZ);
            if (world.isInBuildLimit(pos) && isMineableForMode(world, pos, oresOnly)) {
                this.cachedLayerBlocks.add(pos);
            }
            this.scanCursorZ++;
            if (this.scanCursorZ > maxZ) {
                this.scanCursorZ = minZ;
                this.scanCursorX++;
            }
            budget--;
        }

        BlockPos afterScan = pickClosestFromCache(world, oresOnly);
        if (afterScan != null) {
            this.scanInProgress = false;
            return afterScan;
        }

        if (this.cachedLayerY < minY && this.miningAI.hasSoftSkippedBlocks(world)) {
            BlockPos retry = this.miningAI.releaseSoonestSoftSkip(world, this.cachedLayerBlocks, oresOnly, this);
            if (retry != null) {
                this.scanInProgress = false;
                return retry;
            }
        }

        this.scanInProgress = this.cachedLayerY >= minY;
        return null;
    }

    @Nullable
    private BlockPos pickClosestFromCache(ServerWorld world, boolean oresOnly) {
        return this.miningAI.pickSmartBlockFromCache(world, this, this.cachedLayerBlocks, oresOnly);
    }

    boolean isMineableForMode(ServerWorld world, BlockPos pos, boolean oresOnly) {
        if (!isMineable(world, pos)) {
            return false;
        }
        if (oresOnly && this.mineFilter.isEmpty()) {
            return isOreBlock(Registries.BLOCK.getId(world.getBlockState(pos).getBlock()));
        }
        return true;
    }

    boolean isMineable(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty()) {
            return false;
        }
        if (state.getHardness(world, pos) < 0.0f) {
            return false;
        }
        if (world.getBlockEntity(pos) != null) {
            return false;
        }
        Identifier blockId = Registries.BLOCK.getId(state.getBlock());
        if (this.mineBlacklist.contains(blockId)) {
            return false;
        }
        if (isNearLava(world, pos) && (!this.sealFluids || findFillerBlockSlot() < 0)) {
            return false;
        }
        if (!this.mineFilter.isEmpty()) {
            return this.mineFilter.contains(blockId);
        }
        return true;
    }

    private boolean isNearLava(ServerWorld world, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.offset(dir);
            if (world.isInBuildLimit(neighbor) && world.getFluidState(neighbor).isIn(FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }

    private void tickBuild(ServerWorld world) {
        while (!this.buildQueue.isEmpty()) {
            BlockPos peek = this.buildQueue.peek();
            if (!world.getBlockState(peek).isReplaceable()) {
                this.buildQueue.poll();
            } else {
                break;
            }
        }

        if (this.buildQueue.isEmpty()) {
            this.task = HelperTask.IDLE;
            notifyNearbyPlayers(world, "Помощник " + getHelperLabel() + " завершил строительство!");
            return;
        }

        ItemStack held = this.getMainHandStack();
        if (held.isEmpty() || !(held.getItem() instanceof BlockItem)) {
            if (!restockBlockFromStorage(null)) {
                restockBlockFromNearbyChests(world, null);
            }
            held = this.getMainHandStack();
            if (held.isEmpty() || !(held.getItem() instanceof BlockItem)) {
                if (this.notifyCooldown <= 0) {
                    notifyNearbyPlayers(world, "Помощнику " + getHelperLabel() + " нужны блоки в инвентаре (ПКМ по помощнику) или в сундуке рядом!");
                    this.notifyCooldown = 200;
                }
                return;
            }
        }

        BlockItem blockItem = (BlockItem) held.getItem();
        BlockPos targetPos = this.buildQueue.peek();
        Vec3d center = Vec3d.ofCenter(targetPos);
        this.getLookControl().lookAt(center.x, center.y, center.z);
        double distSq = this.squaredDistanceTo(center);

        if (distSq <= 20.25) {
            this.getNavigation().stop();
            if (this.actionCooldown <= 0) {
                if (this.getBoundingBox().intersects(new Box(targetPos))) {
                    this.setPosition(this.getX(), targetPos.getY() + 1.0, this.getZ());
                }

                BlockState placeState = blockItem.getBlock().getDefaultState();
                world.setBlockState(targetPos, placeState);
                BlockSoundGroup soundGroup = placeState.getSoundGroup();
                world.playSound(
                        this,
                        targetPos,
                        soundGroup.getPlaceSound(),
                        SoundCategory.BLOCKS,
                        (soundGroup.getVolume() + 1.0f) / 2.0f,
                        soundGroup.getPitch() * 0.8f
                );

                this.swingHand(Hand.MAIN_HAND);
                this.buildQueue.poll();

                Item usedItem = held.getItem();
                held.decrement(1);
                if (held.isEmpty()) {
                    if (!restockBlockFromStorage(usedItem)) {
                        restockBlockFromNearbyChests(world, usedItem);
                    }
                }

                this.actionCooldown = 8;
            }
        } else {
            this.getNavigation().startMovingTo(center.x, targetPos.getY(), center.z, 1.05);
        }
    }

    private boolean restockBlockFromStorage(@Nullable Item preferredItem) {
        for (int slot = 0; slot < this.storage.size(); slot++) {
            ItemStack stack = this.storage.getStack(slot);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
                if (preferredItem == null || stack.isOf(preferredItem)) {
                    this.setStackInHand(Hand.MAIN_HAND, stack.copy());
                    this.storage.setStack(slot, ItemStack.EMPTY);
                    this.storage.markDirty();
                    return true;
                }
            }
        }
        return false;
    }

    private boolean restockBlockFromNearbyChests(ServerWorld world, @Nullable Item preferredItem) {
        BlockPos origin = this.getBlockPos();
        int radius = 6;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos pos = origin.add(dx, dy, dz);
                    BlockEntity be = world.getBlockEntity(pos);
                    if (be instanceof Inventory inv) {
                        for (int slot = 0; slot < inv.size(); slot++) {
                            ItemStack stack = inv.getStack(slot);
                            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
                                if (preferredItem == null || stack.isOf(preferredItem)) {
                                    this.setStackInHand(Hand.MAIN_HAND, stack.copy());
                                    inv.setStack(slot, ItemStack.EMPTY);
                                    inv.markDirty();
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    void notifyNearbyPlayers(ServerWorld world, String message) {
        Box box = this.getBoundingBox().expand(32.0);
        List<PlayerEntity> players = world.getEntitiesByClass(PlayerEntity.class, box, PlayerEntity::isAlive);
        for (PlayerEntity player : players) {
            player.sendMessage(Text.literal("§e[Помощник] §f" + message), false);
        }
    }

    public String getHelperLabel() {
        return this.getCustomName() != null ? this.getCustomName().getString() : "Бот";
    }

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        boolean bypasses = source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY);
        if (this.isKnockedOut()) {
            return bypasses && super.damage(world, source, amount);
        }

        if (!bypasses && this.shieldRaisedTicks > 0 && this.getOffHandStack().isOf(Items.SHIELD)) {
            if (source.isIn(DamageTypeTags.IS_PROJECTILE)) {
                playVanillaSound(world, "item.shield.block", 1.0f, 0.9f + this.random.nextFloat() * 0.2f);
                damageOffhandItem(world, 1);
                return false;
            }
            if (source.isIn(DamageTypeTags.IS_EXPLOSION)) {
                playVanillaSound(world, "item.shield.block", 1.0f, 0.85f);
                damageOffhandItem(world, Math.max(1, (int) Math.ceil(amount * 0.5f)));
                amount *= 0.15f;
            }
        }

        if (!bypasses && amount >= this.getHealth()) {
            if (tryTriggerTotem(world)) {
                return false;
            }
            enterKnockout(world);
            return false;
        }

        boolean damaged = super.damage(world, source, amount);
        if (damaged && source.getAttacker() instanceof LivingEntity attacker && isValidCombatTarget(attacker)) {
            enterCombat(attacker);
        }
        return damaged;
    }

    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
        if (this.getEntityWorld().isClient()) return ActionResult.SUCCESS;

        ItemStack playerStack = player.getStackInHand(hand);
        if (this.isKnockedOut()) {
            if (playerStack.isOf(Items.GOLDEN_APPLE) || playerStack.isOf(Items.ENCHANTED_GOLDEN_APPLE)) {
                boolean enchanted = playerStack.isOf(Items.ENCHANTED_GOLDEN_APPLE);
                if (!player.isCreative()) {
                    playerStack.decrement(1);
                }
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    resurrectFromKnockout(sw, enchanted);
                }
                player.sendMessage(Text.literal("§a[" + getHelperLabel() + "] §fВоскрешён! Все 100 слотов сохранены."), false);
                return ActionResult.SUCCESS;
            }
            player.sendMessage(Text.literal("§c[" + getHelperLabel() + "] §fВ нокауте! ПКМ золотым яблоком для воскрешения."), false);
            if (player instanceof ServerPlayerEntity serverPlayer) {
                this.openInventoryScreen(serverPlayer);
            }
            return ActionResult.SUCCESS;
        }

        if (player.isSneaking() && playerStack.isEmpty()) {
            HelperTask next = this.task.next();
            if (next == HelperTask.FOLLOW) {
                this.setFollowTarget(player.getUuid());
            }
            this.assignTask(next, this.getBlockPos());
            player.sendMessage(Text.literal("§a[" + getHelperLabel() + "] §fНовый режим: §e" + next.getDisplayName()), false);
            return ActionResult.SUCCESS;
        }

        if (player instanceof ServerPlayerEntity serverPlayer) {
            this.openInventoryScreen(serverPlayer);
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public void onDeath(DamageSource damageSource) {
        super.onDeath(damageSource);
        if (this.getEntityWorld() instanceof ServerWorld serverWorld) {
            ItemScatterer.spawn(serverWorld, this, this.storage);
            this.storage.clear();
        }
    }

    @Override
    protected void onRemoval(ServerWorld world, RemovalReason reason) {
        ChunkLoadManager.releaseChunks(world, this.getUuid());
        super.onRemoval(world, reason);
    }

// === КОНЕЦ ЧАСТИ 2/4 ===
private boolean isValidCombatTarget(@Nullable LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved() || entity == this) {
            return false;
        }
        return !(entity instanceof PlayerEntity) && !(entity instanceof HelperEntity);
    }

    private boolean isHostileMob(LivingEntity entity) {
        return entity instanceof HostileEntity
                || entity instanceof GhastEntity
                || entity instanceof PhantomEntity
                || entity instanceof ShulkerEntity;
    }

    private boolean isFlyingOrPriorityRanged(LivingEntity entity) {
        return entity instanceof GhastEntity
                || entity instanceof PhantomEntity
                || entity instanceof ShulkerEntity
                || entity instanceof AbstractSkeletonEntity
                || entity instanceof CreeperEntity
                || entity instanceof WitchEntity
                || entity instanceof PillagerEntity
                || entity instanceof BreezeEntity;
    }

    private boolean isPrimedCreeper(LivingEntity entity) {
        return entity instanceof CreeperEntity creeper && (creeper.getFuseSpeed() > 0 || creeper.isIgnited());
    }

    private boolean isRangedWeapon(ItemStack stack) {
        return stack.isOf(Items.BOW) || stack.isOf(Items.CROSSBOW);
    }

    private boolean isArrowItem(ItemStack stack) {
        return stack.isOf(Items.ARROW) || stack.isOf(Items.TIPPED_ARROW) || stack.isOf(Items.SPECTRAL_ARROW);
    }

    private int findRangedWeaponSlot() {
        if (isRangedWeapon(this.getMainHandStack())) {
            return 100;
        }
        int crossbow = -1;
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack st = this.storage.getStack(i);
            if (st.isOf(Items.BOW) && isToolUsable(st)) {
                return i;
            }
            if (st.isOf(Items.CROSSBOW) && isToolUsable(st) && crossbow < 0) {
                crossbow = i;
            }
        }
        return crossbow;
    }

    private int findArrowSlot() {
        if (isArrowItem(this.getOffHandStack())) {
            return 100;
        }
        for (int i = 0; i < this.storage.size(); i++) {
            if (isArrowItem(this.storage.getStack(i))) {
                return i;
            }
        }
        return -1;
    }

    private boolean hasRangedWeaponAndArrows() {
        return findRangedWeaponSlot() >= 0 && findArrowSlot() >= 0;
    }

    private void equipBestRangedWeapon() {
        if (isRangedWeapon(this.getMainHandStack()) && isToolUsable(this.getMainHandStack())) {
            return;
        }
        int slot = findRangedWeaponSlot();
        if (slot >= 0 && slot < this.storage.size()) {
            swapMainHandWithStorage(slot);
        }
    }

    private boolean shootRangedAttack(ServerWorld world, LivingEntity target) {
        equipBestRangedWeapon();
        ItemStack weapon = this.getMainHandStack();
        if (!isRangedWeapon(weapon)) {
            return false;
        }
        int arrowSlot = findArrowSlot();
        if (arrowSlot < 0) {
            return false;
        }
        ItemStack arrowSrc = arrowSlot == 100 ? this.getOffHandStack() : this.storage.getStack(arrowSlot);
        ItemStack singleArrow = arrowSrc.copy();
        singleArrow.setCount(1);

        boolean isCrossbow = weapon.isOf(Items.CROSSBOW);
        ArrowEntity arrow = new ArrowEntity(world, this, singleArrow, weapon.copy());
        if (arrowSrc.isOf(Items.SPECTRAL_ARROW)) {
            arrow.addEffect(new StatusEffectInstance(StatusEffects.GLOWING, 200, 0));
        }

        double dx = target.getX() - this.getX();
        double dy = target.getBodyY(0.5) - arrow.getY();
        double dz = target.getZ() - this.getZ();
        double horizDist = Math.sqrt(dx * dx + dz * dz);
        float power = isCrossbow ? 2.15f : 1.85f;
        double arc = isCrossbow ? (horizDist * 0.06) : (horizDist * 0.16);
        arrow.setVelocity(dx, dy + arc, dz, power, isCrossbow ? 2.0f : 3.2f);
        arrow.setDamage(isCrossbow ? 4.5 : 3.2);
        arrow.setCritical(true);
        world.spawnEntity(arrow);

        arrowSrc.decrement(1);
        if (arrowSrc.isEmpty()) {
            if (arrowSlot == 100) {
                this.equipStack(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            } else {
                this.storage.setStack(arrowSlot, ItemStack.EMPTY);
            }
        }
        this.storage.markDirty();
        damageMainHandTool(world);
        this.swingHand(Hand.MAIN_HAND);
        playVanillaSound(world, isCrossbow ? "item.crossbow.shoot" : "entity.arrow.shoot", 1.0f, 1.0f / (this.random.nextFloat() * 0.4f + 0.8f));
        this.rangedCooldown = isCrossbow ? 28 : 22;
        return true;
    }

    private void engageCombatTarget(ServerWorld world, LivingEntity target) {
        this.getLookControl().lookAt(target, 30.0f, 30.0f);
        double distSq = this.squaredDistanceTo(target);
        boolean flying = target instanceof GhastEntity || target instanceof PhantomEntity || target instanceof ShulkerEntity;
        boolean useRanged = hasRangedWeaponAndArrows()
                && (flying || distSq > 25.0 || target instanceof CreeperEntity);

        if (useRanged) {
            if (target instanceof CreeperEntity && distSq < 56.25) {
                stepAwayFrom(target, 7.0, 1.3);
            } else if (distSq > 400.0 && !flying) {
                this.getNavigation().startMovingTo(target, 1.15);
            } else {
                this.getNavigation().stop();
            }
            if (this.rangedCooldown <= 0 && this.canSee(target)) {
                shootRangedAttack(world, target);
                this.combatTimeout = 220;
            }
            return;
        }

        if (isPrimedCreeper(target)) {
            stepAwayFrom(target, 9.0, 1.45);
            return;
        }

        equipBestWeaponFromStorage();
        if (distSq <= 6.76) {
            this.getNavigation().stop();
            if (this.actionCooldown <= 0) {
                this.swingHand(Hand.MAIN_HAND);
                this.tryAttack(world, target);
                this.actionCooldown = 14;
                this.combatTimeout = 220;
            }
        } else {
            this.getNavigation().startMovingTo(target, 1.25);
        }
    }

    private void stepAwayFrom(Entity threat, double distance, double speed) {
        Vec3d away = new Vec3d(this.getX() - threat.getX(), 0.0, this.getZ() - threat.getZ());
        if (away.lengthSquared() < 0.001) {
            away = new Vec3d(1.0, 0.0, 0.0);
        }
        away = away.normalize();
        this.getNavigation().startMovingTo(this.getX() + away.x * distance, this.getY(), this.getZ() + away.z * distance, speed);
    }

    private boolean tickFleeCreeper(ServerWorld world) {
        Box box = this.getBoundingBox().expand(8.5, 4.0, 8.5);
        List<CreeperEntity> creepers = world.getEntitiesByClass(
                CreeperEntity.class,
                box,
                c -> c.isAlive() && (c.getFuseSpeed() > 0 || c.isIgnited())
        );
        CreeperEntity nearest = creepers.stream()
                .min(Comparator.comparingDouble(this::squaredDistanceTo))
                .orElse(null);
        if (nearest == null) {
            return false;
        }
        if (hasRangedWeaponAndArrows() && this.squaredDistanceTo(nearest) >= 49.0) {
            return false;
        }
        stepAwayFrom(nearest, 9.0, 1.45);
        return true;
    }

    @Nullable
    private LivingEntity findBodyguardTarget(ServerWorld world) {
        ServerPlayerEntity owner = null;
        if (this.followTargetUuid != null) {
            owner = world.getServer().getPlayerManager().getPlayer(this.followTargetUuid);
        }
        if (owner == null || !owner.isAlive() || owner.getEntityWorld() != world || this.squaredDistanceTo(owner) > 256.0) {
            List<PlayerEntity> players = world.getEntitiesByClass(
                    PlayerEntity.class,
                    this.getBoundingBox().expand(16.0),
                    p -> p.isAlive() && !p.isSpectator()
            );
            owner = players.stream()
                    .filter(p -> p instanceof ServerPlayerEntity)
                    .map(p -> (ServerPlayerEntity) p)
                    .min(Comparator.comparingDouble(this::squaredDistanceTo))
                    .orElse(null);
        }
        if (owner == null) {
            return null;
        }
        LivingEntity attacker = owner.getAttacker();
        if (attacker != null
                && isValidCombatTarget(attacker)
                && (!isPrimedCreeper(attacker) || hasRangedWeaponAndArrows())
                && (owner.age - owner.getLastAttackedTime()) <= 100
                && attacker.squaredDistanceTo(owner) <= 400.0) {
            return attacker;
        }
        return null;
    }

    @Nullable
    private LivingEntity findCloseHostileThreat(ServerWorld world, double range) {
        List<MobEntity> mobs = world.getEntitiesByClass(
                MobEntity.class,
                this.getBoundingBox().expand(range, 10.0, range),
                m -> isValidCombatTarget(m)
                        && isHostileMob(m)
                        && (!isPrimedCreeper(m) || (hasRangedWeaponAndArrows() && this.squaredDistanceTo(m) >= 49.0))
        );
        boolean rangedReady = hasRangedWeaponAndArrows();
        return mobs.stream()
                .filter(m -> rangedReady ? (this.squaredDistanceTo(m) <= 64.0 || isFlyingOrPriorityRanged(m)) : this.squaredDistanceTo(m) <= 42.25)
                .min(Comparator.comparingDouble(this::squaredDistanceTo))
                .orElse(null);
    }

    private void enterCombat(LivingEntity target) {
        if (isPrimedCreeper(target) && !hasRangedWeaponAndArrows()) {
            return;
        }
        if (this.combatTargetUuid == null && !this.returningFromCombat) {
            this.combatReturnPos = this.getBlockPos();
        }
        this.returningFromCombat = false;
        this.combatTargetUuid = target.getUuid();
        this.combatTimeout = 220;
        if (this.savedToolSlot == -1 && !isRangedWeapon(this.getMainHandStack())) {
            int swapped = equipBestWeaponFromStorage();
            if (swapped >= 0) {
                this.savedToolSlot = swapped;
            }
        }
    }

    private void exitCombat(ServerWorld world) {
        double range = hasRangedWeaponAndArrows() ? 16.0 : 7.0;
        LivingEntity nextThreat = findCloseHostileThreat(world, range);
        if (nextThreat != null) {
            this.combatTargetUuid = nextThreat.getUuid();
            this.combatTimeout = 220;
            return;
        }
        this.combatTargetUuid = null;
        this.combatTimeout = 0;
        restoreSavedTool();
        if (this.combatReturnPos != null
                && (this.task == HelperTask.MINE || this.task == HelperTask.BUILD || this.task == HelperTask.CHUNKLOAD || this.task == HelperTask.CRAFT)) {
            this.returningFromCombat = true;
            this.returnTimeout = 0;
        } else {
            this.returningFromCombat = false;
            this.combatReturnPos = null;
        }
    }

    private void tickCombat(ServerWorld world) {
        Entity entity = this.combatTargetUuid != null ? world.getEntity(this.combatTargetUuid) : null;
        if (!(entity instanceof LivingEntity target)
                || !isValidCombatTarget(target)
                || (isPrimedCreeper(target) && !hasRangedWeaponAndArrows())
                || this.squaredDistanceTo(target) > 625.0
                || this.combatTimeout <= 0) {
            exitCombat(world);
            return;
        }
        this.combatTimeout--;
        engageCombatTarget(world, target);
    }

    void playVanillaSound(ServerWorld world, String id, float volume, float pitch) {
        SoundEvent se = Registries.SOUND_EVENT.get(Identifier.ofVanilla(id));
        if (se != null) {
            world.playSound(null, this.getX(), this.getY(), this.getZ(), se, SoundCategory.NEUTRAL, volume, pitch);
        }
    }

    private void tickAutoEatAndPotions(ServerWorld world) {
        float hpRatio = this.getHealth() / Math.max(1.0f, this.getMaxHealth());
        if (hpRatio >= 0.95f) {
            return;
        }

        if (hpRatio < 0.15f) {
            if (tryEatGoldenApple(world)) {
                this.eatCooldown = 25;
                return;
            }
            if (tryDrinkPotionWithEffect(world, StatusEffects.INSTANT_HEALTH)) {
                this.eatCooldown = 25;
                return;
            }
        }

        if (this.eatCooldown > 0) {
            return;
        }

        int bestSlot = -1;
        int bestNutrition = 0;

        for (int slot = 0; slot < this.storage.size(); slot++) {
            ItemStack stack = this.storage.getStack(slot);
            if (stack.isEmpty() || isUnsafeFood(stack)
                    || stack.isOf(Items.GOLDEN_APPLE) || stack.isOf(Items.ENCHANTED_GOLDEN_APPLE)) {
                continue;
            }
            FoodComponent food = stack.get(DataComponentTypes.FOOD);
            if (food != null && food.nutrition() > bestNutrition) {
                bestNutrition = food.nutrition();
                bestSlot = slot;
            }
        }

        if (bestSlot < 0) {
            return;
        }

        ItemStack foodStack = this.storage.getStack(bestSlot);
        float mult = hpRatio < 0.55f ? 1.6f : 1.25f;
        this.heal(Math.max(3.5f, bestNutrition * mult));
        foodStack.decrement(1);
        if (foodStack.isEmpty()) {
            this.storage.setStack(bestSlot, ItemStack.EMPTY);
        }
        this.storage.markDirty();
        this.eatCooldown = hpRatio < 0.55f ? 16 : 30;

        playVanillaSound(world, "entity.generic.eat", 0.8f, 1.0f);
        world.spawnParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.5, this.getZ(), 2, 0.25, 0.2, 0.25, 0.05);
    }

    private boolean tryEatGoldenApple(ServerWorld world) {
        int slot = findItemInStorage(Items.GOLDEN_APPLE);
        boolean enchanted = false;
        if (slot < 0) {
            slot = findItemInStorage(Items.ENCHANTED_GOLDEN_APPLE);
            enchanted = slot >= 0;
        }
        if (slot < 0) {
            return false;
        }
        ItemStack st = this.storage.getStack(slot);
        st.decrement(1);
        if (st.isEmpty()) {
            this.storage.setStack(slot, ItemStack.EMPTY);
        }
        this.storage.markDirty();

        if (enchanted) {
            this.heal(16.0f);
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 400, 1));
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 0));
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 6000, 0));
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 2400, 3));
        } else {
            this.heal(8.0f);
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 100, 1));
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 2400, 0));
        }
        playVanillaSound(world, "entity.generic.eat", 1.0f, 1.0f);
        world.spawnParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.5, this.getZ(), 5, 0.35, 0.25, 0.35, 0.05);
        return true;
    }

    private void tickFireLavaSurvival(ServerWorld world) {
        if ((this.isOnFire() || this.isInLava()) && !this.hasStatusEffect(StatusEffects.FIRE_RESISTANCE) && this.potionCooldown <= 0) {
            if (tryDrinkPotionWithEffect(world, StatusEffects.FIRE_RESISTANCE)) {
                this.potionCooldown = 40;
            }
        }
    }

    private void tickUnderWaterSurvival(ServerWorld world) {
        if (!this.isSubmergedInWater()) {
            return;
        }
        if (this.getAir() < (this.getMaxAir() * 2) / 3) {
            if (!this.hasStatusEffect(StatusEffects.WATER_BREATHING) && this.potionCooldown <= 0) {
                if (tryDrinkPotionWithEffect(world, StatusEffects.WATER_BREATHING)) {
                    this.potionCooldown = 40;
                    return;
                }
            }
            Vec3d vel = this.getVelocity();
            this.setVelocity(vel.x, Math.max(vel.y, 0.14), vel.z);
            this.getJumpControl().setActive();
        }
    }

    private boolean tryDrinkPotionWithEffect(ServerWorld world, net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> wanted) {
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack stack = this.storage.getStack(i);
            if (stack.isEmpty() || (!stack.isOf(Items.POTION) && !stack.isOf(Items.SPLASH_POTION))) {
                continue;
            }
            PotionContentsComponent contents = stack.get(DataComponentTypes.POTION_CONTENTS);
            if (contents == null) {
                continue;
            }
            boolean matches = false;
            for (StatusEffectInstance eff : contents.getEffects()) {
                if (eff.getEffectType().equals(wanted)) {
                    matches = true;
                    break;
                }
            }
            if (!matches) {
                continue;
            }
            boolean wasRegularPotion = stack.isOf(Items.POTION);
            for (StatusEffectInstance eff : contents.getEffects()) {
                if (eff.getEffectType().equals(StatusEffects.INSTANT_HEALTH)) {
                    this.heal(4.0f * (1 << eff.getAmplifier()));
                } else {
                    this.addStatusEffect(new StatusEffectInstance(eff));
                }
            }
            stack.decrement(1);
            if (stack.isEmpty()) {
                this.storage.setStack(i, ItemStack.EMPTY);
            }
            if (wasRegularPotion) {
                this.storage.addStack(new ItemStack(Items.GLASS_BOTTLE));
            }
            this.storage.markDirty();
            playVanillaSound(world, "entity.generic.drink", 0.9f, 1.0f);
            return true;
        }
        return false;
    }

    private void tickOffhandManager(ServerWorld world) {
        float hpRatio = this.getHealth() / Math.max(1.0f, this.getMaxHealth());
        int totemSlot = findItemInStorage(Items.TOTEM_OF_UNDYING);
        int shieldSlot = findShieldInStorage();
        ItemStack off = this.getOffHandStack();

        if (hpRatio < 0.35f) {
            if (!off.isOf(Items.TOTEM_OF_UNDYING) && totemSlot >= 0) {
                swapOffhandWithStorage(totemSlot);
                return;
            }
        }

        boolean shieldThreat = hasShieldThreat(world);
        if (shieldThreat && hpRatio >= 0.35f) {
            if (!off.isOf(Items.SHIELD) && shieldSlot >= 0) {
                swapOffhandWithStorage(shieldSlot);
                off = this.getOffHandStack();
            }
            if (off.isOf(Items.SHIELD)) {
                if (!this.isUsingItem()) {
                    this.setCurrentHand(Hand.OFF_HAND);
                }
                this.shieldRaisedTicks = 12;
            }
            return;
        }

        if (off.isEmpty() && totemSlot >= 0) {
            swapOffhandWithStorage(totemSlot);
        } else if (off.isOf(Items.SHIELD) && !shieldThreat && totemSlot >= 0 && hpRatio < 0.85f) {
            swapOffhandWithStorage(totemSlot);
        }
    }

    private boolean hasShieldThreat(ServerWorld world) {
        Box projBox = this.getBoundingBox().expand(10.0, 5.0, 10.0);
        List<PersistentProjectileEntity> projectiles = world.getEntitiesByClass(
                PersistentProjectileEntity.class,
                projBox,
                p -> p.isAlive() && !p.isOnGround() && p.getOwner() != this && this.squaredDistanceTo(p) < 100.0
        );
        if (!projectiles.isEmpty()) {
            return true;
        }
        Box creeperBox = this.getBoundingBox().expand(9.5, 4.0, 9.5);
        List<CreeperEntity> creepers = world.getEntitiesByClass(
                CreeperEntity.class,
                creeperBox,
                c -> c.isAlive() && (c.getFuseSpeed() > 0 || c.isIgnited())
        );
        if (!creepers.isEmpty()) {
            return true;
        }
        Box shooterBox = this.getBoundingBox().expand(16.0, 6.0, 16.0);
        List<MobEntity> shooters = world.getEntitiesByClass(
                MobEntity.class,
                shooterBox,
                m -> m.isAlive() && (m instanceof AbstractSkeletonEntity || m instanceof PillagerEntity || m instanceof BreezeEntity)
                        && this.canSee(m)
        );
        return !shooters.isEmpty();
    }

    private int findItemInStorage(Item item) {
        for (int i = 0; i < this.storage.size(); i++) {
            if (this.storage.getStack(i).isOf(item)) {
                return i;
            }
        }
        return -1;
    }

    private int findShieldInStorage() {
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack st = this.storage.getStack(i);
            if (st.isOf(Items.SHIELD) && isToolUsable(st)) {
                return i;
            }
        }
        return -1;
    }

    private void swapOffhandWithStorage(int slot) {
        if (slot < 0 || slot >= this.storage.size()) {
            return;
        }
        ItemStack inOff = this.getOffHandStack().copy();
        ItemStack inSlot = this.storage.getStack(slot).copy();
        this.equipStack(EquipmentSlot.OFFHAND, inSlot);
        this.storage.setStack(slot, inOff);
        this.storage.markDirty();
    }

    private void damageOffhandItem(ServerWorld world, int amount) {
        ItemStack off = this.getOffHandStack();
        if (off.isEmpty() || !off.isDamageable()) {
            return;
        }
        int next = off.getDamage() + amount;
        if (next >= off.getMaxDamage()) {
            this.equipStack(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            playVanillaSound(world, "entity.item.break", 0.8f, 1.0f);
        } else {
            off.setDamage(next);
        }
    }

    private boolean isUnsafeFood(ItemStack stack) {
        return stack.isOf(Items.ROTTEN_FLESH)
                || stack.isOf(Items.SPIDER_EYE)
                || stack.isOf(Items.PUFFERFISH)
                || stack.isOf(Items.POISONOUS_POTATO)
                || stack.isOf(Items.SUSPICIOUS_STEW)
                || stack.isOf(Items.CHORUS_FRUIT);
    }

    private void tickAutoArmor() {
        EquipmentSlot[] armorSlots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : armorSlots) {
            double currentScore = getArmorScore(this.getEquippedStack(slot), slot);
            int bestStorageSlot = -1;
            double bestScore = currentScore;

            for (int i = 0; i < this.storage.size(); i++) {
                double score = getArmorScore(this.storage.getStack(i), slot);
                if (score > 0.0 && score > bestScore + 0.01) {
                    bestScore = score;
                    bestStorageSlot = i;
                }
            }

            if (bestStorageSlot >= 0) {
                ItemStack oldArmor = this.getEquippedStack(slot).copy();
                ItemStack newArmor = this.storage.getStack(bestStorageSlot).copy();
                this.equipStack(slot, newArmor);
                this.storage.setStack(bestStorageSlot, oldArmor);
                this.storage.markDirty();
            }
        }
    }

    private double getArmorScore(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) {
            return 0.0;
        }
        EquippableComponent eq = stack.get(DataComponentTypes.EQUIPPABLE);
        if (eq == null || eq.slot() != slot) {
            return 0.0;
        }
        double[] score = new double[1];
        stack.applyAttributeModifiers(slot, (attr, mod) -> {
            if (attr.equals(EntityAttributes.ARMOR)) {
                score[0] += mod.value() * 10.0;
            } else if (attr.equals(EntityAttributes.ARMOR_TOUGHNESS)) {
                score[0] += mod.value() * 3.0;
            }
        });
        return score[0];
    }

    private int equipBestWeaponFromStorage() {
        double currentScore = isRangedWeapon(this.getMainHandStack()) ? 0.0 : getWeaponScore(this.getMainHandStack());
        int bestSlot = -1;
        double bestScore = currentScore;

        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack candidate = this.storage.getStack(i);
            if (isRangedWeapon(candidate)) {
                continue;
            }
            double score = getWeaponScore(candidate);
            if (score > bestScore + 0.01) {
                bestScore = score;
                bestSlot = i;
            }
        }

        if (bestSlot >= 0) {
            swapMainHandWithStorage(bestSlot);
            return bestSlot;
        }
        return -1;
    }

    private double getWeaponScore(ItemStack stack) {
        if (stack.isEmpty() || isRangedWeapon(stack)) {
            return 0.0;
        }
        double[] dmg = new double[1];
        stack.applyAttributeModifiers(EquipmentSlot.MAINHAND, (attr, mod) -> {
            if (attr.equals(EntityAttributes.ATTACK_DAMAGE)) {
                dmg[0] += mod.value();
            }
        });
        if (stack.isIn(ItemTags.SWORDS)) {
            return dmg[0] + 100.0;
        }
        if (stack.isIn(ItemTags.AXES)) {
            return dmg[0] + 50.0;
        }
        return dmg[0] > 0.0 ? dmg[0] : 0.0;
    }

    void swapMainHandWithStorage(int slot) {
        if (slot < 0 || slot >= this.storage.size()) {
            return;
        }
        ItemStack inHand = this.getMainHandStack().copy();
        ItemStack inSlot = this.storage.getStack(slot).copy();
        this.setStackInHand(Hand.MAIN_HAND, inSlot);
        this.storage.setStack(slot, inHand);
        this.storage.markDirty();
    }

    private void restoreSavedTool() {
        if (this.savedToolSlot >= 0 && this.savedToolSlot < this.storage.size()) {
            swapMainHandWithStorage(this.savedToolSlot);
        }
        this.savedToolSlot = -1;
    }

    private void invalidateMineCache() {
        this.cachedLayerBlocks.clear();
        this.cachedLayerY = Integer.MIN_VALUE;
        this.layerCacheValid = false;
        this.scanInProgress = false;
        this.miningAI.clearSkipped();
    }

    private boolean isOreBlock(Identifier id) {
        String path = id.getPath();
        return path.endsWith("_ore") || path.equals("ancient_debris") || path.equals("glowstone");
    }

    private void tickAreaBorderParticles(ServerWorld world) {
        if (!this.showAreaBorder) {
            return;
        }
        if (this.areaPos1 != null && this.areaPos2 == null) {
            double cx = this.areaPos1.getX() + 0.5;
            double cy = this.areaPos1.getY() + 0.5;
            double cz = this.areaPos1.getZ() + 0.5;
            if (world.getClosestPlayer(cx, cy, cz, 64.0, false) != null) {
                DustParticleEffect dust = new DustParticleEffect(0x55FFFF, 1.2f);
                world.spawnParticles(dust, cx, cy, cz, 2, 0.35, 0.35, 0.35, 0.0);
            }
            return;
        }
        if (!hasArea()) {
            return;
        }
        double minX = Math.min(this.areaPos1.getX(), this.areaPos2.getX());
        double minY = Math.min(this.areaPos1.getY(), this.areaPos2.getY());
        double minZ = Math.min(this.areaPos1.getZ(), this.areaPos2.getZ());
        double maxX = Math.max(this.areaPos1.getX(), this.areaPos2.getX()) + 1.0;
        double maxY = Math.max(this.areaPos1.getY(), this.areaPos2.getY()) + 1.0;
        double maxZ = Math.max(this.areaPos1.getZ(), this.areaPos2.getZ()) + 1.0;
        if (world.getClosestPlayer((minX + maxX) * 0.5, (minY + maxY) * 0.5, (minZ + maxZ) * 0.5, 64.0, false) == null) {
            return;
        }
        double step = Math.max(1.0, Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)) / 24.0);
        DustParticleEffect dust = new DustParticleEffect(0x00FFAA, 1.0f);
        spawnEdge(world, dust, minX, minY, minZ, maxX, minY, minZ, step);
        spawnEdge(world, dust, minX, minY, maxZ, maxX, minY, maxZ, step);
        spawnEdge(world, dust, minX, maxY, minZ, maxX, maxY, minZ, step);
        spawnEdge(world, dust, minX, maxY, maxZ, maxX, maxY, maxZ, step);
        spawnEdge(world, dust, minX, minY, minZ, minX, minY, maxZ, step);
        spawnEdge(world, dust, maxX, minY, minZ, maxX, minY, maxZ, step);
        spawnEdge(world, dust, minX, maxY, minZ, minX, maxY, maxZ, step);
        spawnEdge(world, dust, maxX, maxY, minZ, maxX, maxY, maxZ, step);
        spawnEdge(world, dust, minX, minY, minZ, minX, maxY, minZ, step);
        spawnEdge(world, dust, maxX, minY, minZ, maxX, maxY, minZ, step);
        spawnEdge(world, dust, minX, minY, maxZ, minX, maxY, maxZ, step);
        spawnEdge(world, dust, maxX, minY, maxZ, maxX, maxY, maxZ, step);
    }

    private void spawnEdge(ServerWorld world, DustParticleEffect dust, double x1, double y1, double z1, double x2, double y2, double z2, double step) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int count = Math.max(1, (int) Math.ceil(len / step));
        for (int i = 0; i <= count; i++) {
            double t = (double) i / count;
            world.spawnParticles(dust, x1 + dx * t, y1 + dy * t, z1 + dz * t, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private void tickAutoTorch(ServerWorld world, boolean forceSpacing) {
        if (this.torchCooldown > 0) {
            return;
        }
        BlockPos pos = this.getBlockPos();
        if (!world.isInBuildLimit(pos)) {
            return;
        }
        if (forceSpacing) {
            if (this.lastTorchPos != null && this.lastTorchPos.getManhattanDistance(pos) < 6) {
                return;
            }
        } else if (world.getLightLevel(LightType.BLOCK, pos) > 6) {
            return;
        }
        BlockState current = world.getBlockState(pos);
        if (!current.isReplaceable() || !world.getFluidState(pos).isEmpty()) {
            return;
        }
        BlockState torchState = Blocks.TORCH.getDefaultState();
        if (!torchState.canPlaceAt(world, pos)) {
            return;
        }
        int slot = findTorchSlot();
        if (slot < 0) {
            return;
        }
        world.setBlockState(pos, torchState);
        BlockSoundGroup sg = torchState.getSoundGroup();
        world.playSound(this, pos, sg.getPlaceSound(), SoundCategory.BLOCKS, 0.7f, 1.0f);
        if (slot == 100) {
            this.getOffHandStack().decrement(1);
        } else {
            ItemStack st = this.storage.getStack(slot);
            st.decrement(1);
            if (st.isEmpty()) this.storage.setStack(slot, ItemStack.EMPTY);
            this.storage.markDirty();
        }
        this.lastTorchPos = pos.toImmutable();
        this.torchCooldown = 20;
    }

    private int findTorchSlot() {
        return this.miningAI.ensureTorchSlot(this);
    }

    int findFillerBlockSlot() {
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack st = this.storage.getStack(i);
            if (isCheapFillerBlock(st)) {
                return i;
            }
        }
        return -1;
    }

    private boolean isCheapFillerBlock(ItemStack stack) {
        return stack.isOf(Items.COBBLESTONE)
                || stack.isOf(Items.COBBLED_DEEPSLATE)
                || stack.isOf(Items.STONE)
                || stack.isOf(Items.DIRT)
                || stack.isOf(Items.NETHERRACK)
                || stack.isOf(Items.ANDESITE)
                || stack.isOf(Items.DIORITE)
                || stack.isOf(Items.GRANITE)
                || stack.isOf(Items.TUFF)
                || stack.isOf(Items.DEEPSLATE)
                || stack.isOf(Items.SANDSTONE);
    }

    @Nullable
    private BlockPos findTopFallingBlock(ServerWorld world, BlockPos targetPos) {
        BlockPos cur = targetPos.up();
        if (!world.isInBuildLimit(cur) || !(world.getBlockState(cur).getBlock() instanceof FallingBlock)) {
            return null;
        }
        int steps = 0;
        while (steps < 24 && world.isInBuildLimit(cur.up()) && world.getBlockState(cur.up()).getBlock() instanceof FallingBlock) {
            cur = cur.up();
            steps++;
        }
        return isMineable(world, cur) ? cur : null;
    }

    private void expandVein(ServerWorld world, BlockPos origin, Block targetBlock) {
        Set<BlockPos> visited = new LinkedHashSet<>();
        Queue<BlockPos> bfs = new ArrayDeque<>();
        visited.add(origin.toImmutable());
        bfs.add(origin.toImmutable());

        int added = 0;
        while (!bfs.isEmpty() && added < 64) {
            BlockPos cur = bfs.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos next = cur.add(dx, dy, dz);
                        if (!visited.add(next) || !world.isInBuildLimit(next)) continue;
                        if (hasArea() && !isInsideArea(next)) continue;
                        if (world.getBlockState(next).isOf(targetBlock) && isMineable(world, next)) {
                            this.veinQueue.add(next);
                            bfs.add(next);
                            added++;
                            if (added >= 64) return;
                        }
                    }
                }
            }
        }
    }

    private boolean isInsideArea(BlockPos pos) {
        if (!hasArea()) return true;
        int minX = Math.min(this.areaPos1.getX(), this.areaPos2.getX());
        int maxX = Math.max(this.areaPos1.getX(), this.areaPos2.getX());
        int minY = Math.min(this.areaPos1.getY(), this.areaPos2.getY());
        int maxY = Math.max(this.areaPos1.getY(), this.areaPos2.getY());
        int minZ = Math.min(this.areaPos1.getZ(), this.areaPos2.getZ());
        int maxZ = Math.max(this.areaPos1.getZ(), this.areaPos2.getZ());
        return pos.getX() >= minX && pos.getX() <= maxX
                && pos.getY() >= minY && pos.getY() <= maxY
                && pos.getZ() >= minZ && pos.getZ() <= maxZ;
    }

    private void ensureStairStep(ServerWorld world, BlockPos minedPos) {
        Direction forward = this.mineFacing;
        int dist = (minedPos.getX() - this.mineOrigin.getX()) * forward.getOffsetX()
                + (minedPos.getZ() - this.mineOrigin.getZ()) * forward.getOffsetZ();
        if (dist < 0 || minedPos.getY() != this.mineOrigin.getY() - dist) {
            return;
        }
        BlockPos below = minedPos.down();
        if (!world.isInBuildLimit(below)) return;
        BlockState belowState = world.getBlockState(below);
        if (!belowState.isAir() && belowState.getFluidState().isEmpty()) {
            return;
        }
        int fillerSlot = findFillerBlockSlot();
        if (fillerSlot < 0) return;
        ItemStack filler = this.storage.getStack(fillerSlot);
        if (filler.getItem() instanceof BlockItem blockItem) {
            world.setBlockState(below, blockItem.getBlock().getDefaultState());
            filler.decrement(1);
            if (filler.isEmpty()) this.storage.setStack(fillerSlot, ItemStack.EMPTY);
            this.storage.markDirty();
        }
    }

    private void ensureTunnelFloor(ServerWorld world, BlockPos minedPos) {
        if (minedPos.getY() != this.mineOrigin.getY()) {
            return;
        }
        BlockPos below = minedPos.down();
        if (!world.isInBuildLimit(below)) {
            return;
        }
        BlockState belowState = world.getBlockState(below);
        if (!belowState.isAir() && belowState.getFluidState().isEmpty() && !belowState.isReplaceable()) {
            return;
        }
        int fillerSlot = findFillerBlockSlot();
        if (fillerSlot < 0) {
            return;
        }
        ItemStack filler = this.storage.getStack(fillerSlot);
        if (filler.getItem() instanceof BlockItem blockItem) {
            world.setBlockState(below, blockItem.getBlock().getDefaultState());
            filler.decrement(1);
            if (filler.isEmpty()) this.storage.setStack(fillerSlot, ItemStack.EMPTY);
            this.storage.markDirty();
        }
    }

    private void tickDeposit(ServerWorld world) {
        if (this.depositPos == null) {
            this.depositingLoot = false;
            this.depositReturnPos = null;
            return;
        }
        Vec3d target = Vec3d.ofCenter(this.depositPos);
        double distSq = this.squaredDistanceTo(target);
        if (distSq > 16.0) {
            this.getNavigation().startMovingTo(target.x, this.depositPos.getY(), target.z, 1.25);
            this.depositStuckTicks++;
            if (this.depositStuckTicks >= 80) {
                BlockPos safe = findSafeTeleportPos(world, this.depositPos);
                BlockPos dest = safe != null ? safe : this.depositPos.up();
                this.requestTeleport(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5);
                this.depositStuckTicks = 0;
            }
            return;
        }
        this.getNavigation().stop();
        this.depositStuckTicks = 0;
        int moved = unloadToDepositChest(world, this.depositPos);
        if (moved == 0 && countUsedStorageSlots() >= DEPOSIT_THRESHOLD) {
            if (this.notifyCooldown <= 0) {
                notifyNearbyPlayers(world, "Сундук склада у " + getHelperLabel() + " заполнен! Освободите место.");
                this.notifyCooldown = 200;
            }
            this.depositingLoot = false;
            this.task = HelperTask.IDLE;
            return;
        }
        this.depositingLoot = false;
        if (this.depositReturnPos != null) {
            this.combatReturnPos = this.depositReturnPos;
            this.returningFromCombat = true;
            this.returnTimeout = 0;
            this.depositReturnPos = null;
        }
    }

    private int unloadToDepositChest(ServerWorld world, BlockPos center) {
        List<Inventory> chests = HelperCraftManager.findOutputContainers(world, center);
        if (chests.isEmpty()) {
            if (this.notifyCooldown <= 0) {
                notifyNearbyPlayers(world, "По указанным координатам склада нет сундука/бочки!");
                this.notifyCooldown = 200;
            }
            return 0;
        }

        boolean keptFood = false;
        boolean keptTorch = false;
        boolean keptFiller = false;
        boolean keptOminous = false;
        int movedCount = 0;

        for (int slot = 0; slot < this.storage.size(); slot++) {
            ItemStack stack = this.storage.getStack(slot);
            if (stack.isEmpty()) continue;

            if (stack.isDamageable() || stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
                    || stack.get(DataComponentTypes.EQUIPPABLE) != null) {
                continue;
            }
            if (!keptFood && stack.get(DataComponentTypes.FOOD) != null && !isUnsafeFood(stack)) {
                keptFood = true;
                continue;
            }
            if (!keptTorch && stack.isOf(Items.TORCH)) {
                keptTorch = true;
                continue;
            }
            if (!keptFiller && isCheapFillerBlock(stack)) {
                keptFiller = true;
                continue;
            }
            if (!keptOminous && stack.isOf(Items.OMINOUS_BOTTLE)) {
                keptOminous = true;
                continue;
            }

            int before = stack.getCount();
            for (Inventory chest : chests) {
                if (stack.isEmpty()) break;
                insertIntoInventory(chest, stack);
            }
            if (stack.getCount() != before) {
                movedCount += (before - stack.getCount());
                if (stack.isEmpty()) this.storage.setStack(slot, ItemStack.EMPTY);
                this.storage.markDirty();
            }
        }
        return movedCount;
    }

    void insertIntoInventory(Inventory inv, ItemStack stack) {
        for (int i = 0; i < inv.size() && !stack.isEmpty(); i++) {
            ItemStack dst = inv.getStack(i);
            if (!dst.isEmpty() && ItemStack.areItemsAndComponentsEqual(dst, stack) && dst.getCount() < dst.getMaxCount()) {
                int move = Math.min(stack.getCount(), dst.getMaxCount() - dst.getCount());
                dst.increment(move);
                stack.decrement(move);
                inv.markDirty();
            }
        }
        for (int i = 0; i < inv.size() && !stack.isEmpty(); i++) {
            if (inv.getStack(i).isEmpty()) {
                int move = Math.min(stack.getCount(), inv.getMaxCountPerStack());
                inv.setStack(i, stack.split(move));
                inv.markDirty();
            }
        }
    }

    private boolean isToolUsable(ItemStack stack) {
        if (this.getEntityWorld() instanceof ServerWorld sw) {
            return this.miningAI.isToolUsable(sw, this, stack);
        }
        return !this.toolDurability || stack.isEmpty() || !stack.isDamageable()
                || (stack.getMaxDamage() - stack.getDamage()) > 2;
    }

    private void damageMainHandTool(ServerWorld world) {
        ItemStack held = this.getMainHandStack();
        if (!this.toolDurability || held.isEmpty() || !held.isDamageable()) {
            return;
        }
        if (this.miningAI.shouldConsumeDurability(world, held)) {
            if ((held.getMaxDamage() - held.getDamage()) > 2) {
                held.setDamage(held.getDamage() + 1);
            }
        }
        if (this.miningAI.isLowMendingTool(world, held)) {
            this.miningAI.tryMendToolNow(world, this, held, (held.getMaxDamage() - held.getDamage()) <= 2);
        }
        if ((held.getMaxDamage() - held.getDamage()) <= 2) {
            this.miningAI.protectAndMendMainHand(world, this);
        }
    }

    int findEmptyStorageSlot() {
        for (int i = 0; i < this.storage.size(); i++) {
            if (this.storage.getStack(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

// === КОНЕЦ ЧАСТИ 3/4 ===
private boolean isProtectedFromBurn(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (stack.isDamageable() || stack.get(DataComponentTypes.EQUIPPABLE) != null) {
            return true;
        }
        if (stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
                || stack.isIn(ItemTags.PICKAXES) || stack.isIn(ItemTags.SHOVELS)
                || stack.isIn(ItemTags.HOES)) {
            return true;
        }
        return stack.isOf(Items.TOTEM_OF_UNDYING)
                || stack.isOf(Items.GOLDEN_APPLE)
                || stack.isOf(Items.ENCHANTED_GOLDEN_APPLE)
                || stack.isOf(Items.OMINOUS_BOTTLE)
                || stack.isOf(Items.EXPERIENCE_BOTTLE);
    }

    private void addBurnItems(Item... items) {
        for (Item item : items) {
            if (item != null && item != Items.AIR) {
                this.burnFilter.add(Registries.ITEM.getId(item));
            }
        }
    }

    private List<Identifier> getDistinctBurnableItemsInStorage() {
        List<Identifier> result = new ArrayList<>();
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack st = this.storage.getStack(i);
            if (!st.isEmpty() && !isProtectedFromBurn(st)) {
                Identifier id = Registries.ITEM.getId(st.getItem());
                if (!result.contains(id)) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    @Nullable
    private Identifier resolveCurrentBurnPickId() {
        List<Identifier> items = getDistinctBurnableItemsInStorage();
        if (items.isEmpty()) {
            return null;
        }
        if (this.burnPickId != null && items.contains(this.burnPickId)) {
            return this.burnPickId;
        }
        this.burnPickId = items.get(0);
        return this.burnPickId;
    }

    private String getBurnPickDisplayName() {
        Identifier id = resolveCurrentBurnPickId();
        if (id == null) {
            return "инвентарь пуст";
        }
        Item it = Registries.ITEM.get(id);
        return it == Items.AIR ? "—" : it.getName().getString();
    }

    private String buildBurnListPreview() {
        if (this.burnFilter.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Identifier id : this.burnFilter) {
            Item it = Registries.ITEM.get(id);
            if (it == Items.AIR) continue;
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(it.getName().getString());
        }
        return sb.toString();
    }

    private int burnMatchingItems(ServerWorld world, boolean keepFillerStackWhileMining) {
        if (this.burnFilter.isEmpty()) {
            return 0;
        }
        boolean keepOneFiller = keepFillerStackWhileMining && this.task == HelperTask.MINE && this.sealFluids;
        boolean keptFiller = false;
        int burned = 0;

        for (int slot = 0; slot < this.storage.size(); slot++) {
            ItemStack st = this.storage.getStack(slot);
            if (st.isEmpty() || isProtectedFromBurn(st)) {
                continue;
            }
            Identifier id = Registries.ITEM.getId(st.getItem());
            if (!this.burnFilter.contains(id)) {
                continue;
            }
            if (keepOneFiller && !keptFiller && isCheapFillerBlock(st)) {
                keptFiller = true;
                continue;
            }
            burned += st.getCount();
            this.storage.setStack(slot, ItemStack.EMPTY);
        }

        if (burned > 0) {
            this.storage.markDirty();
            this.totalBurnedCount += burned;
            playVanillaSound(world, "block.lava.extinguish", 0.55f, 1.15f + this.random.nextFloat() * 0.25f);
            world.spawnParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 1.0, this.getZ(), 8, 0.3, 0.35, 0.3, 0.03);
            world.spawnParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 1.2, this.getZ(), 5, 0.25, 0.25, 0.25, 0.02);
        }
        return burned;
    }

    private void syncOpenPanels(ServerWorld world) {
        for (ServerPlayerEntity player : world.getServer().getPlayerManager().getPlayerList()) {
            if (player.currentScreenHandler instanceof HelperScreenHandler handler && handler.isForEntity(this)) {
                HelperNetworking.sendHelperPanel(player, this);
            }
        }
    }

    private String getDimensionLabel() {
        String path = this.getEntityWorld().getRegistryKey().getValue().getPath();
        return switch (path) {
            case "overworld" -> "Обычный мир";
            case "the_nether" -> "Незер";
            case "the_end" -> "Энд";
            default -> path;
        };
    }

    public HelperNetworking.HelperSummary buildSummary(ServerPlayerEntity viewer) {
        List<ItemStack> preview = new ArrayList<>(7);
        preview.add(this.getMainHandStack().copy());
        for (int i = 0; i < this.storage.size() && preview.size() < 7; i++) {
            ItemStack st = this.storage.getStack(i);
            if (!st.isEmpty()) {
                preview.add(st.copy());
            }
        }
        int dist = this.getEntityWorld() == viewer.getEntityWorld()
                ? (int) Math.round(Math.sqrt(this.squaredDistanceTo(viewer)))
                : -1;
        BlockPos p = this.getBlockPos();
        return new HelperNetworking.HelperSummary(
                this.getUuid(),
                getHelperLabel(),
                this.getSkinId(),
                this.isSlimSkin(),
                this.isArmorHidden(),
                this.isKnockedOut() ? "KNOCKOUT" : this.task.name(),
                this.isKnockedOut() ? "В нокауте" : this.task.getDisplayName(),
                this.getHealth(),
                this.getMaxHealth(),
                countUsedStorageSlots(),
                p.getX(), p.getY(), p.getZ(),
                getDimensionLabel(),
                dist,
                preview
        );
    }

    public HelperNetworking.HelperPanelSnapshot buildPanelSnapshot(ServerPlayerEntity viewer) {
        BlockPos p = this.getBlockPos();
        String areaText;
        if (hasArea()) {
            BlockPos a = this.areaPos1;
            BlockPos b = this.areaPos2;
            int dx = Math.abs(a.getX() - b.getX()) + 1;
            int dy = Math.abs(a.getY() - b.getY()) + 1;
            int dz = Math.abs(a.getZ() - b.getZ()) + 1;
            areaText = dx + "×" + dy + "×" + dz + " (" + ((long) dx * dy * dz) + " бл.)";
        } else if (this.areaPos1 != null) {
            areaText = "pos1 задан";
        } else if (this.areaPos2 != null) {
            areaText = "pos2 задан";
        } else {
            areaText = "не задана";
        }
        String depositText = this.depositPos != null
                ? (this.depositPos.getX() + " " + this.depositPos.getY() + " " + this.depositPos.getZ())
                : "не задан";
        String cInId = this.craftInputItem != null ? Registries.ITEM.getId(this.craftInputItem).toString() : "";
        String cInName = this.craftInputItem != null ? this.craftInputItem.getName().getString() : "Любой";
        String cOutId = this.craftTargetItem != null ? Registries.ITEM.getId(this.craftTargetItem).toString() : "";
        String cOutName = this.craftTargetItem != null ? this.craftTargetItem.getName().getString() : "Авто";
        return new HelperNetworking.HelperPanelSnapshot(
                this.getUuid(),
                getHelperLabel(),
                this.getSkinId(),
                this.isSlimSkin(),
                this.isArmorHidden(),
                this.isKnockedOut() ? "KNOCKOUT" : this.task.name(),
                this.getHealth(),
                this.getMaxHealth(),
                countUsedStorageSlots(),
                p.getX(), p.getY(), p.getZ(),
                getDimensionLabel(),
                this.mineMode,
                this.mineRadius,
                this.tunnelWidth,
                this.tunnelHeight,
                this.tunnelLength,
                this.stairTargetY,
                this.autoTeleport,
                this.autoTorch,
                this.sealFluids,
                this.toolDurability,
                this.showAreaBorder,
                hasArea(),
                areaText,
                this.depositPos != null,
                depositText,
                this.mineFilter.size(),
                this.mineBlacklist.size(),
                this.buildShape,
                this.buildParam1,
                this.buildParam2,
                this.lastGuiStatus,
                this.chunkloadRadius,
                this.raidPauseSeconds,
                this.craftRadius,
                cInId,
                cInName,
                cOutId,
                cOutName,
                this.craftToDeposit,
                this.lastCraftScan.containers().size(),
                this.lastCraftScan.targetCandidates().size(),
                this.craftTotalCrafted,
                this.autoBurn,
                this.burnFilter.size(),
                buildBurnListPreview(),
                getBurnPickDisplayName(),
                this.totalBurnedCount
        );
    }

    public HelperCraftManager.ScanReport refreshCraftScan(ServerWorld world) {
        this.lastCraftScan = HelperCraftManager.scan(
                world,
                this.getBlockPos(),
                this.craftRadius,
                this.craftInputItem,
                this.craftTargetItem,
                this.depositPos,
                this.craftToDeposit
        );
        return this.lastCraftScan;
    }

    public HelperCraftManager.CraftExecutionResult craftOnceNow(ServerWorld world) {
        HelperCraftManager.ScanReport report = refreshCraftScan(world);
        HelperCraftManager.CraftExecutionResult res = HelperCraftManager.executeOneCraft(
                world,
                this,
                report,
                this.craftInputItem,
                this.craftTargetItem,
                this.depositPos,
                this.craftToDeposit
        );
        this.lastGuiStatus = res.message();
        if (res.outcome() == HelperCraftManager.CraftOutcome.CRAFTED) {
            this.craftTotalCrafted += res.craftedStack().getCount();
            this.swingHand(Hand.MAIN_HAND);
            playVanillaSound(world, "block.crafter.craft", 0.7f, 1.0f);
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + 1.2, this.getZ(), 4, 0.25, 0.25, 0.25, 0.05);
        }
        return res;
    }

    public void applySettingFromGui(ServerPlayerEntity player, String key, int value) {
        switch (key) {
            case "task" -> {
                HelperTask[] values = HelperTask.values();
                if (value >= 0 && value < values.length) {
                    HelperTask chosen = values[value];
                    if (chosen == HelperTask.FOLLOW) {
                        this.setFollowTarget(player.getUuid());
                    }
                    this.assignTask(chosen, this.getBlockPos());
                    this.lastGuiStatus = "Задача: " + chosen.getDisplayName();
                }
            }
            case "chunk_radius_delta" -> {
                this.setChunkloadRadius(this.chunkloadRadius + value);
                int side = this.chunkloadRadius * 2 + 1;
                this.lastGuiStatus = "Прогрузка: " + side + "×" + side + " чанков (r=" + this.chunkloadRadius + ")";
            }
            case "raid_pause_delta" -> {
                this.setRaidPauseSeconds(this.raidPauseSeconds + value);
                this.lastGuiStatus = "Пауза между рейдами: " + this.raidPauseSeconds + " сек.";
            }
            case "craft_toggle" -> {
                if (this.task == HelperTask.CRAFT) {
                    this.assignTask(HelperTask.IDLE, this.getBlockPos());
                    this.lastGuiStatus = "Автокрафт остановлен";
                } else {
                    this.assignTask(HelperTask.CRAFT, this.getBlockPos());
                    if (this.getEntityWorld() instanceof ServerWorld sw) {
                        HelperCraftManager.ScanReport rep = refreshCraftScan(sw);
                        this.lastGuiStatus = "Крафт запущен (сундуков: " + rep.containers().size() + ", рецептов: " + rep.targetCandidates().size() + ")";
                    } else {
                        this.lastGuiStatus = "Автокрафт запущен";
                    }
                }
            }
            case "craft_scan" -> {
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    HelperCraftManager.ScanReport rep = refreshCraftScan(sw);
                    this.lastGuiStatus = "Сундуков: " + rep.containers().size() + " | Предметов: " + rep.inputCandidates().size() + " | Рецептов: " + rep.targetCandidates().size();
                }
            }
            case "craft_once" -> {
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    craftOnceNow(sw);
                }
            }
            case "craft_radius_delta" -> {
                this.setCraftRadius(this.craftRadius + value);
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    HelperCraftManager.ScanReport rep = refreshCraftScan(sw);
                    this.lastGuiStatus = "Радиус крафта: " + this.craftRadius + " бл. (сундуков: " + rep.containers().size() + ")";
                } else {
                    this.lastGuiStatus = "Радиус крафта: " + this.craftRadius + " бл.";
                }
            }
            case "craft_toggle_output" -> {
                this.craftToDeposit = !this.craftToDeposit;
                this.lastGuiStatus = "Куда складывать: " + (this.craftToDeposit ? "На склад (depositPos)" : "В инвентарь (100 слотов)");
            }
            case "craft_input_any" -> {
                this.craftInputItem = null;
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    refreshCraftScan(sw);
                }
                this.lastGuiStatus = "Входной предмет: Любой";
            }
            case "craft_input_hand" -> {
                ItemStack hand = player.getMainHandStack();
                if (!hand.isEmpty()) {
                    this.craftInputItem = hand.getItem();
                    if (this.getEntityWorld() instanceof ServerWorld sw) {
                        refreshCraftScan(sw);
                    }
                    this.lastGuiStatus = "Вход: " + this.craftInputItem.getName().getString();
                } else {
                    this.lastGuiStatus = "Возьмите предмет в руку!";
                }
            }
            case "craft_input_step" -> {
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    HelperCraftManager.ScanReport rep = HelperCraftManager.scan(
                            sw, this.getBlockPos(), this.craftRadius, null, null, this.depositPos, this.craftToDeposit
                    );
                    List<Item> candidates = new ArrayList<>();
                    candidates.add(null);
                    candidates.addAll(rep.inputCandidates());
                    int idx = 0;
                    for (int i = 0; i < candidates.size(); i++) {
                        if (candidates.get(i) == this.craftInputItem) {
                            idx = i;
                            break;
                        }
                    }
                    int step = value < 0 ? -1 : 1;
                    this.craftInputItem = candidates.get((idx + step + candidates.size()) % candidates.size());
                    refreshCraftScan(sw);
                    this.lastGuiStatus = "Вход: " + (this.craftInputItem != null ? this.craftInputItem.getName().getString() : "Любой");
                }
            }
            case "craft_target_auto" -> {
                this.craftTargetItem = null;
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    refreshCraftScan(sw);
                }
                this.lastGuiStatus = "Цель крафта: Авто";
            }
            case "craft_target_hand" -> {
                ItemStack hand = player.getMainHandStack();
                if (!hand.isEmpty()) {
                    this.craftTargetItem = hand.getItem();
                    if (this.getEntityWorld() instanceof ServerWorld sw) {
                        refreshCraftScan(sw);
                    }
                    this.lastGuiStatus = "Цель: " + this.craftTargetItem.getName().getString();
                } else {
                    this.lastGuiStatus = "Возьмите нужный предмет в руку!";
                }
            }
            case "craft_target_step" -> {
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    HelperCraftManager.ScanReport rep = HelperCraftManager.scan(
                            sw, this.getBlockPos(), this.craftRadius, this.craftInputItem, null, this.depositPos, this.craftToDeposit
                    );
                    List<Item> candidates = new ArrayList<>();
                    candidates.add(null);
                    candidates.addAll(rep.targetCandidates());
                    int idx = 0;
                    for (int i = 0; i < candidates.size(); i++) {
                        if (candidates.get(i) == this.craftTargetItem) {
                            idx = i;
                            break;
                        }
                    }
                    int step = value < 0 ? -1 : 1;
                    this.craftTargetItem = candidates.get((idx + step + candidates.size()) % candidates.size());
                    refreshCraftScan(sw);
                    this.lastGuiStatus = "Цель: " + (this.craftTargetItem != null ? this.craftTargetItem.getName().getString() : "Авто");
                }
            }
            case "burn_toggle" -> {
                this.autoBurn = !this.autoBurn;
                this.lastGuiStatus = "Авто-сжигание: " + (this.autoBurn ? "ВКЛ" : "ВЫКЛ");
            }
            case "burn_now" -> {
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    int burned = burnMatchingItems(sw, false);
                    this.lastGuiStatus = burned > 0
                            ? ("Сожжено предметов: " + burned + " шт.")
                            : "Нет подходящих предметов для сжигания";
                }
            }
            case "burn_clear" -> {
                this.burnFilter.clear();
                this.lastGuiStatus = "Список сжигания очищен";
            }
            case "burn_pick_step" -> {
                List<Identifier> items = getDistinctBurnableItemsInStorage();
                if (items.isEmpty()) {
                    this.burnPickId = null;
                    this.lastGuiStatus = "В инвентаре нет сжигаемых предметов";
                } else {
                    int idx = this.burnPickId != null ? items.indexOf(this.burnPickId) : -1;
                    int step = value < 0 ? -1 : 1;
                    int nextIdx = idx < 0 ? 0 : (idx + step + items.size()) % items.size();
                    this.burnPickId = items.get(nextIdx);
                    this.lastGuiStatus = "Выбрано: " + getBurnPickDisplayName();
                }
            }
            case "burn_add_picked" -> {
                Identifier pick = resolveCurrentBurnPickId();
                if (pick == null) {
                    this.lastGuiStatus = "Нет предмета для добавления";
                } else {
                    Item it = Registries.ITEM.get(pick);
                    if (isProtectedFromBurn(new ItemStack(it))) {
                        this.lastGuiStatus = "Этот предмет защищён от сжигания!";
                    } else {
                        this.burnFilter.add(pick);
                        this.lastGuiStatus = "+ Сжигание: " + it.getName().getString();
                    }
                }
            }
            case "burn_add_hand" -> {
                ItemStack hand = player.getMainHandStack();
                if (hand.isEmpty()) {
                    this.lastGuiStatus = "Возьмите блок/предмет в основную руку!";
                } else if (isProtectedFromBurn(hand)) {
                    this.lastGuiStatus = "Инструменты, броня, тотемы, яблоки и опыт защищены!";
                } else {
                    Identifier id = Registries.ITEM.getId(hand.getItem());
                    this.burnFilter.add(id);
                    this.lastGuiStatus = "+ Сжигание: " + hand.getItem().getName().getString();
                }
            }
            case "burn_remove_hand" -> {
                ItemStack hand = player.getMainHandStack();
                if (hand.isEmpty()) {
                    this.lastGuiStatus = "Возьмите блок/предмет в основную руку!";
                } else {
                    Identifier id = Registries.ITEM.getId(hand.getItem());
                    if (this.burnFilter.remove(id)) {
                        this.lastGuiStatus = "- Убрано из сжигания: " + hand.getItem().getName().getString();
                    } else {
                        this.lastGuiStatus = "Этого предмета нет в списке сжигания";
                    }
                }
            }
            case "burn_preset_mine" -> {
                addBurnItems(
                        Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE, Items.DEEPSLATE,
                        Items.DIRT, Items.GRAVEL, Items.TUFF, Items.ANDESITE,
                        Items.DIORITE, Items.GRANITE, Items.NETHERRACK, Items.BASALT, Items.BLACKSTONE
                );
                this.lastGuiStatus = "Добавлен пресет: Мусор шахты (" + this.burnFilter.size() + " шт.)";
            }
            case "burn_preset_cobble" -> {
                addBurnItems(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE);
                this.lastGuiStatus = "Добавлены булыжник и колотый глубинный сланец";
            }
            case "burn_preset_dirt" -> {
                addBurnItems(Items.DIRT, Items.GRAVEL, Items.SAND, Items.NETHERRACK);
                this.lastGuiStatus = "Добавлены земля, гравий, песок и незерак";
            }
            case "craft_clear" -> {
                this.craftInputItem = null;
                this.craftTargetItem = null;
                if (this.getEntityWorld() instanceof ServerWorld sw) {
                    refreshCraftScan(sw);
                }
                this.lastGuiStatus = "Фильтры крафта сброшены";
            }
            case "tp" -> {
                ServerWorld targetWorld = player.getEntityWorld();
                if (this.getEntityWorld() == targetWorld) {
                    this.requestTeleport(player.getX(), player.getY(), player.getZ());
                    this.setHomePos(player.getBlockPos());
                    this.lastGuiStatus = "Телепортирован к вам";
                } else {
                    this.teleport(targetWorld, player.getX(), player.getY(), player.getZ(), Set.of(), player.getYaw(), 0.0f, false);
                    HelperEntity moved = HelperNetworking.findHelperByUuid(targetWorld.getServer(), this.getUuid());
                    if (moved != null) {
                        moved.setHomePos(player.getBlockPos());
                        moved.lastGuiStatus = "Телепортирован в ваш мир";
                        moved.openInventoryScreen(player, HelperScreenHandler.TAB_TASKS);
                    }
                }
            }
            case "deposit_now" -> {
                if (this.depositPos == null) {
                    this.lastGuiStatus = "Сначала укажите склад во вкладке «Настр.»";
                } else {
                    this.startDepositNow();
                    this.lastGuiStatus = "Идёт выгружать добычу на склад";
                }
            }
            case "wand" -> {
                com.helperbot.command.HelperWandManager.giveWand(player, this);
                this.lastGuiStatus = "Разметчик области выдан в инвентарь";
            }
            case "build_shape" -> {
                this.buildShape = switch (value) {
                    case 1 -> "floor";
                    case 2 -> "box";
                    default -> "wall";
                };
                if ("box".equals(this.buildShape)) {
                    this.buildParam1 = Math.max(3, Math.min(15, this.buildParam1));
                    this.buildParam2 = this.buildParam1;
                }
                String shapeName = switch (this.buildShape) {
                    case "floor" -> "Пол";
                    case "box" -> "Коробка";
                    default -> "Стена";
                };
                this.lastGuiStatus = "Фигура стройки: " + shapeName;
            }
            case "build_p1_delta" -> {
                if ("box".equals(this.buildShape)) {
                    this.buildParam1 = Math.max(3, Math.min(15, this.buildParam1 + value));
                    this.buildParam2 = this.buildParam1;
                } else {
                    this.buildParam1 = Math.max(1, Math.min(20, this.buildParam1 + value));
                }
                this.lastGuiStatus = "Параметр 1: " + this.buildParam1;
            }
            case "build_p2_delta" -> {
                if ("box".equals(this.buildShape)) {
                    this.buildParam1 = Math.max(3, Math.min(15, this.buildParam1 + value));
                    this.buildParam2 = this.buildParam1;
                } else if ("floor".equals(this.buildShape)) {
                    this.buildParam2 = Math.max(1, Math.min(20, this.buildParam2 + value));
                } else {
                    this.buildParam2 = Math.max(1, Math.min(15, this.buildParam2 + value));
                }
                this.lastGuiStatus = "Параметр 2: " + this.buildParam2;
            }
            case "build_start" -> {
                this.setHomePos(this.getBlockPos());
                this.configureBuild(this.buildShape, this.buildParam1, this.buildParam2, player.getHorizontalFacing());
                this.assignTask(HelperTask.BUILD, this.getBlockPos());
                this.lastGuiStatus = "Стройка запущена!";
            }
            case "mine_mode" -> {
                switch (value) {
                    case 1 -> {
                        this.setMineModeTunnel(this.tunnelWidth, this.tunnelHeight, this.tunnelLength, player.getHorizontalFacing());
                        this.lastGuiStatus = "Режим: Туннель " + this.tunnelWidth + "×" + this.tunnelHeight;
                    }
                    case 2 -> {
                        this.setMineModeStair(this.stairTargetY, player.getHorizontalFacing());
                        this.lastGuiStatus = "Режим: Лестница до Y=" + this.stairTargetY;
                    }
                    case 3 -> {
                        this.setMineModeVein();
                        this.lastGuiStatus = "Режим: Жилы целиком";
                    }
                    default -> {
                        this.setMineModeQuarry();
                        this.lastGuiStatus = "Режим: Карьер (сверху вниз)";
                    }
                }
            }
            case "mine_radius_delta" -> {
                this.setMineRadius(this.mineRadius + value);
                this.lastGuiStatus = "Радиус копки: " + this.mineRadius;
            }
            case "tunnel_size" -> {
                int w = switch (value) {
                    case 1 -> 2;
                    case 2 -> 3;
                    default -> 1;
                };
                int h = w == 3 ? 3 : 2;
                this.setMineModeTunnel(w, h, this.tunnelLength, player.getHorizontalFacing());
                this.lastGuiStatus = "Туннель: " + w + "×" + h;
            }
            case "tunnel_len_delta" -> {
                this.tunnelLength = Math.max(1, Math.min(128, this.tunnelLength + value));
                this.lastGuiStatus = "Длина туннеля: " + this.tunnelLength;
            }
            case "stair_y_delta" -> {
                this.stairTargetY = Math.max(-63, Math.min(319, this.stairTargetY + value));
                this.lastGuiStatus = "Цель лестницы: Y=" + this.stairTargetY;
            }
            case "toggle_autotorch" -> {
                this.setAutoTorch(!this.autoTorch);
                this.lastGuiStatus = "Авто-факелы: " + (this.autoTorch ? "ВКЛ" : "ВЫКЛ");
            }
            case "toggle_sealfluids" -> {
                this.setSealFluids(!this.sealFluids);
                this.lastGuiStatus = "Затыкать жидкости: " + (this.sealFluids ? "ВКЛ" : "ВЫКЛ");
            }
            case "toggle_durability" -> {
                this.setToolDurability(!this.toolDurability);
                this.lastGuiStatus = "Защита прочности: " + (this.toolDurability ? "ВКЛ" : "ВЫКЛ");
            }
            case "toggle_autotp" -> {
                this.setAutoTeleport(!this.autoTeleport);
                this.lastGuiStatus = "Авто-телепорт: " + (this.autoTeleport ? "ВКЛ" : "ВЫКЛ");
            }
            case "toggle_armor" -> {
                this.setArmorHidden(!this.isArmorHidden());
                HelperNetworking.syncSkinToTracking(this);
                HelperNetworking.syncSkinToPlayer(this, player);
                this.lastGuiStatus = "Броня: " + (this.isArmorHidden() ? "СКРЫТА" : "ВИДНА");
            }
            case "toggle_border" -> {
                this.setShowAreaBorder(!this.showAreaBorder);
                this.lastGuiStatus = "Подсветка границ: " + (this.showAreaBorder ? "ВКЛ" : "ВЫКЛ");
            }
            case "area_pos1" -> {
                this.setAreaPos1(player.getBlockPos());
                BlockPos a = player.getBlockPos();
                this.lastGuiStatus = "pos1 = " + a.getX() + " " + a.getY() + " " + a.getZ();
            }
            case "area_pos2" -> {
                this.setAreaPos2(player.getBlockPos());
                BlockPos b = player.getBlockPos();
                this.lastGuiStatus = "pos2 = " + b.getX() + " " + b.getY() + " " + b.getZ();
            }
            case "area_clear" -> {
                this.clearArea();
                this.lastGuiStatus = "Область сброшена";
            }
            case "deposit_set" -> {
                ServerWorld pw = player.getEntityWorld();
                BlockPos origin = player.getBlockPos();
                BlockPos found = null;
                double bestDistSq = Double.MAX_VALUE;
                for (int dx = -5; dx <= 5; dx++) {
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dz = -5; dz <= 5; dz++) {
                            BlockPos cand = origin.add(dx, dy, dz);
                            if (pw.getBlockEntity(cand) instanceof Inventory) {
                                double d = cand.getSquaredDistance(origin);
                                if (d < bestDistSq) {
                                    bestDistSq = d;
                                    found = cand;
                                }
                            }
                        }
                    }
                }
                if (found != null) {
                    this.setDepositPos(found);
                    this.lastGuiStatus = "Склад: " + found.getX() + " " + found.getY() + " " + found.getZ();
                } else {
                    this.lastGuiStatus = "Рядом нет сундука/бочки (≤5 бл.)";
                }
            }
            case "deposit_clear" -> {
                this.clearDepositPos();
                this.lastGuiStatus = "Склад сброшен";
            }
            case "wl_add_hand" -> {
                ItemStack hand = player.getMainHandStack();
                if (!hand.isEmpty() && hand.getItem() instanceof BlockItem blockItem) {
                    this.addMineBlock(blockItem.getBlock());
                    this.lastGuiStatus = "+ БС: " + Registries.BLOCK.getId(blockItem.getBlock()).getPath();
                } else {
                    this.lastGuiStatus = "Возьмите блок в основную руку!";
                }
            }
            case "wl_clear" -> {
                this.clearMineFilter();
                this.lastGuiStatus = "Белый список очищен";
            }
            case "bl_add_hand" -> {
                ItemStack hand = player.getMainHandStack();
                if (!hand.isEmpty() && hand.getItem() instanceof BlockItem blockItem) {
                    this.addMineBlacklistBlock(blockItem.getBlock());
                    this.lastGuiStatus = "+ ЧС: " + Registries.BLOCK.getId(blockItem.getBlock()).getPath();
                } else {
                    this.lastGuiStatus = "Возьмите блок в основную руку!";
                }
            }
            case "bl_clear" -> {
                this.clearMineBlacklist();
                this.lastGuiStatus = "Чёрный список очищен";
            }
            case "skin_step" -> {
                List<HelperSkinRegistry.SkinEntry> all = new ArrayList<>();
                all.add(HelperSkinRegistry.DEFAULT_ENTRY);
                all.addAll(HelperSkinRegistry.getAll());
                int idx = 0;
                for (int i = 0; i < all.size(); i++) {
                    if (all.get(i).id().equalsIgnoreCase(this.getSkinId())) {
                        idx = i;
                        break;
                    }
                }
                int step = value < 0 ? -1 : 1;
                HelperSkinRegistry.SkinEntry chosen = all.get((idx + step + all.size()) % all.size());
                this.setSkin(chosen.id(), chosen.slim());
                HelperNetworking.syncSkinToTracking(this);
                HelperNetworking.syncSkinToPlayer(this, player);
                this.lastGuiStatus = "Скин: " + chosen.name();
            }
            case "toggle_slim" -> {
                this.setSkin(this.getSkinId(), !this.isSlimSkin());
                HelperNetworking.syncSkinToTracking(this);
                HelperNetworking.syncSkinToPlayer(this, player);
                this.lastGuiStatus = "Модель: " + (this.isSlimSkin() ? "Slim (3px)" : "Wide (4px)");
            }
            case "remove" -> {
                String name = getHelperLabel();
                this.discard();
                player.sendMessage(Text.literal("§cПомощник '§e" + name + "§c' удалён."), false);
            }
            case "resurrect" -> {
                if (!this.isKnockedOut()) {
                    this.lastGuiStatus = "Помощник не в нокауте";
                } else {
                    int apple = consumePlayerGoldenApple(player);
                    if (apple > 0) {
                        resurrectFromKnockout(player.getEntityWorld(), apple == 2);
                    } else {
                        this.lastGuiStatus = "Нужно золотое яблоко в вашем инвентаре!";
                    }
                }
            }
            default -> {
            }
        }
    }

    public boolean isKnockedOut() {
        return this.dataTracker.get(KNOCKED_OUT);
    }

    public void setKnockedOut(boolean knockedOut) {
        this.dataTracker.set(KNOCKED_OUT, knockedOut);
    }

    private boolean tryTriggerTotem(ServerWorld world) {
        ItemStack totem = ItemStack.EMPTY;
        EquipmentSlot slotUsed = null;
        if (this.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) {
            totem = this.getOffHandStack();
            slotUsed = EquipmentSlot.OFFHAND;
        } else if (this.getMainHandStack().isOf(Items.TOTEM_OF_UNDYING)) {
            totem = this.getMainHandStack();
            slotUsed = EquipmentSlot.MAINHAND;
        }
        if (slotUsed == null) {
            return false;
        }
        totem.decrement(1);
        if (totem.isEmpty()) {
            this.equipStack(slotUsed, ItemStack.EMPTY);
        }
        this.setHealth(Math.max(4.0f, this.getMaxHealth() * 0.25f));
        this.clearStatusEffects();
        this.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 900, 1));
        this.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 100, 1));
        this.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 800, 0));
        world.sendEntityStatus(this, (byte) 35);
        playVanillaSound(world, "item.totem.use", 1.0f, 1.0f);
        world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, this.getX(), this.getY() + 1.0, this.getZ(), 28, 0.4, 0.6, 0.4, 0.25);
        notifyNearbyPlayers(world, "Тотем бессмертия спас помощника " + getHelperLabel() + "!");
        return true;
    }

    private void enterKnockout(ServerWorld world) {
        this.setKnockedOut(true);
        this.setHealth(1.0f);
        this.setPose(EntityPose.SLEEPING);
        this.getNavigation().stop();
        this.stopUsingItem();
        this.shieldRaisedTicks = 0;
        this.combatTargetUuid = null;
        this.returningFromCombat = false;
        this.depositingLoot = false;
        this.setVelocity(Vec3d.ZERO);
        this.extinguish();
        this.clearStatusEffects();
        BlockPos p = this.getBlockPos();
        this.lastGuiStatus = "В НОКАУТЕ — ПКМ золотым яблоком для воскрешения!";
        notifyNearbyPlayers(world, "§c" + getHelperLabel() + " в нокауте на [" + p.getX() + ", " + p.getY() + ", " + p.getZ() + "]! ПКМ золотым яблоком для воскрешения (100 слотов сохранены).");
    }

    private void tickKnockout(ServerWorld world) {
        this.getNavigation().stop();
        this.setPose(EntityPose.SLEEPING);
        Vec3d v = this.getVelocity();
        this.setVelocity(0.0, v.y, 0.0);
        this.knockoutParticleTicker++;
        if (this.knockoutParticleTicker >= 20) {
            this.knockoutParticleTicker = 0;
            DustParticleEffect red = new DustParticleEffect(0xFF4444, 1.2f);
            world.spawnParticles(red, this.getX(), this.getY() + 0.5, this.getZ(), 3, 0.35, 0.2, 0.35, 0.0);
        }
    }

    private void resurrectFromKnockout(ServerWorld world, boolean enchanted) {
        this.setKnockedOut(false);
        this.setPose(EntityPose.STANDING);
        this.setHealth(enchanted ? this.getMaxHealth() : Math.max(10.0f, this.getMaxHealth() * 0.6f));
        this.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, enchanted ? 400 : 160, 1));
        this.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 1200, enchanted ? 2 : 0));
        playVanillaSound(world, "entity.player.levelup", 0.9f, 1.1f);
        world.spawnParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.4, this.getZ(), 8, 0.4, 0.3, 0.4, 0.05);
        world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, this.getX(), this.getY() + 1.0, this.getZ(), 16, 0.3, 0.4, 0.3, 0.15);
        this.lastGuiStatus = "Воскрешён!";
    }

    private void rescueFromVoid(ServerWorld world) {
        BlockPos safe = this.hasHomePos ? findSafeTeleportPos(world, this.homePos) : null;
        if (safe == null && this.followTargetUuid != null) {
            ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(this.followTargetUuid);
            if (owner != null && owner.getEntityWorld() == world) {
                safe = findSafeTeleportPos(world, owner.getBlockPos());
            }
        }
        if (safe == null) {
            safe = world.getSpawnPoint().getPos();
        }
        this.requestTeleport(safe.getX() + 0.5, safe.getY() + 0.1, safe.getZ() + 0.5);
        this.setVelocity(Vec3d.ZERO);
        this.onLanding();
    }

    private int consumePlayerGoldenApple(PlayerEntity player) {
        if (player.isCreative()) {
            return 2;
        }
        int normalSlot = -1;
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack st = player.getInventory().getStack(i);
            if (st.isOf(Items.GOLDEN_APPLE)) {
                normalSlot = i;
                break;
            }
        }
        if (normalSlot >= 0) {
            player.getInventory().getStack(normalSlot).decrement(1);
            return 1;
        }
        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack st = player.getInventory().getStack(i);
            if (st.isOf(Items.ENCHANTED_GOLDEN_APPLE)) {
                st.decrement(1);
                return 2;
            }
        }
        return 0;
    }

    boolean tryPlaceTempBlock(ServerWorld world, BlockPos pos) {
        if (!world.isInBuildLimit(pos)) {
            return false;
        }
        BlockState current = world.getBlockState(pos);
        if (!current.isReplaceable()) {
            return false;
        }
        int fillerSlot = findFillerBlockSlot();
        if (fillerSlot < 0) {
            return false;
        }
        ItemStack filler = this.storage.getStack(fillerSlot);
        if (filler.getItem() instanceof BlockItem blockItem) {
            BlockState fillState = blockItem.getBlock().getDefaultState();
            world.setBlockState(pos, fillState);
            BlockSoundGroup sg = fillState.getSoundGroup();
            world.playSound(this, pos, sg.getPlaceSound(), SoundCategory.BLOCKS, 0.7f, 1.0f);
            this.swingHand(Hand.MAIN_HAND);
            filler.decrement(1);
            if (filler.isEmpty()) {
                this.storage.setStack(fillerSlot, ItemStack.EMPTY);
            }
            this.storage.markDirty();
            return true;
        }
        return false;
    }

    private void tickMiningMovementAssist(ServerWorld world, BlockPos targetPos) {
        this.miningAI.tickSmartMovementAssist(world, this, targetPos, new HelperMiningAI.MiningCallbacks() {
            @Override
            public boolean canBreakObstacle() {
                return HelperEntity.this.obstacleCooldown <= 0;
            }

            @Override
            public boolean tryMineObstacle(BlockPos pos) {
                if (HelperEntity.this.actionCooldown > 0) {
                    return false;
                }
                mineBlockDirect(world, pos, false);
                HelperEntity.this.obstacleCooldown = 6;
                HelperEntity.this.stuckTicks = 0;
                return true;
            }

            @Override
            public boolean canScaffold() {
                return HelperEntity.this.scaffoldCooldown <= 0;
            }

            @Override
            public void onScaffoldPlaced() {
                HelperEntity.this.scaffoldCooldown = 8;
                HelperEntity.this.stuckTicks = 0;
                HelperEntity.this.lastMoveCheckPos = new Vec3d(getX(), getY(), getZ());
            }

            @Override
            public int updateAndGetStuckTicks(boolean navStalled) {
                HelperEntity.this.stuckCheckTicker++;
                if (HelperEntity.this.stuckCheckTicker < 6) {
                    return HelperEntity.this.stuckTicks;
                }
                HelperEntity.this.stuckCheckTicker = 0;
                Vec3d cur = new Vec3d(getX(), getY(), getZ());
                if (HelperEntity.this.lastMoveCheckPos == null || cur.squaredDistanceTo(HelperEntity.this.lastMoveCheckPos) >= 0.08) {
                    HelperEntity.this.lastMoveCheckPos = cur;
                    HelperEntity.this.stuckTicks = navStalled ? 12 : 0;
                    return HelperEntity.this.stuckTicks;
                }
                HelperEntity.this.stuckTicks += (navStalled ? 12 : 6);
                return HelperEntity.this.stuckTicks;
            }

            @Override
            public void resetStuck() {
                HelperEntity.this.stuckTicks = 0;
                HelperEntity.this.lastMoveCheckPos = null;
            }
        });
    }

    private record RaidBottleCandidate(Inventory inventory, int slot, int amplifier, boolean regularPotion) {
    }

    private void tickRaidFarm(ServerWorld world) {
        if (this.depositPos != null && countUsedStorageSlots() >= DEPOSIT_THRESHOLD) {
            startDepositNow();
            return;
        }

        if (this.squaredDistanceTo(Vec3d.ofBottomCenter(this.homePos)) > 2.25) {
            this.getNavigation().startMovingTo(this.homePos.getX() + 0.5, this.homePos.getY(), this.homePos.getZ() + 0.5, 1.0);
        } else {
            this.getNavigation().stop();
        }

        Box killBox = this.getBoundingBox().expand(4.5, 3.0, 4.5);
        List<MobEntity> mobs = world.getEntitiesByClass(
                MobEntity.class,
                killBox,
                m -> isValidCombatTarget(m) && isHostileMob(m)
        );
        if (!mobs.isEmpty() && this.actionCooldown <= 0) {
            equipBestWeaponFromStorage();
            MobEntity first = mobs.get(0);
            this.getLookControl().lookAt(first, 30.0f, 30.0f);
            this.swingHand(Hand.MAIN_HAND);
            for (MobEntity mob : mobs) {
                if (mob.isAlive() && !mob.isRemoved()) {
                    this.tryAttack(world, mob);
                }
            }
            this.actionCooldown = 8;
        }

        if (world.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }

        Raid activeRaid = world.getRaidAt(this.getBlockPos());
        if (activeRaid == null) {
            activeRaid = world.getRaidAt(this.homePos);
        }
        boolean raidRunning = activeRaid != null && !activeRaid.isFinished() && !activeRaid.hasStopped();

        if (this.wasRaidRunning && !raidRunning) {
            this.raidBottleCooldown = Math.max(this.raidBottleCooldown, this.raidPauseSeconds * 20);
            this.lastGuiStatus = "Рейд завершён! Пауза " + this.raidPauseSeconds + " сек.";
        }
        this.wasRaidRunning = raidRunning;

        if (raidRunning || this.raidBottleCooldown > 0) {
            return;
        }
        if (this.hasStatusEffect(StatusEffects.RAID_OMEN) || this.hasStatusEffect(StatusEffects.BAD_OMEN)) {
            this.lastGuiStatus = "Эффект знамения уже активен — новую бутылку не пьём";
            return;
        }

        if (!world.isNearOccupiedPointOfInterest(this.getBlockPos())) {
            this.lastGuiStatus = "Рядом нет жителя с кроватью для рейда!";
            this.raidBottleCooldown = 100;
            if (this.notifyCooldown <= 0) {
                notifyNearbyPlayers(world, "Для старта рейда рядом с " + getHelperLabel() + " нужен житель, привязанный к кровати.");
                this.notifyCooldown = 200;
            }
            return;
        }

        RaidBottleCandidate candidate = findRaidOmenBottle(world);
        if (candidate == null) {
            this.lastGuiStatus = "Нужна Ominous Bottle (в инвентаре или сундуке)!";
            this.raidBottleCooldown = 100;
            if (this.notifyCooldown <= 0) {
                notifyNearbyPlayers(world, "У " + getHelperLabel() + " закончились Ominous Bottle для запуска рейда!");
                this.notifyCooldown = 200;
            }
            return;
        }

        FakePlayer fakePlayer = FakePlayer.get(world);
        fakePlayer.refreshPositionAndAngles(this.getX(), this.getY(), this.getZ(), this.getYaw(), 0.0f);
        fakePlayer.setStartRaidPos(this.getBlockPos());
        fakePlayer.addStatusEffect(new StatusEffectInstance(StatusEffects.RAID_OMEN, 600, candidate.amplifier()));
        Raid started = world.getRaidManager().startRaid(fakePlayer, this.getBlockPos());
        fakePlayer.removeStatusEffect(StatusEffects.RAID_OMEN);

        if (started != null) {
            consumeRaidBottleCandidate(candidate);
            playVanillaSound(world, "entity.generic.drink", 0.9f, 1.0f);
            world.spawnParticles(ParticleTypes.WITCH, this.getX(), this.getY() + 1.4, this.getZ(), 10, 0.3, 0.3, 0.3, 0.05);
            this.wasRaidRunning = true;
            this.raidBottleCooldown = Math.max(200, this.raidPauseSeconds * 20);
            this.lastGuiStatus = "Запущен рейд (ур. " + (candidate.amplifier() + 1) + ", пауза " + this.raidPauseSeconds + "с)";
            notifyNearbyPlayers(world, getHelperLabel() + " выпил зловещую бутылочку и запустил рейд (ур. " + (candidate.amplifier() + 1) + ")!");
        } else {
            this.raidBottleCooldown = Math.max(200, this.raidPauseSeconds * 20);
            this.lastGuiStatus = "Не удалось запустить рейд (бутылочка сохранена).";
        }
    }

    @Nullable
    private RaidBottleCandidate findRaidOmenBottle(ServerWorld world) {
        RaidBottleCandidate inStorage = findOminousBottleInInventory(this.storage);
        if (inStorage != null) {
            return inStorage;
        }
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack stack = this.storage.getStack(i);
            if (stack.isEmpty() || !stack.isOf(Items.POTION)) {
                continue;
            }
            PotionContentsComponent contents = stack.get(DataComponentTypes.POTION_CONTENTS);
            if (contents == null) {
                continue;
            }
            for (StatusEffectInstance eff : contents.getEffects()) {
                if (eff.getEffectType().equals(StatusEffects.BAD_OMEN)) {
                    int level = Math.max(0, Math.min(4, eff.getAmplifier()));
                    return new RaidBottleCandidate(this.storage, i, level, true);
                }
            }
        }

        BlockPos origin = this.getBlockPos();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    BlockEntity be = world.getBlockEntity(origin.add(dx, dy, dz));
                    if (be instanceof Inventory inv) {
                        RaidBottleCandidate inChest = findOminousBottleInInventory(inv);
                        if (inChest != null) {
                            return inChest;
                        }
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private RaidBottleCandidate findOminousBottleInInventory(Inventory inv) {
        for (int i = 0; i < inv.size(); i++) {
            ItemStack st = inv.getStack(i);
            if (!st.isEmpty() && st.isOf(Items.OMINOUS_BOTTLE)) {
                OminousBottleAmplifierComponent comp = st.get(DataComponentTypes.OMINOUS_BOTTLE_AMPLIFIER);
                int level = comp != null ? Math.max(0, Math.min(4, comp.value())) : 0;
                return new RaidBottleCandidate(inv, i, level, false);
            }
        }
        return null;
    }

    private void consumeRaidBottleCandidate(RaidBottleCandidate candidate) {
        Inventory inv = candidate.inventory();
        int slot = candidate.slot();
        if (slot < 0 || slot >= inv.size()) {
            return;
        }
        ItemStack st = inv.getStack(slot);
        if (st.isEmpty()) {
            return;
        }
        st.decrement(1);
        if (st.isEmpty()) {
            inv.setStack(slot, ItemStack.EMPTY);
        }
        if (candidate.regularPotion()) {
            this.storage.addStack(new ItemStack(Items.GLASS_BOTTLE));
            this.storage.markDirty();
        }
        inv.markDirty();
    }

    private void tickCraft(ServerWorld world) {
        if (this.craftCooldown > 0) {
            return;
        }
        HelperCraftManager.CraftExecutionResult res = craftOnceNow(world);
        if (res.outcome() == HelperCraftManager.CraftOutcome.CRAFTED) {
            this.craftCooldown = 20;
        } else {
            this.craftCooldown = 80;
            if ((res.outcome() == HelperCraftManager.CraftOutcome.STORAGE_FULL
                    || res.outcome() == HelperCraftManager.CraftOutcome.NO_CONTAINERS)
                    && this.notifyCooldown <= 0) {
                notifyNearbyPlayers(world, "[" + getHelperLabel() + "] " + res.message());
                this.notifyCooldown = 200;
            }
        }
    }

    private void tickFishing(ServerWorld world) {
        if (this.depositPos != null && countUsedStorageSlots() >= DEPOSIT_THRESHOLD) {
            startDepositNow();
            return;
        }

        if (this.squaredDistanceTo(Vec3d.ofBottomCenter(this.homePos)) > 2.25) {
            this.getNavigation().startMovingTo(this.homePos.getX() + 0.5, this.homePos.getY(), this.homePos.getZ() + 0.5, 1.0);
        } else {
            this.getNavigation().stop();
        }

        if (!ensureFishingRodEquipped(world)) {
            this.fishingCast = false;
            this.lastGuiStatus = "Нужна удочка (в инвентаре или сундуке)!";
            if (this.notifyCooldown <= 0) {
                notifyNearbyPlayers(world, "Помощнику " + getHelperLabel() + " нужна удочка для рыбалки!");
                this.notifyCooldown = 200;
            }
            return;
        }

        if (this.fishingWaterPos == null || !isFishableWater(world, this.fishingWaterPos)) {
            this.fishingWaterPos = findWaterForFishing(world);
            this.fishingCast = false;
            if (this.fishingWaterPos == null) {
                this.lastGuiStatus = "Рядом нет воды (≤5 бл.) для рыбалки!";
                if (this.notifyCooldown <= 0) {
                    notifyNearbyPlayers(world, "Рядом с " + getHelperLabel() + " нет воды (≤5 блоков) для рыбалки!");
                    this.notifyCooldown = 200;
                }
                return;
            }
        }

        Vec3d waterCenter = Vec3d.ofCenter(this.fishingWaterPos);
        this.getLookControl().lookAt(waterCenter.x, waterCenter.y, waterCenter.z);
        ItemStack rod = this.getMainHandStack();

        if (!this.fishingCast) {
            int lure = getEnchantmentLevel(world, rod, Enchantments.LURE);
            this.fishingWaitTicks = Math.max(40, this.random.nextBetween(100, 500) - lure * 100);
            this.fishingCast = true;
            this.swingHand(Hand.MAIN_HAND);
            playVanillaSound(world, "entity.fishing_bobber.throw", 0.5f, 0.8f);
            this.lastGuiStatus = isOpenWaterForFishing(world, this.fishingWaterPos)
                    ? "Рыбалка (открытая вода — есть сокровища)"
                    : "Рыбалка (малый водоём)";
            return;
        }

        if (this.fishingWaitTicks % 10 == 0) {
            world.spawnParticles(ParticleTypes.FISHING, waterCenter.x, this.fishingWaterPos.getY() + 0.95, waterCenter.z, 2, 0.25, 0.05, 0.25, 0.02);
        }

        boolean skyVisible = world.isSkyVisible(this.fishingWaterPos.up());
        if (skyVisible || this.random.nextBoolean()) {
            this.fishingWaitTicks--;
        }
        if (world.hasRain(this.fishingWaterPos.up()) && this.random.nextInt(4) == 0) {
            this.fishingWaitTicks--;
        }

        if (this.fishingWaitTicks <= 0) {
            int luck = getEnchantmentLevel(world, rod, Enchantments.LUCK_OF_THE_SEA);
            boolean openWater = isOpenWaterForFishing(world, this.fishingWaterPos);
            int fishW = Math.max(1, 85 - luck);
            int junkW = Math.max(0, 10 - 2 * luck);
            int treasureW = openWater ? (5 + 2 * luck) : 0;
            int totalW = fishW + junkW + treasureW;
            int roll = this.random.nextInt(Math.max(1, totalW));

            RegistryKey<LootTable> tableKey;
            if (roll < treasureW) {
                tableKey = LootTables.FISHING_TREASURE_GAMEPLAY;
            } else if (roll < treasureW + junkW) {
                tableKey = LootTables.FISHING_JUNK_GAMEPLAY;
            } else {
                tableKey = LootTables.FISHING_FISH_GAMEPLAY;
            }

            LootWorldContext ctx = new LootWorldContext.Builder(world)
                    .add(LootContextParameters.ORIGIN, waterCenter)
                    .add(LootContextParameters.TOOL, rod)
                    .add(LootContextParameters.THIS_ENTITY, this)
                    .luck((float) luck)
                    .build(LootContextTypes.FISHING);
            LootTable table = world.getServer().getReloadableRegistries().getLootTable(tableKey);
            List<ItemStack> drops = new ArrayList<>();
            table.generateLoot(ctx, world.getRandom().nextLong(), drops::add);

            String caughtName = "";
            for (ItemStack drop : drops) {
                if (caughtName.isEmpty() && !drop.isEmpty()) {
                    caughtName = drop.getName().getString();
                }
                ItemStack leftover = this.storage.addStack(drop);
                if (!leftover.isEmpty()) {
                    Block.dropStack(world, this.getBlockPos(), leftover);
                }
            }

            world.spawnParticles(ParticleTypes.SPLASH, waterCenter.x, this.fishingWaterPos.getY() + 1.0, waterCenter.z, 10, 0.25, 0.1, 0.25, 0.08);
            playVanillaSound(world, "entity.fishing_bobber.splash", 0.7f, 1.0f);
            playVanillaSound(world, "entity.fishing_bobber.retrieve", 0.6f, 1.0f);
            this.swingHand(Hand.MAIN_HAND);
            damageMainHandTool(world);
            addExperienceAndMend(world, this.random.nextBetween(1, 6));
            this.fishingCast = false;
            if (!caughtName.isEmpty()) {
                this.lastGuiStatus = "Поймал: " + caughtName;
            }
        }
    }

    private boolean ensureFishingRodEquipped(ServerWorld world) {
        ItemStack hand = this.getMainHandStack();
        if (hand.isOf(Items.FISHING_ROD) && isToolUsable(hand)) {
            return true;
        }
        for (int i = 0; i < this.storage.size(); i++) {
            ItemStack st = this.storage.getStack(i);
            if (st.isOf(Items.FISHING_ROD) && isToolUsable(st)) {
                swapMainHandWithStorage(i);
                return true;
            }
        }
        BlockPos origin = this.getBlockPos();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    BlockEntity be = world.getBlockEntity(origin.add(dx, dy, dz));
                    if (be instanceof Inventory inv) {
                        for (int slot = 0; slot < inv.size(); slot++) {
                            ItemStack st = inv.getStack(slot);
                            if (st.isOf(Items.FISHING_ROD) && isToolUsable(st)) {
                                ItemStack prev = this.getMainHandStack().copy();
                                this.setStackInHand(Hand.MAIN_HAND, st.copy());
                                inv.setStack(slot, prev);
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

    @Nullable
    private BlockPos findWaterForFishing(ServerWorld world) {
        BlockPos origin = this.getBlockPos();
        BlockPos bestAny = null;
        double bestAnyDist = Double.MAX_VALUE;
        BlockPos bestOpen = null;
        double bestOpenDist = Double.MAX_VALUE;

        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -3; dy <= 2; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    BlockPos pos = origin.add(dx, dy, dz);
                    if (!isFishableWater(world, pos)) {
                        continue;
                    }
                    double d = pos.getSquaredDistance(origin);
                    if (d < bestAnyDist) {
                        bestAnyDist = d;
                        bestAny = pos.toImmutable();
                    }
                    if (d < bestOpenDist && isOpenWaterForFishing(world, pos)) {
                        bestOpenDist = d;
                        bestOpen = pos.toImmutable();
                    }
                }
            }
        }
        return bestOpen != null ? bestOpen : bestAny;
    }

    private boolean isFishableWater(ServerWorld world, BlockPos pos) {
        return world.isInBuildLimit(pos)
                && world.isInBuildLimit(pos.up())
                && world.getFluidState(pos).isIn(FluidTags.WATER)
                && world.getBlockState(pos.up()).isAir();
    }

    private boolean isOpenWaterForFishing(ServerWorld world, BlockPos center) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos p = center.add(dx, 0, dz);
                if (!world.isInBuildLimit(p.down()) || !world.isInBuildLimit(p.up(2))) {
                    return false;
                }
                if (!world.getFluidState(p).isIn(FluidTags.WATER)
                        || !world.getFluidState(p.down()).isIn(FluidTags.WATER)) {
                    return false;
                }
                if (!world.getBlockState(p.up()).isAir() || !world.getBlockState(p.up(2)).isAir()) {
                    return false;
                }
            }
        }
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

    public int getStoredXp() {
        return this.storedXp;
    }

    public int takeStoredXp() {
        int amount = this.storedXp;
        this.storedXp = 0;
        return amount;
    }

    public void addExperienceAndMend(ServerWorld world, int amount) {
        if (amount <= 0) {
            return;
        }
        int remaining = repairAllMendingGear(world, amount);
        if (remaining > 0) {
            this.storedXp = Math.min(MAX_STORED_XP, this.storedXp + remaining);
        }
    }

    private void tickPickupXpAndMend(ServerWorld world) {
        Box xpBox = this.getBoundingBox().expand(4.0, 2.5, 4.0);
        List<ExperienceOrbEntity> orbs = world.getEntitiesByClass(
                ExperienceOrbEntity.class,
                xpBox,
                orb -> orb.isAlive() && !orb.isRemoved()
        );

        int gained = 0;
        for (ExperienceOrbEntity orb : orbs) {
            int value = Math.max(1, orb.getValue());
            gained += value;
            orb.discard();
        }

        int pool = this.storedXp + gained;
        if (pool <= 0) {
            return;
        }

        int leftover = repairAllMendingGear(world, pool);
        boolean repairedAny = (leftover < pool);
        this.storedXp = Math.min(MAX_STORED_XP, leftover);

        if (repairedAny) {
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + 1.2, this.getZ(), 3, 0.3, 0.3, 0.3, 0.05);
        }
        if (gained > 0 && this.xpSoundCooldown <= 0) {
            playVanillaSound(world, "entity.experience_orb.pickup", 0.25f, 0.55f + this.random.nextFloat() * 0.35f);
            this.xpSoundCooldown = 12;
        }
    }

    private int repairAllMendingGear(ServerWorld world, int xp) {
        return this.miningAI.repairAllMendingGear(world, this, xp);
    }

    @Override
    protected void writeCustomData(WriteView view) {
        super.writeCustomData(view);
        Inventories.writeData(view, this.storage.getHeldStacks(), true);
        view.putString("HelperTask", this.task.name());
        view.putBoolean("HasHomePos", this.hasHomePos);
        view.putInt("HomeX", this.homePos.getX());
        view.putInt("HomeY", this.homePos.getY());
        view.putInt("HomeZ", this.homePos.getZ());
        view.putInt("ChunkloadRadius", this.chunkloadRadius);
        view.putInt("RaidPauseSeconds", this.raidPauseSeconds);
        view.putInt("CraftRadius", this.craftRadius);
        view.putString("CraftInputItem", this.craftInputItem != null ? Registries.ITEM.getId(this.craftInputItem).toString() : "");
        view.putString("CraftTargetItem", this.craftTargetItem != null ? Registries.ITEM.getId(this.craftTargetItem).toString() : "");
        view.putBoolean("CraftToDeposit", this.craftToDeposit);
        view.putInt("CraftTotalCrafted", this.craftTotalCrafted);
        view.putInt("StoredXp", this.storedXp);
        view.putInt("MineRadius", this.mineRadius);
        view.putBoolean("AutoTeleport", this.autoTeleport);
        view.putString("FollowTarget", this.followTargetUuid != null ? this.followTargetUuid.toString() : "");
        view.putString("BuildShape", this.buildShape);
        view.putInt("BuildParam1", this.buildParam1);
        view.putInt("BuildParam2", this.buildParam2);
        view.putString("BuildFacing", this.buildFacing.name());
        view.putString("HelperSkinId", this.getSkinId());
        view.putBoolean("HelperSlimSkin", this.isSlimSkin());
        view.putBoolean("HideArmor", this.isArmorHidden());
        view.putBoolean("KnockedOut", this.isKnockedOut());

        view.putBoolean("ShowAreaBorder", this.showAreaBorder);
        view.putString("MineMode", this.mineMode);
        view.putString("MineFacing", this.mineFacing.name());
        view.putInt("MineOriginX", this.mineOrigin.getX());
        view.putInt("MineOriginY", this.mineOrigin.getY());
        view.putInt("MineOriginZ", this.mineOrigin.getZ());
        view.putInt("TunnelWidth", this.tunnelWidth);
        view.putInt("TunnelHeight", this.tunnelHeight);
        view.putInt("TunnelLength", this.tunnelLength);
        view.putInt("StairTargetY", this.stairTargetY);
        view.putBoolean("AutoTorch", this.autoTorch);
        view.putBoolean("SealFluids", this.sealFluids);
        view.putBoolean("ToolDurability", this.toolDurability);

        view.putBoolean("HasDepositPos", this.depositPos != null);
        if (this.depositPos != null) {
            view.putInt("DepositX", this.depositPos.getX());
            view.putInt("DepositY", this.depositPos.getY());
            view.putInt("DepositZ", this.depositPos.getZ());
        }

        view.putBoolean("HasAreaPos1", this.areaPos1 != null);
        if (this.areaPos1 != null) {
            view.putInt("Area1X", this.areaPos1.getX());
            view.putInt("Area1Y", this.areaPos1.getY());
            view.putInt("Area1Z", this.areaPos1.getZ());
        }
        view.putBoolean("HasAreaPos2", this.areaPos2 != null);
        if (this.areaPos2 != null) {
            view.putInt("Area2X", this.areaPos2.getX());
            view.putInt("Area2Y", this.areaPos2.getY());
            view.putInt("Area2Z", this.areaPos2.getZ());
        }

        StringBuilder filterBuilder = new StringBuilder();
        for (Identifier id : this.mineFilter) {
            if (!filterBuilder.isEmpty()) filterBuilder.append(',');
            filterBuilder.append(id.toString());
        }
        view.putString("MineFilter", filterBuilder.toString());

        StringBuilder blackBuilder = new StringBuilder();
        for (Identifier id : this.mineBlacklist) {
            if (!blackBuilder.isEmpty()) blackBuilder.append(',');
            blackBuilder.append(id.toString());
        }
        view.putString("MineBlacklist", blackBuilder.toString());

        view.putBoolean("AutoBurn", this.autoBurn);
        view.putInt("TotalBurnedCount", this.totalBurnedCount);
        StringBuilder burnBuilder = new StringBuilder();
        for (Identifier id : this.burnFilter) {
            if (!burnBuilder.isEmpty()) burnBuilder.append(',');
            burnBuilder.append(id.toString());
        }
        view.putString("BurnFilter", burnBuilder.toString());
    }

    @Override
    protected void readCustomData(ReadView view) {
        super.readCustomData(view);
        this.storage.clear();
        Inventories.readData(view, this.storage.getHeldStacks());

        this.task = HelperTask.fromString(view.getString("HelperTask", "IDLE"));
        this.hasHomePos = view.getBoolean("HasHomePos", false);
        this.homePos = new BlockPos(view.getInt("HomeX", 0), view.getInt("HomeY", 0), view.getInt("HomeZ", 0));
        this.setChunkloadRadius(view.getInt("ChunkloadRadius", 3));
        this.setRaidPauseSeconds(view.getInt("RaidPauseSeconds", 15));
        this.setCraftRadius(view.getInt("CraftRadius", 6));
        String cInStr = view.getString("CraftInputItem", "");
        if (!cInStr.isEmpty()) {
            Identifier id = Identifier.tryParse(cInStr.trim());
            Item item = id != null ? Registries.ITEM.get(id) : Items.AIR;
            this.craftInputItem = (item != Items.AIR) ? item : null;
        } else {
            this.craftInputItem = null;
        }
        String cOutStr = view.getString("CraftTargetItem", "");
        if (!cOutStr.isEmpty()) {
            Identifier id = Identifier.tryParse(cOutStr.trim());
            Item item = id != null ? Registries.ITEM.get(id) : Items.AIR;
            this.craftTargetItem = (item != Items.AIR) ? item : null;
        } else {
            this.craftTargetItem = null;
        }
        this.craftToDeposit = view.getBoolean("CraftToDeposit", true);
        this.craftTotalCrafted = Math.max(0, view.getInt("CraftTotalCrafted", 0));
        this.storedXp = Math.max(0, Math.min(MAX_STORED_XP, view.getInt("StoredXp", 0)));
        this.mineRadius = view.getInt("MineRadius", 4);
        this.autoTeleport = view.getBoolean("AutoTeleport", true);
        this.setArmorHidden(view.getBoolean("HideArmor", false));
        boolean knocked = view.getBoolean("KnockedOut", false);
        this.setKnockedOut(knocked);
        if (knocked) {
            this.setPose(EntityPose.SLEEPING);
        }

        this.showAreaBorder = view.getBoolean("ShowAreaBorder", true);
        this.mineMode = view.getString("MineMode", "quarry");
        try {
            this.mineFacing = Direction.valueOf(view.getString("MineFacing", "NORTH"));
        } catch (IllegalArgumentException e) {
            this.mineFacing = Direction.NORTH;
        }
        this.mineOrigin = new BlockPos(view.getInt("MineOriginX", 0), view.getInt("MineOriginY", 0), view.getInt("MineOriginZ", 0));
        this.tunnelWidth = view.getInt("TunnelWidth", 1);
        this.tunnelHeight = view.getInt("TunnelHeight", 2);
        this.tunnelLength = view.getInt("TunnelLength", 32);
        this.stairTargetY = view.getInt("StairTargetY", -58);
        this.autoTorch = view.getBoolean("AutoTorch", true);
        this.sealFluids = view.getBoolean("SealFluids", true);
        this.toolDurability = view.getBoolean("ToolDurability", true);

        if (view.getBoolean("HasDepositPos", false)) {
            this.depositPos = new BlockPos(view.getInt("DepositX", 0), view.getInt("DepositY", 0), view.getInt("DepositZ", 0));
        } else {
            this.depositPos = null;
        }

        if (view.getBoolean("HasAreaPos1", false)) {
            this.areaPos1 = new BlockPos(view.getInt("Area1X", 0), view.getInt("Area1Y", 0), view.getInt("Area1Z", 0));
        } else {
            this.areaPos1 = null;
        }
        if (view.getBoolean("HasAreaPos2", false)) {
            this.areaPos2 = new BlockPos(view.getInt("Area2X", 0), view.getInt("Area2Y", 0), view.getInt("Area2Z", 0));
        } else {
            this.areaPos2 = null;
        }

        String skinId = view.getString("HelperSkinId", "");
        boolean slimSkin = view.getBoolean("HelperSlimSkin", false);
        if (skinId.isEmpty() && this.getCustomName() != null) {
            HelperSkinRegistry.SkinEntry matched = HelperSkinRegistry.findByName(this.getCustomName().getString());
            if (matched != null) {
                this.setSkin(matched.id(), matched.slim());
            } else {
                this.setSkin(HelperSkinRegistry.DEFAULT_ID, false);
            }
        } else {
            this.setSkin(skinId, slimSkin);
        }

        String followStr = view.getString("FollowTarget", "");
        if (!followStr.isEmpty()) {
            try {
                this.followTargetUuid = UUID.fromString(followStr);
            } catch (IllegalArgumentException e) {
                this.followTargetUuid = null;
            }
        } else {
            this.followTargetUuid = null;
        }

        this.mineFilter.clear();
        String filterStr = view.getString("MineFilter", "");
        if (!filterStr.isEmpty()) {
            for (String part : filterStr.split(",")) {
                Identifier id = Identifier.tryParse(part.trim());
                if (id != null) this.mineFilter.add(id);
            }
        }

        this.mineBlacklist.clear();
        String blackStr = view.getString("MineBlacklist", "");
        if (!blackStr.isEmpty()) {
            for (String part : blackStr.split(",")) {
                Identifier id = Identifier.tryParse(part.trim());
                if (id != null) this.mineBlacklist.add(id);
            }
        }

        this.autoBurn = view.getBoolean("AutoBurn", false);
        this.totalBurnedCount = Math.max(0, view.getInt("TotalBurnedCount", 0));
        this.burnFilter.clear();
        String burnStr = view.getString("BurnFilter", "");
        if (!burnStr.isEmpty()) {
            for (String part : burnStr.split(",")) {
                Identifier id = Identifier.tryParse(part.trim());
                if (id != null) this.burnFilter.add(id);
            }
        }

        this.buildShape = view.getString("BuildShape", "wall");
        this.buildParam1 = view.getInt("BuildParam1", 5);
        this.buildParam2 = view.getInt("BuildParam2", 3);
        try {
            this.buildFacing = Direction.valueOf(view.getString("BuildFacing", "NORTH"));
        } catch (IllegalArgumentException e) {
            this.buildFacing = Direction.NORTH;
        }
        if (this.task == HelperTask.BUILD) {
            this.rebuildBlueprint();
        }
        invalidateMineCache();
    }
}
