package com.helperbot.client;

import com.helperbot.entity.HelperEntity;
import com.helperbot.skin.HelperSkinRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.EquipmentModelData;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class HelperEntityRenderer extends BipedEntityRenderer<HelperEntity, PlayerEntityRenderState, PlayerEntityModel> {
    private static final Identifier DEFAULT_TEXTURE = Identifier.ofVanilla("textures/entity/player/wide/steve.png");

    private static final Map<Integer, SyncedSkin> CLIENT_SKINS = new ConcurrentHashMap<>();
    private static final Map<Integer, Boolean> RENDER_HIDE_ARMOR = new ConcurrentHashMap<>();
    private static final Map<Integer, String> LAST_LOGGED = new ConcurrentHashMap<>();
    private static final Map<Integer, Identifier> LAST_TEX_LOGGED = new ConcurrentHashMap<>();
    private static final Map<Integer, Boolean> LAST_ARMOR_LOGGED = new ConcurrentHashMap<>();

    private final PlayerEntityModel wideModel;
    private final PlayerEntityModel slimModel;

    public static void setClientSkin(int entityId, String skinId, boolean slim, boolean hideArmor) {
        CLIENT_SKINS.put(entityId, new SyncedSkin(skinId, slim, hideArmor));
        RENDER_HIDE_ARMOR.put(entityId, hideArmor);
    }

    public static void clearClientSkins() {
        CLIENT_SKINS.clear();
        RENDER_HIDE_ARMOR.clear();
        LAST_LOGGED.clear();
        LAST_TEX_LOGGED.clear();
        LAST_ARMOR_LOGGED.clear();
    }

    public HelperEntityRenderer(EntityRendererFactory.Context context) {
        this(context, new PlayerEntityModel(context.getPart(EntityModelLayers.PLAYER), false));
    }

    private HelperEntityRenderer(EntityRendererFactory.Context context, PlayerEntityModel wideModel) {
        super(context, wideModel, 0.5f);
        this.wideModel = wideModel;
        this.slimModel = new PlayerEntityModel(context.getPart(EntityModelLayers.PLAYER_SLIM), true);
        EquipmentModelData<BipedEntityModel<PlayerEntityRenderState>> armorModels =
                EntityModelLayers.ZOMBIE_EQUIPMENT.map(layer -> new BipedEntityModel<PlayerEntityRenderState>(context.getPart(layer)));
        this.addFeature(new ArmorFeatureRenderer<PlayerEntityRenderState, PlayerEntityModel, BipedEntityModel<PlayerEntityRenderState>>(
                this, armorModels, context.getEquipmentRenderer()
        ) {
            @Override
            public void render(
                    MatrixStack matrices,
                    OrderedRenderCommandQueue queue,
                    int light,
                    PlayerEntityRenderState state,
                    float limbAngle,
                    float limbDistance
            ) {
                boolean hidden = Boolean.TRUE.equals(RENDER_HIDE_ARMOR.get(state.id));
                if (!Boolean.valueOf(hidden).equals(LAST_ARMOR_LOGGED.put(state.id, hidden))) {
                    System.out.println("[HelperBot][Armor] id=" + state.id + " hidden=" + hidden);
                }
                if (hidden) {
                    return;
                }
                super.render(matrices, queue, light, state, limbAngle, limbDistance);
            }
        });
        this.addFeature(new HeldItemFeatureRenderer<>(this));
    }

    private record SyncedSkin(String skinId, boolean slim, boolean hideArmor) {
    }

    @Override
    public PlayerEntityRenderState createRenderState() {
        return new PlayerEntityRenderState();
    }

    @Override
    public void updateRenderState(HelperEntity entity, PlayerEntityRenderState state, float tickProgress) {
        super.updateRenderState(entity, state, tickProgress);
        state.id = entity.getId();
        state.hatVisible = true;
        state.jacketVisible = true;
        state.leftSleeveVisible = true;
        state.rightSleeveVisible = true;
        state.leftPantsLegVisible = true;
        state.rightPantsLegVisible = true;

        if (entity.isKnockedOut()) {
            state.pose = EntityPose.SLEEPING;
            state.sleepingDirection = entity.getHorizontalFacing().getOpposite();
        }

        SyncedSkin synced = CLIENT_SKINS.get(entity.getId());
        String skinId = synced != null ? synced.skinId() : entity.getSkinId();
        boolean slim = synced != null ? synced.slim() : entity.isSlimSkin();
        boolean hideArmor = synced != null ? synced.hideArmor() : entity.isArmorHidden();
        RENDER_HIDE_ARMOR.put(entity.getId(), hideArmor);

        if (hideArmor) {
            state.equippedHeadStack = ItemStack.EMPTY;
            state.equippedChestStack = ItemStack.EMPTY;
            state.equippedLegsStack = ItemStack.EMPTY;
            state.equippedFeetStack = ItemStack.EMPTY;
        }

        HelperSkinRegistry.SkinEntry entry = HelperSkinRegistry.getById(skinId);
        Identifier texture = entry != null ? entry.texture() : DEFAULT_TEXTURE;
        AssetInfo.TextureAssetInfo body = new AssetInfo.TextureAssetInfo(texture, texture);
        state.skinTextures = SkinTextures.create(body, null, null, slim ? PlayerSkinType.SLIM : PlayerSkinType.WIDE);

        String logKey = skinId + "|" + slim + "|" + hideArmor + "|" + texture;
        if (!logKey.equals(LAST_LOGGED.put(entity.getId(), logKey))) {
            boolean resExists = MinecraftClient.getInstance().getResourceManager().getResource(texture).isPresent();
            System.out.println("[HelperBot][Render] id=" + entity.getId()
                    + " name=" + entity.getHelperLabel()
                    + " tracked=" + entity.getSkinId()
                    + " synced=" + (synced != null ? synced.skinId() : "none")
                    + " tex=" + texture
                    + " resExists=" + resExists
                    + " slim=" + slim
                    + " hideArmor=" + hideArmor);
        }
    }

    @Override
    public void render(PlayerEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState cameraRenderState) {
        boolean slim = state.skinTextures != null && state.skinTextures.model() == PlayerSkinType.SLIM;
        this.model = slim ? this.slimModel : this.wideModel;
        super.render(state, matrices, queue, cameraRenderState);
    }

    @Override
    protected RenderLayer getRenderLayer(PlayerEntityRenderState state, boolean showBody, boolean translucent, boolean showOutline) {
        if (showBody && !translucent) {
            return RenderLayer.getEntityTranslucent(this.getTexture(state));
        }
        return super.getRenderLayer(state, showBody, translucent, showOutline);
    }

    @Override
    public Identifier getTexture(PlayerEntityRenderState state) {
        Identifier tex = (state.skinTextures != null && state.skinTextures.body() != null)
                ? state.skinTextures.body().texturePath()
                : DEFAULT_TEXTURE;
        if (!tex.equals(LAST_TEX_LOGGED.put(state.id, tex))) {
            System.out.println("[HelperBot][GetTex] id=" + state.id
                    + " tex=" + tex
                    + " slim=" + (state.skinTextures != null && state.skinTextures.model() == PlayerSkinType.SLIM)
                    + " model=" + (this.model == this.slimModel ? "SLIM" : "WIDE"));
        }
        return tex;
    }
}
