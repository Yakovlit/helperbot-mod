package com.helperbot.client;

import com.helperbot.HelperBotMod;
import com.helperbot.entity.HelperEntity;
import com.helperbot.network.HelperNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class HelperBotClient implements ClientModInitializer {
    private static final KeyBinding.Category HELPER_CATEGORY =
            KeyBinding.Category.create(Identifier.of(HelperBotMod.MOD_ID, "main"));

    private static KeyBinding openSpawnMenuKey;
    private static KeyBinding openHelpersListKey;

    private static volatile List<HelperNetworking.HelperSummary> lastHelperList = List.of();
    @Nullable
    private static volatile HelperNetworking.HelperPanelSnapshot lastPanelSnapshot = null;

    public static List<HelperNetworking.HelperSummary> getLastHelperList() {
        return lastHelperList;
    }

    @Nullable
    public static HelperNetworking.HelperPanelSnapshot getLastPanelSnapshot() {
        return lastPanelSnapshot;
    }

    public static void requestHelpersList() {
        ClientPlayNetworking.send(new HelperNetworking.RequestHelperListC2SPayload());
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onInitializeClient() {
        EntityRendererRegistry.register(HelperBotMod.HELPER_ENTITY_TYPE, HelperEntityRenderer::new);
        HandledScreens.register(HelperBotMod.HELPER_SCREEN_HANDLER, HelperScreen::new);

        openSpawnMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.helperbot.spawn_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_H,
                HELPER_CATEGORY
        ));

        openHelpersListKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.helperbot.helpers_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_J,
                HELPER_CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openSpawnMenuKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(new HelperSpawnScreen());
                }
            }
            while (openHelpersListKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    requestHelpersList();
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(
                HelperNetworking.OpenSpawnMenuS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    if (context.client().player != null) {
                        context.client().setScreen(new HelperSpawnScreen());
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(
                HelperNetworking.SyncHelperSkinS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    HelperEntityRenderer.setClientSkin(payload.entityId(), payload.skinId(), payload.slim(), payload.hideArmor());
                    if (context.client().world != null
                            && context.client().world.getEntityById(payload.entityId()) instanceof HelperEntity helper) {
                        helper.setSkin(payload.skinId(), payload.slim());
                        helper.setArmorHidden(payload.hideArmor());
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(
                HelperNetworking.HelperListS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    lastHelperList = payload.helpers();
                    if (context.client().player == null) {
                        return;
                    }
                    if (context.client().currentScreen instanceof HelperListScreen listScreen) {
                        listScreen.updateHelpers(payload.helpers());
                    } else {
                        if (context.client().currentScreen instanceof HelperScreen) {
                            context.client().player.closeHandledScreen();
                        }
                        context.client().setScreen(new HelperListScreen(payload.helpers()));
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(
                HelperNetworking.SyncHelperPanelS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> {
                    lastPanelSnapshot = payload.snapshot();
                    if (context.client().currentScreen instanceof HelperScreen helperScreen) {
                        helperScreen.applyPanelSnapshot(payload.snapshot());
                    }
                })
        );

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            HelperEntityRenderer.clearClientSkins();
            lastHelperList = List.of();
            lastPanelSnapshot = null;
        });
    }
}
