package com.helperbot;

import com.helperbot.command.HelperCommands;
import com.helperbot.command.HelperWandManager;
import com.helperbot.entity.ChunkLoadManager;
import com.helperbot.entity.HelperEntity;
import com.helperbot.network.HelperNetworking;
import com.helperbot.screen.HelperScreenHandler;
import com.helperbot.skin.HelperSkinRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.Identifier;

public class HelperBotMod implements ModInitializer {
    public static final String MOD_ID = "helperbot";

    public static final RegistryKey<EntityType<?>> HELPER_ENTITY_KEY = RegistryKey.of(
            RegistryKeys.ENTITY_TYPE,
            Identifier.of(MOD_ID, "helper")
    );

    public static final EntityType<HelperEntity> HELPER_ENTITY_TYPE = Registry.register(
            Registries.ENTITY_TYPE,
            HELPER_ENTITY_KEY,
            EntityType.Builder.create(HelperEntity::new, SpawnGroup.CREATURE)
                    .dimensions(0.6f, 1.8f)
                    .build(HELPER_ENTITY_KEY)
    );

    public static final ScreenHandlerType<HelperScreenHandler> HELPER_SCREEN_HANDLER = Registry.register(
            Registries.SCREEN_HANDLER,
            Identifier.of(MOD_ID, "helper_inventory"),
            new ScreenHandlerType<>(HelperScreenHandler::new, FeatureSet.empty())
    );

    @Override
    public void onInitialize() {
        HelperSkinRegistry.init();
        HelperNetworking.registerPayloads();
        HelperNetworking.registerServerReceivers();
        HelperWandManager.register();
        FabricDefaultAttributeRegistry.register(HELPER_ENTITY_TYPE, HelperEntity.createHelperAttributes());
        CommandRegistrationCallback.EVENT.register(HelperCommands::register);
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
            if (entity instanceof HelperEntity helper) {
                HelperNetworking.syncSkinToPlayer(helper, player);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ChunkLoadManager.clearAll());
    }
}
