package com.helperbot.client;

import com.helperbot.entity.HelperTask;
import com.helperbot.network.HelperNetworking;
import com.helperbot.screen.HelperScreenHandler;
import com.helperbot.skin.HelperSkinRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class HelperScreen extends HandledScreen<HelperScreenHandler> {
    private static final String[] EQUIP_HINTS = {"Ш", "Н", "П", "Б", "Р", "Л"};
    private static final String[] TAB_LABELS = {"Инв.", "Задачи", "Копка", "Крафт", "Сжиг.", "Настр."};

    private static final int BG_OUTER = 0xFF0E1015;
    private static final int BG_MAIN = 0xFF1C1F27;
    private static final int BG_HEADER = 0xFF242936;
    private static final int BG_CARD = 0xFF222631;
    private static final int BORDER_SUBTLE = 0xFF353C4D;
    private static final int BORDER_HIGHLIGHT = 0xFF4A5570;

    private final ButtonWidget[] tabButtons = new ButtonWidget[HelperScreenHandler.TOTAL_TABS];
    private final List<ButtonWidget> invWidgets = new ArrayList<>();
    private final List<ButtonWidget> taskWidgets = new ArrayList<>();
    private final List<ButtonWidget> miningWidgets = new ArrayList<>();
    private final List<ButtonWidget> craftWidgets = new ArrayList<>();
    private final List<ButtonWidget> burnWidgets = new ArrayList<>();
    private final List<ButtonWidget> settingsWidgets = new ArrayList<>();

    @Nullable
    private HelperNetworking.HelperPanelSnapshot panel;
    private boolean confirmRemove = false;

    private ButtonWidget prevPageButton;
    private ButtonWidget nextPageButton;
    private ButtonWidget armorToggleTopButton;
    private ButtonWidget reviveButton;

    private final ButtonWidget[] taskModeButtons = new ButtonWidget[HelperTask.values().length];
    private ButtonWidget chunkMinusButton;
    private ButtonWidget chunkPlusButton;
    private ButtonWidget raidPauseMinusButton;
    private ButtonWidget raidPausePlusButton;
    private ButtonWidget buildWallButton;
    private ButtonWidget buildFloorButton;
    private ButtonWidget buildBoxButton;
    private ButtonWidget buildP2MinusButton;
    private ButtonWidget buildP2PlusButton;

    private ButtonWidget modeQuarryButton;
    private ButtonWidget modeTunnelButton;
    private ButtonWidget modeStairButton;
    private ButtonWidget modeVeinButton;
    private ButtonWidget tunnel1x2Button;
    private ButtonWidget tunnel2x2Button;
    private ButtonWidget tunnel3x3Button;
    private ButtonWidget autoTorchButton;
    private ButtonWidget sealFluidsButton;
    private ButtonWidget durabilityButton;

    private ButtonWidget craftToggleButton;
    private ButtonWidget craftRadiusMinusButton;
    private ButtonWidget craftRadiusPlusButton;
    private ButtonWidget craftOutputButton;

    private ButtonWidget burnToggleButton;

    private ButtonWidget autoTpButton;
    private ButtonWidget armorHideButton;
    private ButtonWidget borderToggleButton;
    private ButtonWidget slimToggleButton;
    private ButtonWidget removeButton;

    public HelperScreen(HelperScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 286;
        this.backgroundHeight = 254;
        this.titleX = 34;
        this.titleY = 7;
        this.playerInventoryTitleX = 46;
        this.playerInventoryTitleY = 162;

        HelperNetworking.HelperPanelSnapshot cached = HelperBotClient.getLastPanelSnapshot();
        if (cached != null && cached.name().equals(title.getString())) {
            this.panel = cached;
        }
    }

    public void applyPanelSnapshot(HelperNetworking.HelperPanelSnapshot snapshot) {
        this.panel = snapshot;
        refreshUi();
    }

    private void clickHandlerButton(int id) {
        if (this.client != null && this.client.interactionManager != null) {
            this.client.interactionManager.clickButton(this.handler.syncId, id);
        }
    }

    private void sendSetting(String key, int value) {
        if (this.panel == null) {
            return;
        }
        if (!"remove".equals(key)) {
            this.confirmRemove = false;
        }
        ClientPlayNetworking.send(new HelperNetworking.UpdateHelperSettingC2SPayload(this.panel.uuid(), key, value));
    }

    @Override
    protected void init() {
        super.init();
        this.invWidgets.clear();
        this.taskWidgets.clear();
        this.miningWidgets.clear();
        this.craftWidgets.clear();
        this.burnWidgets.clear();
        this.settingsWidgets.clear();
        this.confirmRemove = false;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("← Список"), b -> HelperBotClient.requestHelpersList())
                .dimensions(this.x + 204, this.y + 8, 54, 16)
                .tooltip(Tooltip.of(Text.literal("Открыть список всех призванных помощников (J)")))
                .build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("×"), b -> this.close())
                .dimensions(this.x + 262, this.y + 8, 16, 16)
                .build());

        for (int i = 0; i < HelperScreenHandler.TOTAL_TABS; i++) {
            final int tabIdx = i;
            this.tabButtons[i] = this.addDrawableChild(ButtonWidget.builder(
                    Text.literal(TAB_LABELS[i]),
                    b -> {
                        this.confirmRemove = false;
                        clickHandlerButton(10 + tabIdx);
                    }
            ).dimensions(this.x + 8 + i * 45, this.y + 30, 44, 15).build());
        }

        initInventoryTab();
        initTasksTab();
        initMiningTab();
        initCraftTab();
        initBurnTab();
        initSettingsTab();

        this.reviveButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("§aВоскрес."), b -> sendSetting("resurrect", 0))
                .dimensions(this.x + 206, this.y + 232, 72, 16)
                .tooltip(Tooltip.of(Text.literal("Воскресить золотым яблоком из вашего инвентаря")))
                .build());

        refreshUi();
    }

    private void initInventoryTab() {
        this.prevPageButton = addTabWidget(this.invWidgets, ButtonWidget.builder(
                Text.literal("< Стр.1"),
                b -> clickHandlerButton(0)
        ).dimensions(this.x + 37, this.y + 142, 44, 15).build());

        this.nextPageButton = addTabWidget(this.invWidgets, ButtonWidget.builder(
                Text.literal("Стр.2 >"),
                b -> clickHandlerButton(1)
        ).dimensions(this.x + 171, this.y + 142, 44, 15).build());

        this.armorToggleTopButton = addTabWidget(this.invWidgets, ButtonWidget.builder(
                Text.literal("Бр: ВКЛ"),
                b -> clickHandlerButton(2)
        ).dimensions(this.x + 222, this.y + 128, 56, 15)
                .tooltip(Tooltip.of(Text.literal("Показать или скрыть броню на модели")))
                .build());
    }

    private void initTasksTab() {
        HelperTask[] tasks = HelperTask.values();
        String[] labels = {"Ожидание", "Следовать", "Прогрузка", "Бой", "Копка", "Стройка", "Рейд", "Рыбалка", "Крафт"};
        for (int i = 0; i < tasks.length; i++) {
            final int taskOrdinal = i;
            int col = i % 3;
            int row = i / 3;
            this.taskModeButtons[i] = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                    Text.literal(labels[i]),
                    b -> sendSetting("task", taskOrdinal)
            ).dimensions(this.x + 14 + col * 87, this.y + 60 + row * 15, 85, 14)
                    .tooltip(Tooltip.of(Text.literal(tasks[i].getDisplayName())))
                    .build());
        }

        addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("ТП ко мне"),
                b -> sendSetting("tp", 0)
        ).dimensions(this.x + 14, this.y + 112, 84, 15).build());

        addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("На склад"),
                b -> sendSetting("deposit_now", 0)
        ).dimensions(this.x + 102, this.y + 112, 84, 15).build());

        addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("Разметчик"),
                b -> sendSetting("wand", 0)
        ).dimensions(this.x + 190, this.y + 112, 84, 15)
                .tooltip(Tooltip.of(Text.literal("Выдать палку для выделения области (ЛКМ=pos1, ПКМ=pos2)")))
                .build());

        this.chunkMinusButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("-"),
                b -> sendSetting("chunk_radius_delta", -1)
        ).dimensions(this.x + 76, this.y + 129, 20, 15)
                .tooltip(Tooltip.of(Text.literal("Уменьшить радиус прогрузки чанков (мин. 3×3)")))
                .build());

        this.chunkPlusButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("+"),
                b -> sendSetting("chunk_radius_delta", 1)
        ).dimensions(this.x + 172, this.y + 129, 20, 15)
                .tooltip(Tooltip.of(Text.literal("Увеличить радиус прогрузки чанков (макс. 11×11)")))
                .build());

        this.raidPauseMinusButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("-"),
                b -> sendSetting("raid_pause_delta", -5)
        ).dimensions(this.x + 92, this.y + 146, 20, 15)
                .tooltip(Tooltip.of(Text.literal("Уменьшить паузу между рейдами (шаг 5 сек, мин. 5 сек)")))
                .build());

        this.raidPausePlusButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("+"),
                b -> sendSetting("raid_pause_delta", 5)
        ).dimensions(this.x + 172, this.y + 146, 20, 15)
                .tooltip(Tooltip.of(Text.literal("Увеличить паузу между рейдами (шаг 5 сек, макс. 60 сек)")))
                .build());

        this.buildWallButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("Стена"),
                b -> sendSetting("build_shape", 0)
        ).dimensions(this.x + 14, this.y + 180, 84, 16).build());

        this.buildFloorButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("Пол"),
                b -> sendSetting("build_shape", 1)
        ).dimensions(this.x + 102, this.y + 180, 84, 16).build());

        this.buildBoxButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(
                Text.literal("Коробка"),
                b -> sendSetting("build_shape", 2)
        ).dimensions(this.x + 190, this.y + 180, 84, 16).build());

        addTabWidget(this.taskWidgets, ButtonWidget.builder(Text.literal("-"), b -> sendSetting("build_p1_delta", -1))
                .dimensions(this.x + 14, this.y + 199, 20, 16).build());
        addTabWidget(this.taskWidgets, ButtonWidget.builder(Text.literal("+"), b -> sendSetting("build_p1_delta", 1))
                .dimensions(this.x + 86, this.y + 199, 20, 16).build());

        this.buildP2MinusButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(Text.literal("-"), b -> sendSetting("build_p2_delta", -1))
                .dimensions(this.x + 114, this.y + 199, 20, 16).build());
        this.buildP2PlusButton = addTabWidget(this.taskWidgets, ButtonWidget.builder(Text.literal("+"), b -> sendSetting("build_p2_delta", 1))
                .dimensions(this.x + 186, this.y + 199, 20, 16).build());

        addTabWidget(this.taskWidgets, ButtonWidget.builder(Text.literal("§aНачать"), b -> sendSetting("build_start", 0))
                .dimensions(this.x + 214, this.y + 199, 60, 16).build());
    }

    private void initMiningTab() {
        this.modeQuarryButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Карьер"),
                b -> sendSetting("mine_mode", 0)
        ).dimensions(this.x + 14, this.y + 64, 62, 18).build());

        this.modeTunnelButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Туннель"),
                b -> sendSetting("mine_mode", 1)
        ).dimensions(this.x + 79, this.y + 64, 62, 18).build());

        this.modeStairButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Лестница"),
                b -> sendSetting("mine_mode", 2)
        ).dimensions(this.x + 144, this.y + 64, 62, 18).build());

        this.modeVeinButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Жилы"),
                b -> sendSetting("mine_mode", 3)
        ).dimensions(this.x + 209, this.y + 64, 62, 18).build());

        addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("-"), b -> sendSetting("mine_radius_delta", -1))
                .dimensions(this.x + 76, this.y + 112, 20, 16).build());
        addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("+"), b -> sendSetting("mine_radius_delta", 1))
                .dimensions(this.x + 124, this.y + 112, 20, 16).build());

        addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("-10"), b -> sendSetting("stair_y_delta", -10))
                .dimensions(this.x + 196, this.y + 112, 24, 16).build());
        addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("+10"), b -> sendSetting("stair_y_delta", 10))
                .dimensions(this.x + 248, this.y + 112, 24, 16).build());

        this.tunnel1x2Button = addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("1×2"), b -> sendSetting("tunnel_size", 0))
                .dimensions(this.x + 14, this.y + 136, 38, 16).build());
        this.tunnel2x2Button = addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("2×2"), b -> sendSetting("tunnel_size", 1))
                .dimensions(this.x + 55, this.y + 136, 38, 16).build());
        this.tunnel3x3Button = addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("3×3"), b -> sendSetting("tunnel_size", 2))
                .dimensions(this.x + 96, this.y + 136, 38, 16).build());

        addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("-8"), b -> sendSetting("tunnel_len_delta", -8))
                .dimensions(this.x + 188, this.y + 136, 24, 16).build());
        addTabWidget(this.miningWidgets, ButtonWidget.builder(Text.literal("+8"), b -> sendSetting("tunnel_len_delta", 8))
                .dimensions(this.x + 248, this.y + 136, 24, 16).build());

        this.autoTorchButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Факелы"),
                b -> sendSetting("toggle_autotorch", 0)
        ).dimensions(this.x + 14, this.y + 184, 126, 18).build());

        this.sealFluidsButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Жидкости"),
                b -> sendSetting("toggle_sealfluids", 0)
        ).dimensions(this.x + 146, this.y + 184, 126, 18).build());

        this.durabilityButton = addTabWidget(this.miningWidgets, ButtonWidget.builder(
                Text.literal("Защита прочности"),
                b -> sendSetting("toggle_durability", 0)
        ).dimensions(this.x + 14, this.y + 206, 258, 18).build());
    }

    private void initCraftTab() {
        this.craftToggleButton = addTabWidget(this.craftWidgets, ButtonWidget.builder(
                Text.literal("Запустить"),
                b -> sendSetting("craft_toggle", 0)
        ).dimensions(this.x + 14, this.y + 64, 84, 18)
                .tooltip(Tooltip.of(Text.literal("Включить/остановить автоматический крафт из сундуков")))
                .build());

        addTabWidget(this.craftWidgets, ButtonWidget.builder(
                Text.literal("Сканировать"),
                b -> sendSetting("craft_scan", 0)
        ).dimensions(this.x + 102, this.y + 64, 84, 18)
                .tooltip(Tooltip.of(Text.literal("Проанализировать сундуки рядом и обновить список предметов/рецептов")))
                .build());

        addTabWidget(this.craftWidgets, ButtonWidget.builder(
                Text.literal("Скрафтить ×1"),
                b -> sendSetting("craft_once", 0)
        ).dimensions(this.x + 190, this.y + 64, 84, 18)
                .tooltip(Tooltip.of(Text.literal("Выполнить один крафт прямо сейчас")))
                .build());

        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("< Вход"), b -> sendSetting("craft_input_step", -1))
                .dimensions(this.x + 14, this.y + 113, 56, 17).build());
        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Вход >"), b -> sendSetting("craft_input_step", 1))
                .dimensions(this.x + 73, this.y + 113, 56, 17).build());
        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Любой"), b -> sendSetting("craft_input_any", 0))
                .dimensions(this.x + 132, this.y + 113, 68, 17).build());
        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Из руки"), b -> sendSetting("craft_input_hand", 0))
                .dimensions(this.x + 203, this.y + 113, 69, 17)
                .tooltip(Tooltip.of(Text.literal("Взять предмет из основной руки как исходный ресурс")))
                .build());

        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("< Цель"), b -> sendSetting("craft_target_step", -1))
                .dimensions(this.x + 14, this.y + 161, 56, 17).build());
        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Цель >"), b -> sendSetting("craft_target_step", 1))
                .dimensions(this.x + 73, this.y + 161, 56, 17).build());
        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Авто"), b -> sendSetting("craft_target_auto", 0))
                .dimensions(this.x + 132, this.y + 161, 68, 17).build());
        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Из руки"), b -> sendSetting("craft_target_hand", 0))
                .dimensions(this.x + 203, this.y + 161, 69, 17)
                .tooltip(Tooltip.of(Text.literal("Взять предмет из основной руки как цель крафта")))
                .build());

        this.craftRadiusMinusButton = addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("-"), b -> sendSetting("craft_radius_delta", -1))
                .dimensions(this.x + 60, this.y + 193, 18, 15).build());
        this.craftRadiusPlusButton = addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("+"), b -> sendSetting("craft_radius_delta", 1))
                .dimensions(this.x + 102, this.y + 193, 18, 15).build());

        this.craftOutputButton = addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Вых: Склад"), b -> sendSetting("craft_toggle_output", 0))
                .dimensions(this.x + 126, this.y + 193, 96, 15)
                .tooltip(Tooltip.of(Text.literal("Куда складывать результат: в указанный склад или в инвентарь помощника")))
                .build());

        addTabWidget(this.craftWidgets, ButtonWidget.builder(Text.literal("Сброс"), b -> sendSetting("craft_clear", 0))
                .dimensions(this.x + 226, this.y + 193, 46, 15).build());
    }

    private void initBurnTab() {
        this.burnToggleButton = addTabWidget(this.burnWidgets, ButtonWidget.builder(
                Text.literal("Авто: ВЫКЛ"),
                b -> sendSetting("burn_toggle", 0)
        ).dimensions(this.x + 14, this.y + 63, 104, 18)
                .tooltip(Tooltip.of(Text.literal("Автоматически сжигать выбранные блоки (при копке оставляет 1 стак для затыкания лавы)")))
                .build());

        addTabWidget(this.burnWidgets, ButtonWidget.builder(
                Text.literal("§6Сжечь сейчас"),
                b -> sendSetting("burn_now", 0)
        ).dimensions(this.x + 122, this.y + 63, 86, 18)
                .tooltip(Tooltip.of(Text.literal("Немедленно сжечь все подходящие блоки из списка в инвентаре бота")))
                .build());

        addTabWidget(this.burnWidgets, ButtonWidget.builder(
                Text.literal("Очистить"),
                b -> sendSetting("burn_clear", 0)
        ).dimensions(this.x + 212, this.y + 63, 60, 18)
                .tooltip(Tooltip.of(Text.literal("Очистить список блоков для сжигания")))
                .build());

        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("< Инв"), b -> sendSetting("burn_pick_step", -1))
                .dimensions(this.x + 14, this.y + 112, 40, 17)
                .tooltip(Tooltip.of(Text.literal("Предыдущий предмет из инвентаря помощника")))
                .build());
        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("Инв >"), b -> sendSetting("burn_pick_step", 1))
                .dimensions(this.x + 57, this.y + 112, 40, 17)
                .tooltip(Tooltip.of(Text.literal("Следующий предмет из инвентаря помощника")))
                .build());
        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("+ Выбр."), b -> sendSetting("burn_add_picked", 0))
                .dimensions(this.x + 100, this.y + 112, 50, 17)
                .tooltip(Tooltip.of(Text.literal("Добавить выбранный предмет из инвентаря бота в список сжигания")))
                .build());
        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("+ Рука"), b -> sendSetting("burn_add_hand", 0))
                .dimensions(this.x + 153, this.y + 112, 58, 17)
                .tooltip(Tooltip.of(Text.literal("Добавить блок/предмет из вашей основной руки")))
                .build());
        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("- Рука"), b -> sendSetting("burn_remove_hand", 0))
                .dimensions(this.x + 214, this.y + 112, 58, 17)
                .tooltip(Tooltip.of(Text.literal("Убрать блок/предмет из вашей основной руки из списка")))
                .build());

        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("+ Мусор шахты"), b -> sendSetting("burn_preset_mine", 0))
                .dimensions(this.x + 14, this.y + 157, 94, 18)
                .tooltip(Tooltip.of(Text.literal("Булыжник, камень, сланец, земля, гравий, туф, андезит, диорит, гранит, незерак, базальт, чернокамень")))
                .build());
        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("+ Булыжник"), b -> sendSetting("burn_preset_cobble", 0))
                .dimensions(this.x + 111, this.y + 157, 76, 18)
                .tooltip(Tooltip.of(Text.literal("Добавить булыжник и колотый глубинный сланец")))
                .build());
        addTabWidget(this.burnWidgets, ButtonWidget.builder(Text.literal("+ Земля/Гравий"), b -> sendSetting("burn_preset_dirt", 0))
                .dimensions(this.x + 190, this.y + 157, 82, 18)
                .tooltip(Tooltip.of(Text.literal("Добавить землю, гравий, песок и незерак")))
                .build());
    }

    private void initSettingsTab() {
        this.autoTpButton = addTabWidget(this.settingsWidgets, ButtonWidget.builder(
                Text.literal("Авто-ТП"),
                b -> sendSetting("toggle_autotp", 0)
        ).dimensions(this.x + 14, this.y + 63, 84, 18).build());

        this.armorHideButton = addTabWidget(this.settingsWidgets, ButtonWidget.builder(
                Text.literal("Броня"),
                b -> sendSetting("toggle_armor", 0)
        ).dimensions(this.x + 102, this.y + 63, 84, 18).build());

        this.borderToggleButton = addTabWidget(this.settingsWidgets, ButtonWidget.builder(
                Text.literal("Границы"),
                b -> sendSetting("toggle_border", 0)
        ).dimensions(this.x + 190, this.y + 63, 84, 18).build());

        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Pos1 тут"), b -> sendSetting("area_pos1", 0))
                .dimensions(this.x + 14, this.y + 110, 62, 15).build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Pos2 тут"), b -> sendSetting("area_pos2", 0))
                .dimensions(this.x + 79, this.y + 110, 62, 15).build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Разметчик"), b -> sendSetting("wand", 0))
                .dimensions(this.x + 144, this.y + 110, 72, 15).build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Сброс"), b -> sendSetting("area_clear", 0))
                .dimensions(this.x + 219, this.y + 110, 53, 15).build());

        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Склад рядом"), b -> sendSetting("deposit_set", 0))
                .dimensions(this.x + 14, this.y + 139, 82, 15).build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Выгрузить"), b -> sendSetting("deposit_now", 0))
                .dimensions(this.x + 99, this.y + 139, 72, 15).build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Сброс"), b -> sendSetting("deposit_clear", 0))
                .dimensions(this.x + 174, this.y + 139, 53, 15).build());

        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("+ Из руки"), b -> sendSetting("wl_add_hand", 0))
                .dimensions(this.x + 14, this.y + 174, 62, 15)
                .tooltip(Tooltip.of(Text.literal("Добавить блок из основной руки в белый список копки")))
                .build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Очист."), b -> sendSetting("wl_clear", 0))
                .dimensions(this.x + 79, this.y + 174, 48, 15).build());

        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("+ Из руки"), b -> sendSetting("bl_add_hand", 0))
                .dimensions(this.x + 146, this.y + 174, 62, 15)
                .tooltip(Tooltip.of(Text.literal("Добавить блок из основной руки в чёрный список")))
                .build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Очист."), b -> sendSetting("bl_clear", 0))
                .dimensions(this.x + 211, this.y + 174, 48, 15).build());

        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("< Скин"), b -> sendSetting("skin_step", -1))
                .dimensions(this.x + 14, this.y + 206, 50, 17).build());
        addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Скин >"), b -> sendSetting("skin_step", 1))
                .dimensions(this.x + 67, this.y + 206, 50, 17).build());
        this.slimToggleButton = addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("Wide"), b -> sendSetting("toggle_slim", 0))
                .dimensions(this.x + 120, this.y + 206, 64, 17).build());

        this.removeButton = addTabWidget(this.settingsWidgets, ButtonWidget.builder(Text.literal("§cУдалить"), b -> {
            if (!this.confirmRemove) {
                this.confirmRemove = true;
                refreshUi();
            } else {
                sendSetting("remove", 0);
            }
        }).dimensions(this.x + 206, this.y + 206, 66, 17)
                .tooltip(Tooltip.of(Text.literal("Нажмите дважды, чтобы удалить помощника")))
                .build());
    }

    private ButtonWidget addTabWidget(List<ButtonWidget> group, ButtonWidget widget) {
        group.add(widget);
        return this.addDrawableChild(widget);
    }

    private void refreshUi() {
        int tab = this.handler.getTab();
        for (int i = 0; i < this.tabButtons.length; i++) {
            if (this.tabButtons[i] != null) {
                String prefix = (i == tab) ? "§e" : "§7";
                this.tabButtons[i].setMessage(Text.literal(prefix + TAB_LABELS[i]));
                this.tabButtons[i].active = (i != tab);
            }
        }

        setGroupVisible(this.invWidgets, tab == HelperScreenHandler.TAB_INVENTORY);
        setGroupVisible(this.taskWidgets, tab == HelperScreenHandler.TAB_TASKS);
        setGroupVisible(this.miningWidgets, tab == HelperScreenHandler.TAB_MINING);
        setGroupVisible(this.craftWidgets, tab == HelperScreenHandler.TAB_CRAFT);
        setGroupVisible(this.burnWidgets, tab == HelperScreenHandler.TAB_BURN);
        setGroupVisible(this.settingsWidgets, tab == HelperScreenHandler.TAB_SETTINGS);

        int page = this.handler.getPage();
        if (this.prevPageButton != null) this.prevPageButton.active = page > 0;
        if (this.nextPageButton != null) this.nextPageButton.active = page < HelperScreenHandler.TOTAL_PAGES - 1;
        if (this.armorToggleTopButton != null) {
            this.armorToggleTopButton.setMessage(Text.literal(this.handler.isArmorHidden() ? "§cБр: СКР" : "§aБр: ВКЛ"));
        }

        HelperNetworking.HelperPanelSnapshot s = this.panel;
        boolean hasData = (s != null);

        if (this.reviveButton != null) {
            this.reviveButton.visible = hasData && "KNOCKOUT".equalsIgnoreCase(s.taskName());
        }

        HelperTask[] tasks = HelperTask.values();
        String[] taskLabels = {"Ожидание", "Следовать", "Прогрузка", "Бой", "Копка", "Стройка", "Рейд", "Рыбалка", "Крафт"};
        for (int i = 0; i < tasks.length; i++) {
            if (this.taskModeButtons[i] != null) {
                boolean activeTask = hasData && tasks[i].name().equalsIgnoreCase(s.taskName());
                this.taskModeButtons[i].setMessage(Text.literal((activeTask ? "§a● " : "") + taskLabels[i]));
            }
        }

        if (this.chunkMinusButton != null && this.chunkPlusButton != null) {
            int cr = hasData ? s.chunkloadRadius() : 3;
            this.chunkMinusButton.active = cr > 1;
            this.chunkPlusButton.active = cr < 5;
        }

        if (this.raidPauseMinusButton != null && this.raidPausePlusButton != null) {
            int rp = hasData ? s.raidPauseSeconds() : 15;
            this.raidPauseMinusButton.active = rp > 5;
            this.raidPausePlusButton.active = rp < 60;
        }

        if (this.buildWallButton != null) {
            String shape = hasData ? s.buildShape() : "wall";
            this.buildWallButton.setMessage(Text.literal(("wall".equals(shape) ? "§e● " : "") + "Стена"));
            this.buildFloorButton.setMessage(Text.literal(("floor".equals(shape) ? "§e● " : "") + "Пол"));
            this.buildBoxButton.setMessage(Text.literal(("box".equals(shape) ? "§e● " : "") + "Коробка"));
            boolean isBox = "box".equals(shape);
            this.buildP2MinusButton.active = !isBox;
            this.buildP2PlusButton.active = !isBox;
        }

        if (this.modeQuarryButton != null) {
            String mm = hasData ? s.mineMode() : "quarry";
            this.modeQuarryButton.setMessage(Text.literal(("quarry".equals(mm) ? "§e● " : "") + "Карьер"));
            this.modeTunnelButton.setMessage(Text.literal(("tunnel".equals(mm) ? "§e● " : "") + "Туннель"));
            this.modeStairButton.setMessage(Text.literal(("stair".equals(mm) ? "§e● " : "") + "Лестница"));
            this.modeVeinButton.setMessage(Text.literal(("vein".equals(mm) ? "§e● " : "") + "Жилы"));

            int tw = hasData ? s.tunnelWidth() : 1;
            this.tunnel1x2Button.setMessage(Text.literal((tw == 1 ? "§e" : "") + "1×2"));
            this.tunnel2x2Button.setMessage(Text.literal((tw == 2 ? "§e" : "") + "2×2"));
            this.tunnel3x3Button.setMessage(Text.literal((tw == 3 ? "§e" : "") + "3×3"));

            this.autoTorchButton.setMessage(toggleText("Факелы", hasData && s.autoTorch()));
            this.sealFluidsButton.setMessage(toggleText("Жидкости", hasData && s.sealFluids()));
            this.durabilityButton.setMessage(toggleText("Защита прочности (≤2 ед.)", hasData && s.toolDurability()));
        }

        if (this.craftToggleButton != null) {
            boolean crafting = hasData && "CRAFT".equalsIgnoreCase(s.taskName());
            this.craftToggleButton.setMessage(Text.literal(crafting ? "§c■ Стоп" : "§a▶ Запустить"));
            int craftR = hasData ? s.craftRadius() : 6;
            this.craftRadiusMinusButton.active = craftR > 1;
            this.craftRadiusPlusButton.active = craftR < 12;
            boolean toDep = !hasData || s.craftToDeposit();
            this.craftOutputButton.setMessage(Text.literal(toDep ? "Вых: §eСклад" : "Вых: §bИнв."));
        }

        if (this.burnToggleButton != null) {
            this.burnToggleButton.setMessage(toggleText("Авто", hasData && s.autoBurn()));
        }

        if (this.autoTpButton != null) {
            this.autoTpButton.setMessage(toggleText("Авто-ТП", hasData && s.autoTeleport()));
            boolean armorHidden = hasData ? s.hideArmor() : this.handler.isArmorHidden();
            this.armorHideButton.setMessage(Text.literal(armorHidden ? "Броня: §cСКР" : "Броня: §aВКЛ"));
            this.borderToggleButton.setMessage(toggleText("Границы", hasData && s.showAreaBorder()));
            boolean slim = hasData && s.slim();
            this.slimToggleButton.setMessage(Text.literal(slim ? "§bSlim (3px)" : "§fWide (4px)"));
        }

        if (this.removeButton != null) {
            this.removeButton.setMessage(Text.literal(this.confirmRemove ? "§4§lТочно?" : "§cУдалить"));
        }
    }

    private void setGroupVisible(List<ButtonWidget> group, boolean visible) {
        for (ButtonWidget w : group) {
            w.visible = visible;
        }
    }

    private Text toggleText(String label, boolean on) {
        return Text.literal(label + ": " + (on ? "§aВКЛ" : "§cВЫКЛ"));
    }

    private void drawPanelBox(DrawContext context, int x, int y, int w, int h, int bg, int border) {
        context.fill(x, y, x + w, y + h, border);
        context.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
    }

    @Override
    protected void drawBackground(DrawContext context, float deltaTicks, int mouseX, int mouseY) {
        int gx = this.x;
        int gy = this.y;
        int gw = this.backgroundWidth;
        int gh = this.backgroundHeight;

        context.fill(gx - 2, gy - 2, gx + gw + 2, gy + gh + 2, BG_OUTER);
        context.fill(gx - 1, gy - 1, gx + gw + 1, gy + gh + 1, BORDER_HIGHLIGHT);
        context.fill(gx, gy, gx + gw, gy + gh, BG_MAIN);

        context.fill(gx, gy, gx + gw, gy + 28, BG_HEADER);
        context.fill(gx, gy + 28, gx + gw, gy + 29, BORDER_SUBTLE);

        String skinId = this.panel != null ? this.panel.skinId() : HelperSkinRegistry.DEFAULT_ID;
        Identifier texture = resolveSkinTexture(skinId);
        drawPanelBox(context, gx + 7, gy + 5, 22, 22, 0xFF151820, BORDER_HIGHLIGHT);
        drawFaceIcon(context, texture, gx + 8, gy + 6, 20);

        float hp = this.panel != null ? this.panel.health() : 40.0f;
        float maxHp = this.panel != null ? Math.max(1.0f, this.panel.maxHealth()) : 40.0f;
        float hpRatio = Math.max(0.0f, Math.min(1.0f, hp / maxHp));
        int barX = gx + 128;
        context.fill(barX, gy + 7, barX + 68, gy + 15, 0xFF12151C);
        int hpColor = hpRatio > 0.55f ? 0xFF42C767 : (hpRatio > 0.25f ? 0xFFE5A93B : 0xFFE05252);
        context.fill(barX + 1, gy + 8, barX + 1 + Math.round(66 * hpRatio), gy + 14, hpColor);

        int used = this.panel != null ? this.panel.usedSlots() : 0;
        float slotRatio = Math.max(0.0f, Math.min(1.0f, used / 100.0f));
        context.fill(barX, gy + 18, barX + 68, gy + 24, 0xFF12151C);
        int slotColor = used >= 90 ? 0xFFE05252 : (used >= 70 ? 0xFFE5A93B : 0xFF4DA3FF);
        context.fill(barX + 1, gy + 19, barX + 1 + Math.round(66 * slotRatio), gy + 23, slotColor);

        int tab = this.handler.getTab();
        if (tab == HelperScreenHandler.TAB_INVENTORY) {
            for (int i = 0; i < this.handler.slots.size(); i++) {
                Slot slot = this.handler.slots.get(i);
                if (!slot.isEnabled()) {
                    continue;
                }
                int sx = gx + slot.x - 1;
                int sy = gy + slot.y - 1;
                int border = i < 6 ? 0xFF515E7A : 0xFF333949;
                int fill = i < 6 ? 0xFF282E3D : 0xFF14171F;
                context.fill(sx, sy, sx + 18, sy + 18, border);
                context.fill(sx + 1, sy + 1, sx + 17, sy + 17, fill);
                if (i < EQUIP_HINTS.length && !slot.hasStack()) {
                    context.drawText(this.textRenderer, EQUIP_HINTS[i], sx + 6, sy + 5, 0xFF6B7794, false);
                }
            }

            drawPanelBox(context, gx + 222, gy + 48, 56, 76, 0xFF14171F, BORDER_SUBTLE);
            boolean slim = this.panel != null && this.panel.slim();
            drawFullBodyPreview(context, texture, slim, gx + 250, gy + 54, 2);

            context.fill(gx + 8, gy + 160, gx + gw - 8, gy + 161, BORDER_SUBTLE);
            if (this.panel != null) {
                drawPanelBox(context, gx + 212, gy + 171, 66, 74, BG_CARD, BORDER_SUBTLE);
            }
        } else if (tab == HelperScreenHandler.TAB_TASKS) {
            drawPanelBox(context, gx + 8, gy + 48, 270, 58, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 109, 270, 54, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 166, 270, 65, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 234, 270, 14, 0xFF151820, BORDER_SUBTLE);
        } else if (tab == HelperScreenHandler.TAB_MINING) {
            drawPanelBox(context, gx + 8, gy + 48, 270, 44, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 96, 270, 68, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 168, 270, 62, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 234, 270, 14, 0xFF151820, BORDER_SUBTLE);
        } else if (tab == HelperScreenHandler.TAB_CRAFT) {
            drawPanelBox(context, gx + 8, gy + 48, 270, 42, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 94, 270, 44, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 142, 270, 44, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 190, 270, 40, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 234, 270, 14, 0xFF151820, BORDER_SUBTLE);
        } else if (tab == HelperScreenHandler.TAB_BURN) {
            drawPanelBox(context, gx + 8, gy + 48, 270, 40, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 92, 270, 44, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 140, 270, 42, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 186, 270, 44, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 234, 270, 14, 0xFF151820, BORDER_SUBTLE);
        } else if (tab == HelperScreenHandler.TAB_SETTINGS) {
            drawPanelBox(context, gx + 8, gy + 48, 270, 44, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 96, 270, 62, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 162, 270, 32, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 198, 270, 32, BG_CARD, BORDER_SUBTLE);
            drawPanelBox(context, gx + 8, gy + 234, 270, 14, 0xFF151820, BORDER_SUBTLE);
        }
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        String name = this.panel != null ? this.panel.name() : this.title.getString();
        context.drawText(this.textRenderer, trimToWidth(name, 90), 34, 6, 0xFFFFFFFF, true);

        String taskName = this.panel != null ? this.panel.taskName() : "IDLE";
        context.drawText(this.textRenderer, shortTaskLabel(taskName), 34, 17, taskColor(taskName), false);

        if (this.panel != null) {
            String hpStr = String.format("%.0f/%.0f", this.panel.health(), this.panel.maxHealth());
            int hpW = this.textRenderer.getWidth(hpStr);
            context.drawText(this.textRenderer, hpStr, 162 - hpW / 2, 7, 0xFFFFFFFF, true);

            String slotStr = this.panel.usedSlots() + "/100";
            int slotW = this.textRenderer.getWidth(slotStr);
            context.drawText(this.textRenderer, slotStr, 162 - slotW / 2, 17, 0xFFDCE6FF, false);
        }

        int tab = this.handler.getTab();
        if (tab == HelperScreenHandler.TAB_INVENTORY) {
            int page = this.handler.getPage();
            int from = page * HelperScreenHandler.PAGE_SIZE + 1;
            int to = from + HelperScreenHandler.PAGE_SIZE - 1;
            String pageInfo = "Стр." + (page + 1) + "/2 (" + from + "-" + to + ")";
            int pw = this.textRenderer.getWidth(pageInfo);
            context.drawText(this.textRenderer, pageInfo, 126 - pw / 2, 146, 0xFFC5CEE0, false);

            int used = this.panel != null ? this.panel.usedSlots() : 0;
            String invCount = used + "/100";
            int iw = this.textRenderer.getWidth(invCount);
            context.drawText(this.textRenderer, invCount, 250 - iw / 2, 147, used >= 90 ? 0xFFFF6B6B : 0xFF9AC5FF, false);

            context.drawText(this.textRenderer, "Инв. игрока", 46, 162, 0xFFB0BACF, false);

            if (this.panel != null) {
                context.drawText(this.textRenderer, "Позиция:", 216, 176, 0xFF8B98B8, false);
                context.drawText(this.textRenderer, "X: " + this.panel.x(), 216, 188, 0xFFE6ECF7, false);
                context.drawText(this.textRenderer, "Y: " + this.panel.y(), 216, 198, 0xFFE6ECF7, false);
                context.drawText(this.textRenderer, "Z: " + this.panel.z(), 216, 208, 0xFFE6ECF7, false);
                context.drawText(this.textRenderer, trimToWidth(this.panel.dimension(), 58), 216, 222, 0xFF7FD1FF, false);
                if (!"KNOCKOUT".equalsIgnoreCase(this.panel.taskName())) {
                    String model = this.panel.slim() ? "Slim" : "Wide";
                    context.drawText(this.textRenderer, model, 216, 233, 0xFF9EA8BD, false);
                }
            }
        } else if (tab == HelperScreenHandler.TAB_TASKS) {
            context.drawText(this.textRenderer, "Режим работы помощника", 14, 50, 0xFFD6DEEF, false);

            int cr = this.panel != null ? this.panel.chunkloadRadius() : 3;
            int side = cr * 2 + 1;
            context.drawText(this.textRenderer, "Прогрузка:", 14, 132, 0xFFB0BACF, false);
            String chunkStr = side + "×" + side + " (r=" + cr + ")";
            context.drawText(this.textRenderer, chunkStr, 134 - this.textRenderer.getWidth(chunkStr) / 2, 132, 0xFF66C2FF, false);
            context.drawText(this.textRenderer, "до 11×11", 200, 132, 0xFF8B98B8, false);

            int rp = this.panel != null ? this.panel.raidPauseSeconds() : 15;
            context.drawText(this.textRenderer, "Пауза рейда:", 14, 149, 0xFFB0BACF, false);
            String rpStr = rp + " сек";
            context.drawText(this.textRenderer, rpStr, 142 - this.textRenderer.getWidth(rpStr) / 2, 149, 0xFFFFB266, false);
            context.drawText(this.textRenderer, "5–60 сек", 200, 149, 0xFF8B98B8, false);

            context.drawText(this.textRenderer, "Строительство", 14, 169, 0xFFD6DEEF, false);

            String shape = this.panel != null ? this.panel.buildShape() : "wall";
            int p1 = this.panel != null ? this.panel.buildParam1() : 5;
            int p2 = this.panel != null ? this.panel.buildParam2() : 3;
            String l1 = "box".equals(shape) ? ("Разм:" + p1) : ("Дл:" + p1);
            String l2 = "floor".equals(shape) ? ("Шир:" + p2) : ("Выс:" + p2);
            context.drawText(this.textRenderer, l1, 60 - this.textRenderer.getWidth(l1) / 2, 203, 0xFFFFFFFF, false);
            if (!"box".equals(shape)) {
                context.drawText(this.textRenderer, l2, 160 - this.textRenderer.getWidth(l2) / 2, 203, 0xFFFFFFFF, false);
            } else {
                String dash = "куб";
                context.drawText(this.textRenderer, dash, 160 - this.textRenderer.getWidth(dash) / 2, 203, 0xFF8B98B8, false);
            }
            context.drawText(this.textRenderer, "Блоки берутся из инвентаря или сундука рядом (≤6 бл.)", 14, 219, 0xFF8B98B8, false);
            drawStatusBar(context);
        } else if (tab == HelperScreenHandler.TAB_MINING) {
            context.drawText(this.textRenderer, "Режим копки", 14, 52, 0xFFD6DEEF, false);
            context.drawText(this.textRenderer, "Параметры копки", 14, 100, 0xFFD6DEEF, false);
            context.drawText(this.textRenderer, "Безопасность и инструменты", 14, 172, 0xFFD6DEEF, false);

            int radius = this.panel != null ? this.panel.mineRadius() : 4;
            int stairY = this.panel != null ? this.panel.stairTargetY() : -58;
            int tLen = this.panel != null ? this.panel.tunnelLength() : 32;

            context.drawText(this.textRenderer, "Радиус:", 14, 116, 0xFFB0BACF, false);
            String rStr = String.valueOf(radius);
            context.drawText(this.textRenderer, rStr, 110 - this.textRenderer.getWidth(rStr) / 2, 116, 0xFFFFFFFF, false);

            context.drawText(this.textRenderer, "Цель Y:", 152, 116, 0xFFB0BACF, false);
            String yStr = String.valueOf(stairY);
            context.drawText(this.textRenderer, yStr, 234 - this.textRenderer.getWidth(yStr) / 2, 116, 0xFFFFFFFF, false);

            context.drawText(this.textRenderer, "Длина:", 144, 140, 0xFFB0BACF, false);
            String lStr = String.valueOf(tLen);
            context.drawText(this.textRenderer, lStr, 230 - this.textRenderer.getWidth(lStr) / 2, 140, 0xFFFFFFFF, false);
            drawStatusBar(context);
        } else if (tab == HelperScreenHandler.TAB_CRAFT) {
            context.drawText(this.textRenderer, "Автокрафт из сундуков", 14, 51, 0xFFD6DEEF, false);

            String inName = this.panel != null ? this.panel.craftInputName() : "Любой";
            String outName = this.panel != null ? this.panel.craftTargetName() : "Авто";
            context.drawText(this.textRenderer, trimToWidth("Входной предмет: " + inName, 258), 14, 98, 0xFF9AC5FF, false);
            context.drawText(this.textRenderer, trimToWidth("Цель крафта: " + outName, 258), 14, 146, 0xFF7BE88C, false);

            int cr = this.panel != null ? this.panel.craftRadius() : 6;
            context.drawText(this.textRenderer, "Радиус:", 14, 196, 0xFFB0BACF, false);
            String crStr = String.valueOf(cr);
            context.drawText(this.textRenderer, crStr, 90 - this.textRenderer.getWidth(crStr) / 2, 196, 0xFFFFFFFF, false);

            int chests = this.panel != null ? this.panel.craftChestsFound() : 0;
            int recipes = this.panel != null ? this.panel.craftRecipesFound() : 0;
            int total = this.panel != null ? this.panel.craftTotalCrafted() : 0;
            String stats = "Сундуков: " + chests + "  |  Рецептов: " + recipes + "  |  Всего: " + total;
            context.drawText(this.textRenderer, trimToWidth(stats, 258), 14, 214, 0xFFC5CEE0, false);
            drawStatusBar(context);
        } else if (tab == HelperScreenHandler.TAB_BURN) {
            context.drawText(this.textRenderer, "Сжигание блоков и мусора в инвентаре", 14, 51, 0xFFFFB266, false);

            String pickName = this.panel != null ? this.panel.burnPickName() : "—";
            context.drawText(this.textRenderer, trimToWidth("Выбор из инв. бота: " + pickName, 258), 14, 97, 0xFF9AC5FF, false);

            context.drawText(this.textRenderer, "Быстрые пресеты мусора", 14, 144, 0xFFD6DEEF, false);

            int count = this.panel != null ? this.panel.burnFilterCount() : 0;
            int burned = this.panel != null ? this.panel.totalBurnedCount() : 0;
            String preview = (this.panel != null && !this.panel.burnListPreview().isEmpty())
                    ? this.panel.burnListPreview()
                    : "список пуст";
            context.drawText(this.textRenderer, trimToWidth("В списке (" + count + ")  |  Сожжено всего: " + burned + " шт.", 258), 14, 191, 0xFFFFA866, false);
            context.drawText(this.textRenderer, trimToWidth(preview, 258), 14, 203, 0xFFD6DEEF, false);
            context.drawText(this.textRenderer, trimToWidth("Защита: инструменты, броня, тотемы, яблоки и опыт не горят", 258), 14, 216, 0xFF8B98B8, false);
            drawStatusBar(context);
        } else if (tab == HelperScreenHandler.TAB_SETTINGS) {
            context.drawText(this.textRenderer, "Поведение и отображение", 14, 52, 0xFFD6DEEF, false);
            String areaText = this.panel != null ? this.panel.areaText() : "не задана";
            String depText = this.panel != null ? this.panel.depositText() : "не задан";
            context.drawText(this.textRenderer, trimToWidth("Область: " + areaText, 258), 14, 100, 0xFFD6DEEF, false);
            context.drawText(this.textRenderer, trimToWidth("Склад: " + depText, 258), 14, 129, 0xFFD6DEEF, false);

            int wl = this.panel != null ? this.panel.whitelistCount() : 0;
            int bl = this.panel != null ? this.panel.blacklistCount() : 0;
            context.drawText(this.textRenderer, "Белый список: " + wl, 14, 165, 0xFF7BE88C, false);
            context.drawText(this.textRenderer, "Чёрный список: " + bl, 146, 165, 0xFFFF8585, false);
            drawStatusBar(context);
        }
    }

    private void drawStatusBar(DrawContext context) {
        String status = "";
        int color = 0xFF9EA8BD;
        int maxWidth = 258;
        if (this.panel != null) {
            if ("KNOCKOUT".equalsIgnoreCase(this.panel.taskName())) {
                maxWidth = 188;
            }
            if (!this.panel.statusMessage().isEmpty()) {
                status = this.panel.statusMessage();
                color = 0xFFE5D27B;
            } else {
                status = this.panel.dimension() + " | " + this.panel.x() + " " + this.panel.y() + " " + this.panel.z();
            }
        }
        context.drawText(this.textRenderer, trimToWidth(status, maxWidth), 14, 237, color, false);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        refreshUi();
        super.render(context, mouseX, mouseY, deltaTicks);
        this.drawMouseoverTooltip(context, mouseX, mouseY);
    }

    private Identifier resolveSkinTexture(String skinId) {
        HelperSkinRegistry.SkinEntry entry = HelperSkinRegistry.getById(skinId);
        return entry != null ? entry.texture() : HelperSkinRegistry.DEFAULT_ENTRY.texture();
    }

    private String shortTaskLabel(String taskName) {
        return switch (taskName.toUpperCase()) {
            case "FOLLOW" -> "Следует";
            case "CHUNKLOAD" -> {
                int r = this.panel != null ? this.panel.chunkloadRadius() : 3;
                int side = r * 2 + 1;
                yield "Прогр. " + side + "×" + side;
            }
            case "FIGHT" -> "Бой";
            case "MINE" -> "Копает";
            case "BUILD" -> "Строит";
            case "RAID_FARM" -> "Ферма рейдов";
            case "FISHING" -> "Рыбалка";
            case "CRAFT" -> "Крафт";
            case "KNOCKOUT" -> "✖ Нокаут";
            default -> "Ожидание";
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
