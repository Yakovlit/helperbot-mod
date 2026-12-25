package com.helperbot.entity;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;

public class HelperEquipmentInventory implements Inventory {
    public static final EquipmentSlot[] SLOTS = new EquipmentSlot[]{
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND
    };

    private final HelperEntity entity;

    public HelperEquipmentInventory(HelperEntity entity) {
        this.entity = entity;
    }

    public HelperEntity getEntity() {
        return this.entity;
    }

    @Override
    public int size() {
        return SLOTS.length;
    }

    @Override
    public boolean isEmpty() {
        for (EquipmentSlot slot : SLOTS) {
            if (!this.entity.getEquippedStack(slot).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getStack(int slot) {
        if (slot < 0 || slot >= SLOTS.length) {
            return ItemStack.EMPTY;
        }
        return this.entity.getEquippedStack(SLOTS[slot]);
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        ItemStack current = getStack(slot);
        if (current.isEmpty() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack split = current.split(amount);
        if (current.isEmpty()) {
            this.entity.equipStack(SLOTS[slot], ItemStack.EMPTY);
        } else {
            this.entity.equipStack(SLOTS[slot], current);
        }
        return split;
    }

    @Override
    public ItemStack removeStack(int slot) {
        ItemStack current = getStack(slot);
        if (current.isEmpty()) {
            return ItemStack.EMPTY;
        }
        this.entity.equipStack(SLOTS[slot], ItemStack.EMPTY);
        return current;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS.length) {
            return;
        }
        this.entity.equipStack(SLOTS[slot], stack);
    }

    @Override
    public void markDirty() {
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return this.entity.isAlive() && !this.entity.isRemoved();
    }

    @Override
    public void clear() {
        for (EquipmentSlot slot : SLOTS) {
            this.entity.equipStack(slot, ItemStack.EMPTY);
        }
    }
}
