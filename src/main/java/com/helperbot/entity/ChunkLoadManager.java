package com.helperbot.entity;

import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ChunkLoadManager {
    private static final Map<RegistryKey<World>, Map<ChunkPos, Set<UUID>>> WORLD_CHUNKS = new HashMap<>();
    private static final Map<UUID, Set<ChunkPos>> HELPER_CHUNKS = new HashMap<>();

    private ChunkLoadManager() {
    }

    public static void updateChunks(ServerWorld world, UUID helperId, ChunkPos center, int radius) {
        Set<ChunkPos> desired = new HashSet<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                desired.add(new ChunkPos(center.x + dx, center.z + dz));
            }
        }

        Set<ChunkPos> previous = HELPER_CHUNKS.getOrDefault(helperId, Set.of());
        if (previous.equals(desired)) {
            return;
        }

        Map<ChunkPos, Set<UUID>> worldMap = WORLD_CHUNKS.computeIfAbsent(world.getRegistryKey(), k -> new HashMap<>());

        for (ChunkPos oldPos : previous) {
            if (!desired.contains(oldPos)) {
                Set<UUID> owners = worldMap.get(oldPos);
                if (owners != null) {
                    owners.remove(helperId);
                    if (owners.isEmpty()) {
                        worldMap.remove(oldPos);
                        world.setChunkForced(oldPos.x, oldPos.z, false);
                    }
                }
            }
        }

        for (ChunkPos newPos : desired) {
            Set<UUID> owners = worldMap.computeIfAbsent(newPos, k -> new HashSet<>());
            boolean wasEmpty = owners.isEmpty();
            owners.add(helperId);
            if (wasEmpty) {
                world.setChunkForced(newPos.x, newPos.z, true);
            }
        }

        HELPER_CHUNKS.put(helperId, desired);
    }

    public static void releaseChunks(ServerWorld world, UUID helperId) {
        Set<ChunkPos> previous = HELPER_CHUNKS.remove(helperId);
        if (previous == null || previous.isEmpty()) {
            return;
        }

        Map<ChunkPos, Set<UUID>> worldMap = WORLD_CHUNKS.get(world.getRegistryKey());
        if (worldMap == null) {
            return;
        }

        for (ChunkPos pos : previous) {
            Set<UUID> owners = worldMap.get(pos);
            if (owners != null) {
                owners.remove(helperId);
                if (owners.isEmpty()) {
                    worldMap.remove(pos);
                    world.setChunkForced(pos.x, pos.z, false);
                }
            }
        }
    }

    public static void clearAll() {
        WORLD_CHUNKS.clear();
        HELPER_CHUNKS.clear();
    }
}
