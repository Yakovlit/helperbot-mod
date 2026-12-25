package com.helperbot.client;

import com.helperbot.network.HelperNetworking;
import com.helperbot.skin.HelperSkinRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

public class HelperSpawnScreen extends Screen {
    private static final int GUI_WIDTH = 340;
    private static final int GUI_HEIGHT = 224;
    private static final int CARDS_COLS = 4;
    private static final int CARDS_ROWS = 3;
    private static final int CARDS_PER_PAGE = CARDS_COLS * CARDS_ROWS;
    private static final int CARD_SIZE = 44;
    private static final int CARD_GAP = 6;

    private final List<HelperSkinRegistry.SkinEntry> allChoices = new ArrayList<>();
    private final ButtonWidget[] cardButtons = new ButtonWidget[CARDS_PER_PAGE];

    private int guiX;
    private int guiY;
    private int page = 0;

    private String savedName = "";
    private boolean manualSkinChoice = false;
    private String selectedSkinId = HelperSkinRegistry.DEFAULT_ID;
    private boolean selectedSlim = false;
    private boolean updatingNameProgrammatically = false;

    private TextFieldWidget nameField;
    private ButtonWidget autoButton;
    private ButtonWidget slimButton;
    private ButtonWidget spawnButton;
    private ButtonWidget prevButton;
    private ButtonWidget nextButton;

    public HelperSpawnScreen() {
        super(Text.literal("Призыв помощника — выбор скина"));
        this.allChoices.addAll(HelperSkinRegistry.getAll());
        this.allChoices.add(HelperSkinRegistry.DEFAULT_ENTRY);
        if (!this.allChoices.isEmpty()) {
            HelperSkinRegistry.SkinEntry first = this.allChoices.get(0);
            this.selectedSkinId = first.id();
            this.selectedSlim = first.slim();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

@Override
protected void init() {
    this.guiX = (this.width - GUI_WIDTH) / 2;
    this.guiY = (this.height - GUI_HEIGHT) / 2;

    this.addDrawableChild(ButtonWidget.builder(Text.literal("← Список"), b -> HelperBotClient.requestHelpersList())
            .dimensions(this.guiX + GUI_WIDTH - 80, this.guiY + 6, 55, 16)
            .tooltip(Tooltip.of(Text.literal("Открыть список призванных помощников (J)")))
            .build());

    this.addDrawableChild(ButtonWidget.builder(Text.literal("×"), b -> this.close())
            .dimensions(this.guiX + GUI_WIDTH - 22, this.guiY + 6, 16, 16)
            .build());

    this.nameField = new TextFieldWidget(
            this.textRenderer,
            this.guiX + 10,
            this.guiY + 150,
            112,
            18,
            Text.literal("Имя помощника")
    );
    this.nameField.setMaxLength(32);
    this.nameField.setText(this.savedName);
    this.nameField.setChangedListener(this::onNameChanged);
    this.addDrawableChild(this.nameField);
    this.setInitialFocus(this.nameField);

    this.autoButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("Авто"), b -> {
        this.manualSkinChoice = false;
        applyAutoMatch(this.nameField != null ? this.nameField.getText() : this.savedName);
        refreshWidgets();
    }).dimensions(this.guiX + 10, this.guiY + 172, 38, 18)
            .tooltip(Tooltip.of(Text.literal("Подбирать скин автоматически по имени")))
            .build());

    this.slimButton = this.addDrawableChild(ButtonWidget.builder(getModelButtonText(), b -> {
        this.selectedSlim = !this.selectedSlim;
        this.manualSkinChoice = true;
        refreshWidgets();
    }).dimensions(this.guiX + 51, this.guiY + 172, 71, 18).build());

    this.spawnButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("§aПризвать"), b -> submitSpawn())
            .dimensions(this.guiX + 10, this.guiY + 195, 112, 20).build());

    int gridStartX = this.guiX + 134;
    int gridStartY = this.guiY + 38;
    for (int i = 0; i < CARDS_PER_PAGE; i++) {
        final int slot = i;
        int col = i % CARDS_COLS;
        int row = i / CARDS_COLS;
        int bx = gridStartX + col * (CARD_SIZE + CARD_GAP);
        int by = gridStartY + row * (CARD_SIZE + CARD_GAP);
        this.cardButtons[i] = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> onCardClicked(slot))
                .dimensions(bx, by, CARD_SIZE, CARD_SIZE)
                .build());
    }

    int totalPages = getTotalPages();
    this.prevButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("< Назад"), b -> {
        if (this.page > 0) {
            this.page--;
            refreshWidgets();
        }
    }).dimensions(gridStartX, this.guiY + 195, 58, 20).build());

    this.nextButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("Далее >"), b -> {
        if (this.page < getTotalPages() - 1) {
            this.page++;
            refreshWidgets();
        }
    }).dimensions(gridStartX + 136, this.guiY + 195, 58, 20).build());

    if (this.page >= totalPages) {
        this.page = Math.max(0, totalPages - 1);
    }
    refreshWidgets();
}

