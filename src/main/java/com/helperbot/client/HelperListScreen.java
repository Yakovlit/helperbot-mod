package com.helperbot.client;

import com.helperbot.network.HelperNetworking;
import com.helperbot.screen.HelperScreenHandler;
import com.helperbot.skin.HelperSkinRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HelperListScreen extends Screen {
    private static final int GUI_WIDTH = 340;
    private static final int GUI_HEIGHT = 236;
    private static final int CARDS_PER_PAGE = 3;
    private static final int CARD_HEIGHT = 54;
    private static final int CARD_GAP = 4;

    private static final int BG_OUTER = 0xFF0E1015;
    private static final int BG_MAIN = 0xFF1C1F27;
    private static final int BG_HEADER = 0xFF242936;
    private static final int BG_CARD = 0xFF232834;
    private static final int BORDER_SUBTLE = 0xFF353C4D;
    private static final int BORDER_HIGHLIGHT = 0xFF4A5570;

    private final List<HelperNetworking.HelperSummary> allHelpers = new ArrayList<>();
    private final List<HelperNetworking.HelperSummary> filteredHelpers = new ArrayList<>();

    private final ButtonWidget[] invButtons = new ButtonWidget[CARDS_PER_PAGE];
    private final ButtonWidget[] settingsButtons = new ButtonWidget[CARDS_PER_PAGE];
    private final ButtonWidget[] tpButtons = new ButtonWidget[CARDS_PER_PAGE];

    private int guiX;
    private int guiY;
    private int page = 0;
    private String searchQuery = "";

    private TextFieldWidget searchField;
    private ButtonWidget prevButton;
    private ButtonWidget nextButton;

    public HelperListScreen(List<HelperNetworking.HelperSummary> initialHelpers) {
        super(Text.literal("Список помощников"));
        this.allHelpers.addAll(initialHelpers);
        applyFilter();
    }

    public void updateHelpers(List<HelperNetworking.HelperSummary> helpers) {
        this.allHelpers.clear();
        this.allHelpers.addAll(helpers);
        applyFilter();
        refreshWidgets();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void applyFilter() {
        this.filteredHelpers.clear();
        String q = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        for (HelperNetworking.HelperSummary s : this.allHelpers) {
            if (q.isEmpty() || s.name().toLowerCase(Locale.ROOT).contains(q)) {
                this.filteredHelpers.add(s);
            }
        }
        int totalPages = getTotalPages();
        if (this.page >= totalPages) {
            this.page = Math.max(0, totalPages - 1);
        }
    }

    private int getTotalPages() {
        return Math.max(1, (this.filteredHelpers.size() + CARDS_PER_PAGE - 1) / CARDS_PER_PAGE);
    }

    @Override
    protected void init() {
        this.guiX = (this.width - GUI_WIDTH) / 2;
        this.guiY = (this.height - GUI_HEIGHT) / 2;

        this.searchField = new TextFieldWidget(
                this.textRenderer,
                this.guiX + 130,
                this.guiY + 6,
                88,
                16,
                Text.literal("Поиск по имени")
        );
        this.searchField.setMaxLength(32);
        this.searchField.setText(this.searchQuery);
        this.searchField.setChangedListener(text -> {
            this.searchQuery = text;
            this.page = 0;
            applyFilter();
            refreshWidgets();
        });
        this.addDrawableChild(this.searchField);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Обнов."), b -> HelperBotClient.requestHelpersList())
                .dimensions(this.guiX + 222, this.guiY + 6, 44, 16)
                .tooltip(Tooltip.of(Text.literal("Обновить список и превью инвентарей")))
                .build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§a+ Призв."), b -> {
            if (this.client != null) {
                this.client.setScreen(new HelperSpawnScreen());
            }
        }).dimensions(this.guiX + 269, this.guiY + 6, 46, 16)
                .tooltip(Tooltip.of(Text.literal("Открыть меню призыва нового помощника (H)")))
                .build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("×"), b -> this.close())
                .dimensions(this.guiX + 318, this.guiY + 6, 16, 16)
                .build());

        for (int i = 0; i < CARDS_PER_PAGE; i++) {
            final int slot = i;
            int cardY = this.guiY + 34 + i * (CARD_HEIGHT + CARD_GAP);
            int bx = this.guiX + 8 + 264;

            this.invButtons[i] = this.addDrawableChild(ButtonWidget.builder(Text.literal("Инв."), b -> openHelper(slot, HelperScreenHandler.TAB_INVENTORY))
                    .dimensions(bx, cardY + 3, 55, 15)
                    .tooltip(Tooltip.of(Text.literal("Открыть полный инвентарь (100 слотов)")))
                    .build());

            this.settingsButtons[i] = this.addDrawableChild(ButtonWidget.builder(Text.literal("Настр."), b -> openHelper(slot, HelperScreenHandler.TAB_TASKS))
                    .dimensions(bx, cardY + 20, 55, 15)
                    .tooltip(Tooltip.of(Text.literal("Открыть задачи и настройки помощника")))
                    .build());

            this.tpButtons[i] = this.addDrawableChild(ButtonWidget.builder(Text.literal("ТП"), b -> teleportHelper(slot))
                    .dimensions(bx, cardY + 37, 55, 15)
                    .tooltip(Tooltip.of(Text.literal("Телепортировать помощника к себе")))
                    .build());
        }

        this.prevButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> {
            if (this.page > 0) {
                this.page--;
                refreshWidgets();
            }
        }).dimensions(this.guiX + 246, this.guiY + 211, 24, 18).build());

        this.nextButton = this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> {
            if (this.page < getTotalPages() - 1) {
                this.page++;
                refreshWidgets();
            }
        }).dimensions(this.guiX + 308, this.guiY + 211, 24, 18).build());

        refreshWidgets();
    }

    @Nullable
    private HelperNetworking.HelperSummary getHelperAtSlot(int slot) {
        int idx = this.page * CARDS_PER_PAGE + slot;
        if (idx < 0 || idx >= this.filteredHelpers.size()) {
            return null;
        }
        return this.filteredHelpers.get(idx);
    }

    private void openHelper(int slot, int tab) {
        HelperNetworking.HelperSummary s = getHelperAtSlot(slot);
        if (s != null) {
            ClientPlayNetworking.send(new HelperNetworking.OpenHelperInventoryC2SPayload(s.uuid(), tab));
        }
    }

    private void teleportHelper(int slot) {
        HelperNetworking.HelperSummary s = getHelperAtSlot(slot);
        if (s != null) {
            ClientPlayNetworking.send(new HelperNetworking.TeleportHelperC2SPayload(s.uuid()));
        }
    }

    private void refreshWidgets() {
        for (int i = 0; i < CARDS_PER_PAGE; i++) {
            boolean present = getHelperAtSlot(i) != null;
            if (this.invButtons[i] != null) this.invButtons[i].visible = present;
            if (this.settingsButtons[i] != null) this.settingsButtons[i].visible = present;
            if (this.tpButtons[i] != null) this.tpButtons[i].visible = present;
        }
        if (this.prevButton != null) this.prevButton.active = this.page > 0;
        if (this.nextButton != null) this.nextButton.active = this.page < getTotalPages() - 1;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        super.renderBackground(context, mouseX, mouseY, deltaTicks);
        int gx = this.guiX;
        int gy = this.guiY;

        context.fill(gx - 2, gy - 2, gx + GUI_WIDTH + 2, gy + GUI_HEIGHT + 2, BG_OUTER);
        context.fill(gx - 1, gy - 1, gx + GUI_WIDTH + 1, gy + GUI_HEIGHT + 1, BORDER_HIGHLIGHT);
        context.fill(gx, gy, gx + GUI_WIDTH, gy + GUI_HEIGHT, BG_MAIN);

        context.fill(gx, gy, gx + GUI_WIDTH, gy + 28, BG_HEADER);
        context.fill(gx, gy + 28, gx + GUI_WIDTH, gy + 29, BORDER_SUBTLE);

        for (int i = 0; i < CARDS_PER_PAGE; i++) {
            HelperNetworking.HelperSummary s = getHelperAtSlot(i);
            if (s == null) {
                break;
            }
            int cx = gx + 8;
            int cy = gy + 34 + i * (CARD_HEIGHT + CARD_GAP);
            context.fill(cx, cy, cx + 324, cy + CARD_HEIGHT, BORDER_SUBTLE);
            context.fill(cx + 1, cy + 1, cx + 323, cy + CARD_HEIGHT - 1, BG_CARD);

            context.fill(cx + 5, cy + 6, cx + 35, cy + 36, BORDER_HIGHLIGHT);
            context.fill(cx + 6, cy + 7, cx + 34, cy + 35, 0xFF14171F);
            Identifier texture = resolveSkinTexture(s.skinId());
            drawFaceIcon(context, texture, cx + 6, cy + 7, 28);

            float maxHp = Math.max(1.0f, s.maxHealth());
            float hpRatio = Math.max(0.0f, Math.min(1.0f, s.health() / maxHp));
            int hpColor = hpRatio > 0.55f ? 0xFF42C767 : (hpRatio > 0.25f ? 0xFFE5A93B : 0xFFE05252);
            context.fill(cx + 40, cy + 29, cx + 122, cy + 37, 0xFF12151C);
            context.fill(cx + 41, cy + 30, cx + 41 + Math.round(80 * hpRatio), cy + 36, hpColor);

            float slotRatio = Math.max(0.0f, Math.min(1.0f, s.usedSlots() / 100.0f));
            int slotColor = s.usedSlots() >= 90 ? 0xFFE05252 : (s.usedSlots() >= 70 ? 0xFFE5A93B : 0xFF4DA3FF);
            context.fill(cx + 40, cy + 40, cx + 122, cy + 48, 0xFF12151C);
            context.fill(cx + 41, cy + 41, cx + 41 + Math.round(80 * slotRatio), cy + 47, slotColor);

            for (int slotIdx = 0; slotIdx < 7; slotIdx++) {
                int sx = cx + 128 + slotIdx * 18;
                int sy = cy + 29;
                int border = (slotIdx == 0) ? 0xFF7B6F46 : 0xFF333949;
                int fill = (slotIdx == 0) ? 0xFF28251E : 0xFF14171F;
                context.fill(sx, sy, sx + 18, sy + 18, border);
                context.fill(sx + 1, sy + 1, sx + 17, sy + 17, fill);
            }
        }

        context.fill(gx + 8, gy + 207, gx + GUI_WIDTH - 8, gy + 208, BORDER_SUBTLE);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        super.render(context, mouseX, mouseY, deltaTicks);

        String header = "Помощники (" + this.allHelpers.size() + ")";
        context.drawText(this.textRenderer, trimToWidth(header, 84), this.guiX + 10, this.guiY + 10, 0xFFFFFFFF, true);
        context.drawText(this.textRenderer, "Поиск:", this.guiX + 95, this.guiY + 10, 0xFFB0BACF, false);

        ItemStack hoveredItem = ItemStack.EMPTY;

        for (int i = 0; i < CARDS_PER_PAGE; i++) {
            HelperNetworking.HelperSummary s = getHelperAtSlot(i);
            if (s == null) {
                break;
            }
            int cx = this.guiX + 8;
            int cy = this.guiY + 34 + i * (CARD_HEIGHT + CARD_GAP);

            context.drawText(this.textRenderer, trimToWidth(s.name(), 118), cx + 40, cy + 6, 0xFFFFFFFF, true);
            String taskText = shortTaskLabel(s.taskName());
            context.drawText(this.textRenderer, trimToWidth(taskText, 92), cx + 162, cy + 6, taskColor(s.taskName()), false);

            String distText = s.distance() >= 0 ? (s.distance() + "м") : "др. мир";
            String loc = s.x() + " " + s.y() + " " + s.z() + " • " + s.dimension() + " • " + distText;
            context.drawText(this.textRenderer, trimToWidth(loc, 216), cx + 40, cy + 17, 0xFF9EA8BD, false);

            String hpText = String.format("%.0f/%.0f", s.health(), s.maxHealth());
            context.drawText(this.textRenderer, hpText, cx + 81 - this.textRenderer.getWidth(hpText) / 2, cy + 29, 0xFFFFFFFF, true);

            String slotText = s.usedSlots() + "/100";
            context.drawText(this.textRenderer, slotText, cx + 81 - this.textRenderer.getWidth(slotText) / 2, cy + 40, 0xFFDCE6FF, false);

            String modelTag = s.slim() ? "slim" : "wide";
            context.drawText(this.textRenderer, modelTag, cx + 20 - this.textRenderer.getWidth(modelTag) / 2, cy + 39, 0xFF7D879E, false);

            List<ItemStack> items = s.previewItems();
            for (int slotIdx = 0; slotIdx < 7; slotIdx++) {
                int sx = cx + 128 + slotIdx * 18;
                int sy = cy + 29;
                ItemStack stack = slotIdx < items.size() ? items.get(slotIdx) : ItemStack.EMPTY;
                if (!stack.isEmpty()) {
                    context.drawItemWithoutEntity(stack, sx + 1, sy + 1);
                    context.drawStackOverlay(this.textRenderer, stack, sx + 1, sy + 1, null);
                    if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                        hoveredItem = stack;
                    }
                } else if (slotIdx == 0) {
                    context.drawText(this.textRenderer, "Р", sx + 6, sy + 5, 0xFF6B6242, false);
                }
            }
        }

        if (this.allHelpers.isEmpty()) {
            String line1 = "У вас пока нет призванных помощников";
            String line2 = "Нажмите «+ Призв.» или клавишу H, чтобы создать первого";
            context.drawText(this.textRenderer, line1, this.guiX + GUI_WIDTH / 2 - this.textRenderer.getWidth(line1) / 2, this.guiY + 108, 0xFFE2E8F5, true);
            context.drawText(this.textRenderer, line2, this.guiX + GUI_WIDTH / 2 - this.textRenderer.getWidth(line2) / 2, this.guiY + 123, 0xFF8B98B8, false);
        } else if (this.filteredHelpers.isEmpty()) {
            String empty = "По запросу ничего не найдено";
            context.drawText(this.textRenderer, empty, this.guiX + GUI_WIDTH / 2 - this.textRenderer.getWidth(empty) / 2, this.guiY + 114, 0xFF9EA8BD, false);
        }

        context.drawText(this.textRenderer, "Наведите на предмет в карточке или нажмите «Инв.»", this.guiX + 10, this.guiY + 216, 0xFF8B98B8, false);

        String pageStr = (this.page + 1) + " / " + getTotalPages();
        context.drawText(this.textRenderer, pageStr, this.guiX + 289 - this.textRenderer.getWidth(pageStr) / 2, this.guiY + 216, 0xFFD6DEEF, false);

        if (!hoveredItem.isEmpty()) {
            context.drawItemTooltip(this.textRenderer, hoveredItem, mouseX, mouseY);
        }
    }

    private Identifier resolveSkinTexture(String skinId) {
        HelperSkinRegistry.SkinEntry entry = HelperSkinRegistry.getById(skinId);
        return entry != null ? entry.texture() : HelperSkinRegistry.DEFAULT_ENTRY.texture();
    }

    private String shortTaskLabel(String taskName) {
        return switch (taskName.toUpperCase()) {
            case "FOLLOW" -> "● Следует";
            case "CHUNKLOAD" -> "● Прогрузка";
            case "FIGHT" -> "● Бой";
            case "MINE" -> "● Копка";
            case "BUILD" -> "● Стройка";
            case "RAID_FARM" -> "● Ферма рейдов";
            case "FISHING" -> "● Рыбалка";
            case "CRAFT" -> "● Крафт";
            case "KNOCKOUT" -> "✖ Нокаут";
            default -> "● Ожидание";
        };
    }

    private int taskColor(String taskName) {
        return switch (taskName.toUpperCase()) {
            case "FOLLOW" -> 0xFF55E6A5;
            case "CHUNKLOAD" -> 0xFF66C2FF;
            case "FIGHT" -> 0xFFFF6E6E;
            case "MINE" -> 0xFFFFCC55;
            case "BUILD" -> 0xFFD08CFF;
            case "RAID_FARM" -> 0xFFFF8844;
            case "FISHING" -> 0xFF4FD8FF;
            case "CRAFT" -> 0xFF8BE88E;
            case "KNOCKOUT" -> 0xFFFF4D4D;
            default -> 0xFF9EA8BD;
        };
    }

    private void drawFaceIcon(DrawContext context, Identifier texture, int x, int y, int size) {
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, 8.0f, 8.0f, size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, 40.0f, 8.0f, size, size, 8, 8, 64, 64, 0xFFFFFFFF);
    }

    private String trimToWidth(String text, int maxWidth) {
        if (text == null || text.isEmpty()) {
            return "";
        }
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
