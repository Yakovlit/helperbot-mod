package com.helperbot.entity;

public enum HelperTask {
    IDLE("Ожидание"),
    FOLLOW("Следование за игроком"),
    CHUNKLOAD("Прогрузка фермы"),
    FIGHT("Бой с мобами"),
    MINE("Копка ресурсов"),
    BUILD("Строительство"),
    RAID_FARM("Ферма рейдов"),
    FISHING("Рыбалка"),
    CRAFT("Крафт из сундуков");

    private final String displayName;

    HelperTask(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public HelperTask next() {
        HelperTask[] values = values();
        return values[(this.ordinal() + 1) % values.length];
    }

    public static HelperTask fromString(String value) {
        if (value == null) {
            return IDLE;
        }
        try {
            return HelperTask.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            return IDLE;
        }
    }
}
