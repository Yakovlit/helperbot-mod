package com.helperbot.screen;

import com.helperbot.HelperBotMod;
import com.helperbot.entity.HelperEntity;
import com.helperbot.entity.HelperEquipmentInventory;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;

public class HelperScreenHandler extends ScreenHandler {
    public static final int PAGE_SIZE = 50;
    public static final int TOTAL_PAGES = 2;
    public static final int TOTAL_TABS = 6;

    public static final int TAB_INVENTORY = 0;
    public static final int TAB_TASKS = 1;
    public static final int TAB_MINING = 2;
    public static final int TAB_CRAFT = 3;
    public static final int TAB_BURN = 4;
    public static final int TAB_SETTINGS = 5;

    private final Inventory storage;
    private final Inventory equipment;
    private final PropertyDelegate properties;

    public HelperScreenHandler(int syncId, PlayerInventory playerInventory) {
        this(syncId, playerInventory, new SimpleInventory(HelperEntity.STORAGE_SIZE), new SimpleInventory(6), new ArrayPropertyDelegate(3));
    }

    public HelperScreenHandler(int syncId, PlayerInventory playerInventory, Inventory storage, Inventory equipment, PropertyDelegate properties) {
        super(HelperBotMod.HELPER_SCREEN_HANDLER, syncId);
        checkSize(storage, HelperEntity.STORAGE_SIZE);
        checkSize(equipment, 6);
        checkDataCount(properties, 3);

        this.storage = storage;
        this.equipment = equipment;
        this.properties = properties;
        this.addProperties(properties);

        for (int i = 0; i < 4; i++) {
            EquipmentSlot armorSlot = HelperEquipmentInventory.SLOTS[i];
            this.addSlot(new ArmorEquipmentSlot(this, equipment, i, 12, 49 + i * 18, armorSlot));
        }

        this.addSlot(new TabAwareSlot(this, equipment, 4, 12, 124));
        this.addSlot(new TabAwareSlot(this, equipment, 5, 12, 142));

        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 10; col++) {
                int localIndex = row * 10 + col;
                this.addSlot(new PagedStorageSlot(this, storage, localIndex, 37 + col * 18, 49 + row * 18));
            }
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new TabAwareSlot(this, playerInventory, col + row * 9 + 9, 46 + col * 18, 172 + row * 18));
            }
        }

        for (int col = 0; col < 9; col++) {
            this.addSlot(new TabAwareSlot(this, playerInventory, col, 46 + col * 18, 228));
        }
    }

    public int getPage() {
        return Math.max(0, Math.min(TOTAL_PAGES - 1, this.properties.get(0)));
    }

    public boolean isArmorHidden() {
        return this.properties.get(1) != 0;
    }

    public int getTab() {
        return Math.max(0, Math.min(TOTAL_TABS - 1, this.properties.get(2)));
    }

    public boolean isForEntity(HelperEntity entity) {
        return this.equipment instanceof HelperEquipmentInventory he && he.getEntity() == entity;
    }

    @Override
    public boolean onButtonClick(PlayerEntity player, int id) {
        if (id >= 0 && id < TOTAL_PAGES) {
            this.properties.set(0, id);
            this.sendContentUpdates();
            return true;
        }
        if (id == 2) {
            this.properties.set(1, this.properties.get(1) == 0 ? 1 : 0);
            this.sendContentUpdates();
            return true;
        }
        if (id >= 10 && id < 10 + TOTAL_TABS) {
            this.properties.set(2, id - 10);
            this.sendContentUpdates();
            return true;
        }
        return false;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return this.equipment.canPlayerUse(player) && this.storage.canPlayerUse(player);
    }

    private int getArmorSlotIndex(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 0;
            case CHEST -> 1;
            case LEGS -> 2;
            case FEET -> 3;
            default -> -1;
        };
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slotIndex) {
        if (this.getTab() != TAB_INVENTORY) {
            return ItemStack.EMPTY;
        }
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(slotIndex);
        if (slot != null && slot.hasStack()) {
            ItemStack original = slot.getStack();
            result = original.copy();

            if (slotIndex < 56) {
                if (!this.insertItem(original, 56, 92, true)) {
                    return ItemStack.EMPTY;
                }
            } else {
                boolean equipped = false;
                EquippableComponent eq = original.get(DataComponentTypes.EQUIPPABLE);
                if (eq != null) {
                    int armorIdx = getArmorSlotIndex(eq.slot());
                    if (armorIdx >= 0 && !this.slots.get(armorIdx).hasStack()) {
                        equipped = this.insertItem(original, armorIdx, armorIdx + 1, false);
                    }
                }
                if (!equipped) {
                    if (!this.insertItem(original, 6, 56, false)) {
                        if (slotIndex < 83) {
                            if (!this.insertItem(original, 83, 92, false)) {
                                return ItemStack.EMPTY;
                            }
                        } else if (!this.insertItem(original, 56, 83, false)) {
                            return ItemStack.EMPTY;
                        }
                    }
                }
            }

            if (original.isEmpty()) {
                slot.setStack(ItemStack.EMPTY);
            } else {
                slot.markDirty();
            }

            if (original.getCount() == result.getCount()) {
                return ItemStack.EMPTY;
            }
            slot.onTakeItem(player, original);
        }
        return result;
    }

    private static class TabAwareSlot extends Slot {
        private final HelperScreenHandler handler;

        public TabAwareSlot(HelperScreenHandler handler, Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
            this.handler = handler;
        }

        @Override
        public boolean isEnabled() {
            return this.handler.getTab() == TAB_INVENTORY;
        }
    }

    private static class ArmorEquipmentSlot extends TabAwareSlot {
        private final EquipmentSlot requiredSlot;

        public ArmorEquipmentSlot(HelperScreenHandler handler, Inventory inventory, int index, int x, int y, EquipmentSlot requiredSlot) {
            super(handler, inventory, index, x, y);
            this.requiredSlot = requiredSlot;
        }

        @Override
        public int getMaxItemCount() {
            return 1;
        }

        @Override
        public boolean canInsert(ItemStack stack) {
            EquippableComponent eq = stack.get(DataComponentTypes.EQUIPPABLE);
            return eq != null && eq.slot() == this.requiredSlot;
        }
    }

    private static class PagedStorageSlot extends TabAwareSlot {
        private final HelperScreenHandler handler;
        private final int localIndex;

        public PagedStorageSlot(HelperScreenHandler handler, Inventory inventory, int localIndex, int x, int y) {
            super(handler, inventory, localIndex, x, y);
            this.handler = handler;
            this.localIndex = localIndex;
        }

        private int actualIndex() {
            return this.handler.getPage() * PAGE_SIZE + this.localIndex;
        }

        @Override
        public ItemStack getStack() {
            return this.inventory.getStack(actualIndex());
        }

        @Override
        public void setStackNoCallbacks(ItemStack stack) {
            this.inventory.setStack(actualIndex(), stack);
            this.markDirty();
        }

        @Override
        public ItemStack takeStack(int amount) {
            return this.inventory.removeStack(actualIndex(), amount);
        }

        @Override
        public boolean hasStack() {
            return !this.getStack().isEmpty();
        }

        @Override
        public int getMaxItemCount() {
            return this.inventory.getMaxCountPerStack();
        }
    }
}