private void onNameChanged(String newName) {
    this.savedName = newName;
    if (this.updatingNameProgrammatically) {
        return;
    }
    HelperSkinRegistry.SkinEntry matched = HelperSkinRegistry.findByName(newName);
    if (matched != null) {
        this.selectedSkinId = matched.id();
        this.selectedSlim = matched.slim();
        this.manualSkinChoice = false;
        jumpToSkinPage(matched.id());
    } else if (!this.manualSkinChoice && !newName.isBlank()) {
        this.selectedSkinId = HelperSkinRegistry.DEFAULT_ID;
        this.selectedSlim = false;
    }
    refreshWidgets();
}

private void applyAutoMatch(String name) {
    HelperSkinRegistry.SkinEntry matched = HelperSkinRegistry.findByName(name);
    if (matched != null) {
        this.selectedSkinId = matched.id();
        this.selectedSlim = matched.slim();
        jumpToSkinPage(matched.id());
    } else {
        this.selectedSkinId = HelperSkinRegistry.DEFAULT_ID;
        this.selectedSlim = false;
        jumpToSkinPage(HelperSkinRegistry.DEFAULT_ID);
    }
}

private void onCardClicked(int slot) {
    int index = this.page * CARDS_PER_PAGE + slot;
    if (index < 0 || index >= this.allChoices.size()) {
        return;
    }
    HelperSkinRegistry.SkinEntry prevEntry = getSelectedEntry();
    HelperSkinRegistry.SkinEntry chosen = this.allChoices.get(index);
    this.selectedSkinId = chosen.id();
    this.selectedSlim = chosen.slim();
    this.manualSkinChoice = true;

    String currentName = this.nameField != null ? this.nameField.getText().trim() : this.savedName.trim();
    boolean nameWasBlank = currentName.isEmpty();
    boolean nameMatchedPrevSkin = prevEntry != null && !HelperSkinRegistry.DEFAULT_ID.equals(prevEntry.id())
            && HelperSkinRegistry.normalizeExact(currentName).equals(HelperSkinRegistry.normalizeExact(prevEntry.name()));
    if ((nameWasBlank || nameMatchedPrevSkin) && !HelperSkinRegistry.DEFAULT_ID.equals(chosen.id()) && this.nameField != null) {
        this.updatingNameProgrammatically = true;
        this.nameField.setText(chosen.name());
        this.savedName = chosen.name();
        this.updatingNameProgrammatically = false;
    }
    refreshWidgets();
}

private void submitSpawn() {
    String name = this.nameField != null ? this.nameField.getText().trim() : this.savedName.trim();
    HelperSkinRegistry.SkinEntry selected = getSelectedEntry();
    if (name.isEmpty()) {
        name = HelperSkinRegistry.DEFAULT_ID.equals(selected.id()) ? "Бот" : selected.name();
    }
    ClientPlayNetworking.send(new HelperNetworking.SpawnHelperC2SPayload(name, selected.id(), this.selectedSlim));
    this.close();
}

private void jumpToSkinPage(String skinId) {
    for (int i = 0; i < this.allChoices.size(); i++) {
        if (this.allChoices.get(i).id().equalsIgnoreCase(skinId)) {
            this.page = i / CARDS_PER_PAGE;
            return;
        }
    }
}

private int getTotalPages() {
    return Math.max(1, (this.allChoices.size() + CARDS_PER_PAGE - 1) / CARDS_PER_PAGE);
}

