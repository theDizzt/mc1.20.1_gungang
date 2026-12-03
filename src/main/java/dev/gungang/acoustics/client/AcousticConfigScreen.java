package dev.gungang.acoustics.client;

import com.mojang.logging.LogUtils;
import dev.gungang.acoustics.AcousticConfig;
import dev.gungang.acoustics.FontPreset;
import dev.gungang.acoustics.server.AcousticPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

/** GunGang settings in the shared ArenaScreen look: tabs, two columns of rows that scroll when they do not fit, footer. */
public final class AcousticConfigScreen extends ArenaScreen {
    private static final int TABS = 4, ROW = 18, GAP = 4, INVALID = 0xFFFF7777;
    private final Screen parent;
    private final List<Option> options = new ArrayList<>();
    private final List<EditBox> inputs = new ArrayList<>();
    private int page;
    private Button saveButton;
    private Component status = Component.empty();
    private int scroll, maxScroll, keyBindingsY;

    public AcousticConfigScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
        // Sound: effects on the left, volume and footsteps on the right.
        toggle("enabled", AcousticConfig.ENABLED);
        toggle("lowPass", AcousticConfig.LOW_PASS);
        toggle("diffraction", AcousticConfig.DIFFRACTION);
        decimal(0, "wallStrength", AcousticConfig.WALL_STRENGTH, 0, 4);
        decimal(0, "smoothingSeconds", AcousticConfig.SMOOTHING, 0.01, 1);
        options.add(new Option(0, "minimumEffectVolume", AcousticConfig.MIN_EFFECT_VOLUME, s -> ConfigInput.integer(s, 0, 100), false));
        options.add(new Option(0, "waterEffects", AcousticConfig.WATER_EFFECTS, Boolean::parseBoolean, true).right());
        options.add(new Option(0, "footstepOcclusion", AcousticConfig.FOOTSTEP_OCCLUSION, Boolean::parseBoolean, true).right());
        options.add(new Option(0, "footstepVolume", AcousticConfig.FOOTSTEP_VOLUME, s -> ConfigInput.integer(s, 0, 300), false).right());
        options.add(new Option(0, "weaponVolume", AcousticConfig.WEAPON_VOLUME, s -> ConfigInput.integer(s, 0, 300), false).right());
        options.add(new Option(0, "cooldownReadyVolume", AcousticConfig.COOLDOWN_SOUND_VOLUME, s -> ConfigInput.integer(s, 0, 100), false).right());
        options.add(new Option(0, "darkMoonMusicVolume", AcousticConfig.DARK_MOON_MUSIC_VOLUME, s -> ConfigInput.integer(s, 0, 100), false).right());
        // Distance and performance on the left, sound/material lists on the right.
        decimal(1, "referenceDistance", AcousticConfig.REFERENCE_DISTANCE, 0.25, 16);
        decimal(1, "rolloff", AcousticConfig.ROLLOFF, 0.1, 4);
        integer("updatesPerTick", AcousticConfig.UPDATE_BUDGET, 1, 128);
        integer("maxTraceDistance", AcousticConfig.MAX_TRACE_DISTANCE, 16, 192);
        integer("diffractionRadius", AcousticConfig.DIFFRACTION_RADIUS, 1, 8);
        options.add(new Option(1, "excludedSounds", AcousticConfig.EXCLUDED_SOUNDS, s -> ConfigInput.entries(s, false), false).right().list());
        options.add(new Option(1, "materialOverrides", AcousticConfig.MATERIALS, s -> ConfigInput.entries(s, true), false).right().list());
        // HUD on the left, team display and controls on the right.
        options.add(new Option(2, "compass", AcousticConfig.COMPASS, Boolean::parseBoolean, true));
        options.add(new Option(2, "shooterHud", AcousticConfig.SHOOTER_HUD, Boolean::parseBoolean, true));
        options.add(new Option(2, "hudTilt", AcousticConfig.HUD_TILT, Boolean::parseBoolean, true));
        options.add(new Option(2, "hudOffsetX", AcousticConfig.HUD_OFFSET_X, s -> ConfigInput.integer(s, 0, 4096), false));
        options.add(new Option(2, "hudOffsetY", AcousticConfig.HUD_OFFSET_Y, s -> ConfigInput.integer(s, 0, 4096), false));
        options.add(new Option(2, "hudTextSize", AcousticConfig.HUD_TEXT_SIZE, s -> ConfigInput.integer(s, 100, 150), false));
        options.add(new Option(2, "hudBoldText", AcousticConfig.HUD_BOLD_TEXT, Boolean::parseBoolean, true));
        options.add(new Option(2, "lcdTimer", AcousticConfig.LCD_TIMER, Boolean::parseBoolean, true));
        options.add(new Option(2, "comboHud", AcousticConfig.COMBO_HUD, Boolean::parseBoolean, true));
        options.add(new Option(2, "teamNumberMarkers", AcousticConfig.TEAM_NUMBER_MARKERS, Boolean::parseBoolean, true));
        options.add(new Option(2, "statusHealthBar", AcousticConfig.STATUS_HEALTH_BAR, Boolean::parseBoolean, true));
        options.add(new Option(2, "teamHud", AcousticConfig.TEAM_HUD, Boolean::parseBoolean, true).right());
        options.add(new Option(2, "legacyTeamHud", AcousticConfig.LEGACY_TEAM_HUD, Boolean::parseBoolean, true).right());
        options.add(new Option(2, "teamWeaponNumbers", AcousticConfig.TEAM_WEAPON_NUMBERS, Boolean::parseBoolean, true).right());
        options.add(new Option(2, "killLog", AcousticConfig.KILL_LOG, Boolean::parseBoolean, true).right());
        options.add(new Option(2, "teamSilhouettes", AcousticConfig.TEAM_SILHOUETTES, Boolean::parseBoolean, true).right());
        options.add(new Option(2, "wheelFireSelect", AcousticConfig.WHEEL_FIRE_SELECT, Boolean::parseBoolean, true).right());
        decimal(2, "wheelFireSelectDelay", AcousticConfig.WHEEL_FIRE_SELECT_DELAY, 0, 10).right();
        options.add(new Option(2, "autoSprint", AcousticConfig.AUTO_SPRINT, Boolean::parseBoolean, true).right());
        options.add(new Option(2, "cooldownReadySound", AcousticConfig.COOLDOWN_SOUND, Boolean::parseBoolean, true).right());
        // Presets/files on the left, raster settings on the right.
        options.add(new Option(3, "customFont", AcousticConfig.CUSTOM_FONT, Boolean::parseBoolean, true));
        options.add(new Option(3, "fontPreset", AcousticConfig.FONT_PRESET, FontPreset::valueOf, false));
        options.add(new Option(3, "fontFile", AcousticConfig.FONT_FILE, ExternalFonts::filename, false));
        options.add(new Option(3, "fontOversample", AcousticConfig.FONT_OVERSAMPLE, s -> ConfigInput.integer(s, 1, 8), false).right());
        options.add(new Option(3, "fontSmoothing", AcousticConfig.FONT_SMOOTHING, Boolean::parseBoolean, true).right());
        decimal(3, "fontOffsetX", AcousticConfig.FONT_OFFSET_X, -8, 8).right();
        decimal(3, "fontOffsetY", AcousticConfig.FONT_OFFSET_Y, -8, 8).right();
    }

    private void toggle(String key, ForgeConfigSpec.BooleanValue value) {
        options.add(new Option(0, key, value, Boolean::parseBoolean, true));
    }
    private Option decimal(int page, String key, ForgeConfigSpec.DoubleValue value, double min, double max) {
        Option option = new Option(page, key, value, s -> ConfigInput.decimal(s, min, max), false);
        options.add(option);
        return option;
    }
    private void integer(String key, ForgeConfigSpec.IntValue value, int min, int max) {
        options.add(new Option(1, key, value, s -> ConfigInput.integer(s, min, max), false));
    }

    @Override protected void init() {
        inputs.clear();
        int left = left(), body = body(), inner = body - 24, tabWidth = inner / TABS;
        for (int i = 0; i < TABS; i++) {
            final int target = i;
            tabButton(text("tab." + i), left + 12 + i * tabWidth, 58, tabWidth - (i < TABS - 1 ? 4 : 0), 18, page == i,
                    () -> { if (page != target) { page = target; scroll = 0; rebuildWidgets(); } });
        }
        int contentHeight = layout();
        maxScroll = Math.max(0, contentHeight - (rowsBottom() - rowsTop()));
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        for (Option option : options) {
            if (option.page != page) continue;
            option.shownY = option.y - scroll;
            // Rows only partly inside the scrolling area are left out until scrolled fully into view.
            if (option.shownY < rowsTop() || option.shownY + option.height() > rowsBottom()) { option.shown = false; continue; }
            option.shown = true;
            int y = option.shownY;
            Tooltip tip = Tooltip.create(text(option.key + ".tip"));
            if (option.value == AcousticConfig.FONT_PRESET) {
                var b = button(presetLabel(option), option.x, y, option.width, ROW, true, ACCENT, () -> {
                    FontPreset[] presets = FontPreset.values();
                    option.draft = presets[(FontPreset.valueOf(option.draft).ordinal()+1)%presets.length].name();
                    status = Component.empty();
                    rebuildWidgets();
                });
                b.setTooltip(tip);
            } else if (option.toggle) {
                boolean on = Boolean.parseBoolean(option.draft);
                var b = toggleButton(text(option.key), option.x, y, option.width, ROW, !AcousticPolicy.locked(option.value), on, () -> {
                    option.draft = Boolean.toString(!Boolean.parseBoolean(option.draft));
                    status = Component.empty();
                    rebuildWidgets();
                });
                b.setTooltip(tip);
            } else {
                // Inputs sit right of their label; list inputs go under it.
                int inputWidth = option.list ? option.width : option.width * 2 / 5;
                int inputY = option.list ? y + 13 : y;
                EditBox box = new TacticalEditBox(font, option.x + option.width - inputWidth, inputY, inputWidth, ROW, text(option.key));
                box.setMaxLength(Math.max(32767, option.draft.length()));
                box.setValue(option.draft);
                box.setTooltip(tip);
                box.setResponder(value -> {
                    option.draft = value;
                    box.setTextColor(option.valid() ? INK : INVALID);
                    status = Component.empty();
                    validate();
                });
                box.setTextColor(option.valid() ? INK : INVALID);
                box.setEditable(!AcousticPolicy.locked(option.value));
                inputs.add(addRenderableWidget(box));
            }
        }
        if (page == 2 && keyBindingsY - scroll >= rowsTop() && keyBindingsY - scroll + ROW <= rowsBottom()) {
            button(text("keyBindings"), left + body - 12 - columnWidth(), keyBindingsY - scroll, columnWidth(), ROW, true, MUTED,
                    () -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options))).setTooltip(Tooltip.create(text("keyBindings.tip")));
        }
        int footer = height - 34, buttonWidth = (inner - 12) / 3;
        button(text("defaults"), left + 12, footer, buttonWidth, 20, true, MUTED, () -> {
            options.forEach(option -> { if (!AcousticPolicy.locked(option.value)) option.draft = Option.format(option.value.getDefault()); });
            status = Component.empty();
            rebuildWidgets();
        }).setTooltip(Tooltip.create(text("defaults.tip")));
        button(text("cancel"), left + 12 + buttonWidth + 6, footer, buttonWidth, 20, true, MUTED, this::onClose);
        saveButton = button(text("save"), left + 12 + 2 * (buttonWidth + 6), footer, inner - 2 * (buttonWidth + 6), 20, true, ACCENT, this::save);
        validate();
    }

    /** Places this page's options (unscrolled) and returns the height they take. */
    private int layout() {
        int left = left(), body = body();
        int[] rows = {rowsTop() + 2, rowsTop() + 2};
        for (Option option : options) {
            if (option.page != page) continue;
            int column = option.column;
            option.x = column == 0 ? left + 12 : left + body - 12 - columnWidth();
            option.width = columnWidth();
            option.y = rows[column];
            rows[column] += option.height() + GAP;
        }
        keyBindingsY = rows[1];
        if (page == 2) rows[1] += ROW + GAP;
        return Math.max(rows[0], rows[1]) - rowsTop();
    }
    private int columnWidth() { return (body() - 24 - 10) / 2; }
    /** The scrolling rows: under the tabs, above the status line and the footer buttons. */
    private int rowsTop() { return 84; }
    private int rowsBottom() { return height - 52; }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (maxScroll > 0 && mouseY >= rowsTop() && mouseY <= rowsBottom()) {
            int next = Math.max(0, Math.min(maxScroll, scroll - (int) Math.round(delta * (ROW + GAP))));
            if (next != scroll) { scroll = next; rebuildWidgets(); }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private void validate() {
        if (saveButton != null) saveButton.active = options.stream().allMatch(Option::valid);
    }

    private void save() {
        if (!options.stream().allMatch(Option::valid)) return;
        List<Object> before = options.stream().map(o -> (Object) o.value.get()).toList();
        boolean oldFont = AcousticConfig.CUSTOM_FONT.get();
        String oldFontFile = AcousticConfig.FONT_FILE.get();
        FontPreset oldPreset = AcousticConfig.FONT_PRESET.get();
        int oldOversample = AcousticConfig.FONT_OVERSAMPLE.get();
        boolean oldSmoothing = AcousticConfig.FONT_SMOOTHING.get();
        double oldOffsetX = AcousticConfig.FONT_OFFSET_X.get();
        double oldOffsetY = AcousticConfig.FONT_OFFSET_Y.get();
        try {
            options.forEach(o -> { if (!AcousticPolicy.locked(o.value)) o.set(o.parse.apply(o.draft)); });
            AcousticConfig.SPEC.save();
            onClose();
            if (oldFont != AcousticConfig.CUSTOM_FONT.get()
                    || !oldFontFile.equals(AcousticConfig.FONT_FILE.get())
                    || oldPreset != AcousticConfig.FONT_PRESET.get()
                    || oldOversample != AcousticConfig.FONT_OVERSAMPLE.get()
                    || oldSmoothing != AcousticConfig.FONT_SMOOTHING.get()
                    || oldOffsetX != AcousticConfig.FONT_OFFSET_X.get()
                    || oldOffsetY != AcousticConfig.FONT_OFFSET_Y.get()) {
                minecraft.getResourcePackRepository().reload();
                minecraft.reloadResourcePacks();
            }
        } catch (RuntimeException failure) {
            for (int i = 0; i < options.size(); i++) options.get(i).set(before.get(i));
            status = text("saveFailed");
            LogUtils.getLogger().error("Could not save acoustic settings", failure);
        }
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }
    @Override public void tick() { inputs.forEach(EditBox::tick); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        shell(graphics, text("hint." + page));
        int left = left(), right = left + body();
        // The scrolling rows sit in one inset card; labels are clipped to the room left of their input.
        card(graphics, left + 8, rowsTop() - 4, right - 8, rowsBottom() + 2);
        for (Option option : options) {
            if (option.page != page || !option.shown || option.toggle || option.value == AcousticConfig.FONT_PRESET) continue;
            int room = option.list ? option.width : option.width - option.width * 2 / 5 - 8;
            Marquee.draw(graphics, font, text(option.key), option.x + 2, option.shownY + (option.list ? 2 : (ROW - 8) / 2), room,
                    AcousticPolicy.locked(option.value) ? DIM : INK, false);
        }
        if (maxScroll > 0) {
            int track = rowsBottom() - rowsTop(), thumb = Math.max(16, track * track / (track + maxScroll));
            int y = rowsTop() + Math.round((track - thumb) * (scroll / (float) maxScroll));
            graphics.fill(right - 11, rowsTop(), right - 10, rowsBottom(), TacticalStyle.HAIRLINE);
            graphics.fill(right - 12, y, right - 9, y + thumb, ACCENT);
        }
        Component message = !status.getString().isEmpty() ? status
                : options.stream().anyMatch(o -> !o.valid()) ? text("invalid")
                : options.stream().anyMatch(o -> o.page == page && AcousticPolicy.locked(o.value)) ? Component.literal(Lang.tr("서버 음향 설정 적용 중 · 서버에서 변경할 수 있습니다."))
                : null;
        if (message != null) Marquee.draw(graphics, font, message, left + 14, height - 47, body() - 28,
                options.stream().anyMatch(o -> !o.valid()) || !status.getString().isEmpty() ? 0xFFFF8866 : MUTED, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static Component text(String key) { return Component.translatable("gungang.options." + key); }
    private static Component presetLabel(Option option) {
        return text("fontPreset").copy().append(": ").append(text("fontPreset."+option.draft));
    }

    private static final class Option {
        final int page;
        final String key;
        final ForgeConfigSpec.ConfigValue<?> value;
        final Function<String, Object> parse;
        final boolean toggle;
        boolean list;
        String draft;
        int column, x, y, width, shownY;
        boolean shown;
        int height() { return list ? 13 + ROW : ROW; }
        Option(int page, String key, ForgeConfigSpec.ConfigValue<?> value, Function<String, Object> parse, boolean toggle) {
            this.page = page; this.key = key; this.value = value; this.parse = parse; this.toggle = toggle;
            this.draft = format(AcousticPolicy.get(value));
        }
        Option right() { column = 1; return this; }
        Option list() { list = true; return this; }
        boolean valid() {
            try { parse.apply(draft); return true; }
            catch (IllegalArgumentException invalid) { return false; }
        }
        @SuppressWarnings({"rawtypes", "unchecked"})
        void set(Object newValue) { ((ForgeConfigSpec.ConfigValue) value).set(newValue); }
        static String format(Object value) {
            return value instanceof List<?> list ? String.join(", ", list.stream().map(Object::toString).toList()) : value.toString();
        }
    }
}
