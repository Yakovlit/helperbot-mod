package com.helperbot.skin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class HelperSkinRegistry {
    public static final String DEFAULT_ID = "default";
    public static final SkinEntry DEFAULT_ENTRY = new SkinEntry(
            DEFAULT_ID,
            "Стив",
            Identifier.ofVanilla("textures/entity/player/wide/steve.png"),
            false
    );

    private static volatile boolean loaded = false;
    private static List<SkinEntry> entries = List.of();
    private static Map<String, SkinEntry> byId = Map.of();
    private static Map<String, SkinEntry> byExactName = Map.of();
    private static Map<String, SkinEntry> byLooseName = Map.of();

    private HelperSkinRegistry() {
    }

    public static void init() {
        ensureLoaded();
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        synchronized (HelperSkinRegistry.class) {
            if (loaded) {
                return;
            }
            loadInternal();
            loaded = true;
        }
    }

private static void loadInternal() {
    List<SkinEntry> list = new ArrayList<>();
    Map<String, SkinEntry> idMap = new LinkedHashMap<>();
    Map<String, SkinEntry> exactMap = new LinkedHashMap<>();
    Map<String, SkinEntry> looseMap = new LinkedHashMap<>();

    try (InputStream in = HelperSkinRegistry.class.getResourceAsStream("/assets/helperbot/skins.json")) {
        if (in != null) {
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                JsonElement root = JsonParser.parseReader(reader);
                if (root != null && root.isJsonArray()) {
                    JsonArray arr = root.getAsJsonArray();
                    for (JsonElement elem : arr) {
                        if (!elem.isJsonObject()) {
                            continue;
                        }
                        JsonObject obj = elem.getAsJsonObject();
                        if (!obj.has("id") || !obj.has("name") || !obj.has("texture")) {
                            continue;
                        }
                        String id = obj.get("id").getAsString().trim();
                        String name = Normalizer.normalize(obj.get("name").getAsString().trim(), Normalizer.Form.NFC);
                        Identifier texture = Identifier.tryParse(obj.get("texture").getAsString().trim());
                        boolean slim = obj.has("slim") && obj.get("slim").getAsBoolean();

                        if (id.isEmpty() || name.isEmpty() || texture == null || DEFAULT_ID.equalsIgnoreCase(id)) {
                            continue;
                        }
                        SkinEntry entry = new SkinEntry(id, name, texture, slim);
                        list.add(entry);
                        idMap.put(normalizeExact(id), entry);
                        exactMap.putIfAbsent(normalizeExact(name), entry);
                        looseMap.putIfAbsent(normalizeLoose(name), entry);
                    }
                }
            }
        }
    } catch (Exception e) {
        System.err.println("[HelperBot] Failed to load skins.json: " + e.getMessage());
    }

    entries = Collections.unmodifiableList(list);
    byId = Collections.unmodifiableMap(idMap);
    byExactName = Collections.unmodifiableMap(exactMap);
    byLooseName = Collections.unmodifiableMap(looseMap);
    System.out.println("[HelperBot] Loaded " + entries.size() + " custom character skins.");
}

    public static List<SkinEntry> getAll() {
        ensureLoaded();
        return entries;
    }

    @Nullable
    public static SkinEntry getById(@Nullable String id) {
        ensureLoaded();
        if (id == null || id.isBlank() || DEFAULT_ID.equalsIgnoreCase(id.trim())) {
            return null;
        }
        return byId.get(normalizeExact(id));
    }

    @Nullable
    public static SkinEntry findByName(@Nullable String name) {
        ensureLoaded();
        if (name == null || name.isBlank()) {
            return null;
        }
        SkinEntry exact = byExactName.get(normalizeExact(name));
        if (exact != null) {
            return exact;
        }
        return byLooseName.get(normalizeLoose(name));
    }

    public static SkinEntry resolveForSpawn(String helperName, @Nullable String explicitSkinId, @Nullable Boolean explicitSlim) {
        ensureLoaded();
        SkinEntry base = null;

        if (explicitSkinId != null && !explicitSkinId.isBlank()) {
            String trimmed = explicitSkinId.trim();
            if (DEFAULT_ID.equalsIgnoreCase(trimmed) || "steve".equalsIgnoreCase(trimmed) || "стив".equalsIgnoreCase(trimmed)) {
                base = DEFAULT_ENTRY;
            } else if ("auto".equalsIgnoreCase(trimmed) || "авто".equalsIgnoreCase(trimmed)) {
                base = findByName(helperName);
            } else {
                base = getById(trimmed);
                if (base == null) {
                    base = findByName(trimmed);
                }
            }
        } else {
            base = findByName(helperName);
        }

        if (base == null) {
            base = DEFAULT_ENTRY;
        }
        boolean slim = explicitSlim != null ? explicitSlim : base.slim();
        return new SkinEntry(base.id(), base.name(), base.texture(), slim);
    }

    public static String normalizeExact(String value) {
        return Normalizer.normalize(value.trim(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    public static String normalizeLoose(String value) {
        return normalizeExact(value)
                .replace('ё', 'е')
                .replace(" ", "")
                .replace("_", "")
                .replace("-", "");
    }

    public record SkinEntry(String id, String name, Identifier texture, boolean slim) {
    }
}