private HelperSkinRegistry.SkinEntry getSelectedEntry() {
    for (HelperSkinRegistry.SkinEntry e : this.allChoices) {
        if (e.id().equalsIgnoreCase(this.selectedSkinId)) {
            return e;
        }
    }
    return HelperSkinRegistry.DEFAULT_ENTRY;
}

private Text getModelButtonText() {
    return Text.literal(this.selectedSlim ? "§bSlim (3px)" : "§fWide (4px)");
}

private void refreshWidgets() {
    if (this.slimButton != null) {
        this.slimButton.setMessage(getModelButtonText());
    }
    if (this.prevButton != null) {
        this.prevButton.active = this.page > 0;
    }
    if (this.nextButton != null) {
        this.nextButton.active = this.page < getTotalPages() - 1;
    }
    for (int i = 0; i < CARDS_PER_PAGE; i++) {
        ButtonWidget btn = this.cardButtons[i];
        if (btn == null) {
            continue;
        }
        int idx = this.page * CARDS_PER_PAGE + i;
        if (idx < this.allChoices.size()) {
            HelperSkinRegistry.SkinEntry e = this.allChoices.get(idx);
            btn.visible = true;
            btn.active = true;
            String model = e.slim() ? "Slim" : "Wide";
            btn.setTooltip(Tooltip.of(Text.literal(e.name() + " (" + model + ")")));
        } else {
            btn.visible = false;
            btn.active = false;
        }
    }
}

@Override
public void renderBackground(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
    super.renderBackground(context, mouseX, mouseY, deltaTicks);
    int gx = this.guiX;
    int gy = this.guiY;

    context.fill(gx - 2, gy - 2, gx + GUI_WIDTH + 2, gy + GUI_HEIGHT + 2, 0xFF0E1015);
    context.fill(gx - 1, gy - 1, gx + GUI_WIDTH + 1, gy + GUI_HEIGHT + 1, 0xFF4A5570);
    context.fill(gx, gy, gx + GUI_WIDTH, gy + GUI_HEIGHT, 0xFF1C1F27);

    context.fill(gx, gy, gx + GUI_WIDTH, gy + 26, 0xFF242936);
    context.fill(gx, gy + 26, gx + GUI_WIDTH, gy + 27, 0xFF353C4D);

    int px = gx + 10;
    int py = gy + 32;
    int pw = 112;
    int ph = 104;
    context.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF353C4D);
    context.fill(px, py, px + pw, py + ph, 0xFF14171F);

    context.fill(gx + 127, gy + 32, gx + 128, gy + GUI_HEIGHT - 10, 0xFF353C4D);
}

@Override
public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
    super.render(context, mouseX, mouseY, deltaTicks);

    context.drawText(this.textRenderer, trimToWidth(this.title.getString(), 240), this.guiX + 10, this.guiY + 10, 0xFFFFFFFF, true);
    context.drawText(this.textRenderer, "Имя:", this.guiX + 10, this.guiY + 140, 0xFFB0BACF, false);

    HelperSkinRegistry.SkinEntry selected = getSelectedEntry();
    drawFullBodyPreview(context, selected.texture(), this.selectedSlim, this.guiX + 66, this.guiY + 36, 3);
    String previewName = trimToWidth(selected.name(), 106);
    int previewNameW = this.textRenderer.getWidth(previewName);
    context.drawText(this.textRenderer, previewName, this.guiX + 66 - previewNameW / 2, this.guiY + 124, 0xFFFFFFFF, true);

    String gridTitle = "Скины (" + HelperSkinRegistry.getAll().size() + " + Стив):";
    context.drawText(this.textRenderer, gridTitle, this.guiX + 134, this.guiY + 29, 0xFFD6DEEF, false);

    for (int i = 0; i < CARDS_PER_PAGE; i++) {
        int idx = this.page * CARDS_PER_PAGE + i;
        if (idx >= this.allChoices.size()) {
            break;
        }
        HelperSkinRegistry.SkinEntry entry = this.allChoices.get(idx);
        ButtonWidget btn = this.cardButtons[i];
        int bx = btn.getX();
        int by = btn.getY();
        boolean isSelected = entry.id().equalsIgnoreCase(this.selectedSkinId);
        boolean isHovered = btn.isHovered();

        int bg = isSelected ? 0xFF284735 : (isHovered ? 0xFF353D50 : 0xFF232834);
        int border = isSelected ? 0xFF55E68B : (isHovered ? 0xFF9FB4E0 : 0xFF353C4D);
        context.fill(bx, by, bx + CARD_SIZE, by + CARD_SIZE, border);
        context.fill(bx + 1, by + 1, bx + CARD_SIZE - 1, by + CARD_SIZE - 1, bg);

        int faceX = bx + (CARD_SIZE - 24) / 2;
        int faceY = by + 4;
        drawFaceIcon(context, entry.texture(), faceX, faceY, 24);

        String label = trimToWidth(entry.name(), CARD_SIZE - 4);
        int lw = this.textRenderer.getWidth(label);
        context.drawText(this.textRenderer, label, bx + (CARD_SIZE - lw) / 2, by + 31, isSelected ? 0xFF98FFB8 : 0xFFE2E8F5, false);
    }

    String pageStr = (this.page + 1) + " / " + getTotalPages();
    int pageW = this.textRenderer.getWidth(pageStr);
    context.drawText(this.textRenderer, pageStr, this.guiX + 134 + 97 - pageW / 2, this.guiY + 201, 0xFFD6DEEF, false);

    if (HelperSkinRegistry.getAll().isEmpty()) {
        context.drawText(this.textRenderer, "Папка skins/ пуста", this.guiX + 134, this.guiY + 180, 0xFFFF6E6E, false);
    }
}

    private void drawFaceIcon(DrawContext context, Identifier texture, int x, int y, int size) {
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, 8.0f, 8.0f, size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, 40.0f, 8.0f, size, size, 8, 8, 64, 64, 0xFFFFFFFF);
    }

    private void drawFullBodyPreview(DrawContext context, Identifier texture, boolean slim, int centerX, int topY, int s) {
        int armW = slim ? 3 : 4;
        int bodyW = 8 * s;
        int bodyH = 12 * s;
        int headSize = 8 * s;
        int legW = 4 * s;
        int legH = 12 * s;

        int headX = centerX - headSize / 2;
        int torsoX = centerX - bodyW / 2;
        int torsoY = topY + headSize;
        int rightArmX = torsoX - armW * s;
        int leftArmX = torsoX + bodyW;
        int legsY = torsoY + bodyH;

        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, headX, topY, 8.0f, 8.0f, headSize, headSize, 8, 8, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, headX, topY, 40.0f, 8.0f, headSize, headSize, 8, 8, 64, 64, 0xFFFFFFFF);

        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, torsoX, torsoY, 20.0f, 20.0f, bodyW, bodyH, 8, 12, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, torsoX, torsoY, 20.0f, 36.0f, bodyW, bodyH, 8, 12, 64, 64, 0xFFFFFFFF);

        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, rightArmX, torsoY, 44.0f, 20.0f, armW * s, bodyH, armW, 12, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, rightArmX, torsoY, 44.0f, 36.0f, armW * s, bodyH, armW, 12, 64, 64, 0xFFFFFFFF);

        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, leftArmX, torsoY, 36.0f, 52.0f, armW * s, bodyH, armW, 12, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, leftArmX, torsoY, 52.0f, 52.0f, armW * s, bodyH, armW, 12, 64, 64, 0xFFFFFFFF);

        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, torsoX, legsY, 4.0f, 20.0f, legW, legH, 4, 12, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, torsoX, legsY, 4.0f, 36.0f, legW, legH, 4, 12, 64, 64, 0xFFFFFFFF);

        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, torsoX + legW, legsY, 20.0f, 52.0f, legW, legH, 4, 12, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, torsoX + legW, legsY, 4.0f, 52.0f, legW, legH, 4, 12, 64, 64, 0xFFFFFFFF);
    }

    private String trimToWidth(String text, int maxWidth) {
        if (this.textRenderer.getWidth(text) <= maxWidth) {
            return text;
        }
        String s = text;
        while (s.length() > 1 && this.textRenderer.getWidth(s + "..") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "..";
    }
}
