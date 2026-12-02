package ru.cloudseller.rotation;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.cloudseller.CloudSeller;
import ru.cloudseller.config.Config;
import ru.cloudseller.gui.MenuLayout;
import ru.cloudseller.lot.LotCategory;
import ru.cloudseller.lot.LotDefinition;
import ru.cloudseller.lot.LotRegistry;
import ru.cloudseller.util.TimeUtil;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RotationManager {

    private final CloudSeller plugin;
    private final Config config;
    private final LotRegistry registry;
    private final File file;
    private final Path tempFile;

    private final Map<String, Integer> sold = new HashMap<>();
    private final Map<LotCategory, List<LotDefinition>> current = new EnumMap<>(LotCategory.class);
    private final AtomicBoolean saving = new AtomicBoolean(false);

    private long windowStart;
    private long nextReset;
    private int hotSold;
    private boolean dirty;

    public RotationManager(CloudSeller plugin, Config config, LotRegistry registry) {
        this.plugin = plugin;
        this.config = config;
        this.registry = registry;
        this.file = new File(plugin.getDataFolder(), "rotation.yml");
        this.tempFile = new File(plugin.getDataFolder(), "rotation.yml.tmp").toPath();
        for (LotCategory category : LotCategory.values()) {
            current.put(category, new ArrayList<>());
        }
    }

    public synchronized void load() {
        if (!file.exists()) {
            rotateTo(TimeUtil.currentWindowStart(config.zone(), config.resetHour(), config.intervalHours()));
            return;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        windowStart = yaml.getLong("window-start", 0L);
        nextReset = yaml.getLong("next-reset", 0L);
        hotSold = Math.max(0, yaml.getInt("hot-sold", 0));

        sold.clear();
        ConfigurationSection soldSection = yaml.getConfigurationSection("sold");
        if (soldSection != null) {
            for (String key : soldSection.getKeys(false)) {
                sold.put(key, Math.max(0, soldSection.getInt(key, 0)));
            }
        }

        boolean valid = windowStart > 0L;
        for (LotCategory category : LotCategory.values()) {
            List<String> ids = yaml.getStringList("selected." + category.key());
            List<LotDefinition> definitions = new ArrayList<>(ids.size());
            for (String id : ids) {
                LotDefinition definition = registry.byId(id);
                if (definition == null || definition.category() != category) {
                    valid = false;
                    break;
                }
                definitions.add(definition);
            }
            int expected = Math.min(config.amountFor(category), registry.count(category));
            if (definitions.size() != expected) {
                valid = false;
            }
            current.put(category, definitions);
        }

        if (!valid) {
            rotateTo(TimeUtil.currentWindowStart(config.zone(), config.resetHour(), config.intervalHours()));
            return;
        }

        long expectedStart = TimeUtil.currentWindowStart(config.zone(), config.resetHour(), config.intervalHours());
        if (windowStart != expectedStart) {
            rotateTo(expectedStart);
            return;
        }

        long expectedNext = windowStart + intervalMillis();
        if (nextReset != expectedNext) {
            nextReset = expectedNext;
            dirty = true;
        }

        sold.keySet().removeIf(id -> current.values().stream().noneMatch(list ->
                list.stream().anyMatch(definition -> definition.id().equals(id))));
        dirty = false;
    }

    /**
     * Checks the wall clock and rotates the assortment if the 12-hour window has changed.
     *
     * @return true when a new rotation was generated
     */
    public synchronized boolean checkAndRotate() {
        if (registry.all().isEmpty()) {
            return false;
        }
        long expectedStart = TimeUtil.currentWindowStart(config.zone(), config.resetHour(), config.intervalHours());
        boolean empty = current.values().stream().anyMatch(List::isEmpty);
        if (empty || windowStart != expectedStart || nextReset <= System.currentTimeMillis()) {
            rotateTo(expectedStart);
            return true;
        }
        return false;
    }

    public synchronized void rotateNow() {
        rotateTo(TimeUtil.currentWindowStart(config.zone(), config.resetHour(), config.intervalHours()));
    }

    private void rotateTo(long start) {
        windowStart = start;
        nextReset = start + intervalMillis();
        hotSold = 0;
        sold.clear();
        for (LotCategory category : LotCategory.values()) {
            current.put(category, pick(category));
        }
        dirty = true;
    }

    private List<LotDefinition> pick(LotCategory category) {
        List<LotDefinition> pool = new ArrayList<>(registry.byCategory(category));
        Collections.shuffle(pool, ThreadLocalRandom.current());
        int amount = Math.min(config.amountFor(category), pool.size());
        return new ArrayList<>(pool.subList(0, amount));
    }

    /**
     * Replaces stored LotDefinition objects with fresh ones after /seller reload.
     * If a selected lot disappeared from lots.yml, a new rotation is generated.
     */
    public synchronized void revalidate() {
        boolean changed = false;
        Map<LotCategory, List<LotDefinition>> remapped = new EnumMap<>(LotCategory.class);
        for (LotCategory category : LotCategory.values()) {
            List<LotDefinition> fresh = new ArrayList<>();
            for (LotDefinition old : current.get(category)) {
                LotDefinition definition = registry.byId(old.id());
                if (definition == null || definition.category() != category) {
                    changed = true;
                    break;
                }
                fresh.add(definition);
            }
            if (changed) {
                break;
            }
            remapped.put(category, fresh);
        }

        if (changed) {
            rotateTo(TimeUtil.currentWindowStart(config.zone(), config.resetHour(), config.intervalHours()));
            return;
        }

        current.putAll(remapped);
        dirty = true;
    }

    public synchronized LotDefinition lotAtSlot(int slot) {
        for (LotCategory category : LotCategory.values()) {
            int[] slots = MenuLayout.slots(category);
            for (int index = 0; index < slots.length; index++) {
                if (slots[index] == slot) {
                    List<LotDefinition> definitions = current.get(category);
                    return index < definitions.size() ? definitions.get(index) : null;
                }
            }
        }
        return null;
    }

    public synchronized List<LotDefinition> current(LotCategory category) {
        return Collections.unmodifiableList(current.get(category));
    }

    public synchronized void recordSale(LotDefinition lot, int quantity) {
        if (quantity <= 0) {
            return;
        }
        if (lot.hot()) {
            hotSold += quantity;
        } else {
            sold.merge(lot.id(), quantity, Integer::sum);
        }
        dirty = true;
    }

    public synchronized int sold(LotDefinition lot) {
        return sold.getOrDefault(lot.id(), 0);
    }

    public synchronized int hotSold() {
        return hotSold;
    }

    public synchronized int hotRemaining() {
        return Math.max(0, config.hotLimit() - hotSold);
    }

    public int hotLimit() {
        return config.hotLimit();
    }

    public synchronized long windowStart() {
        return windowStart;
    }

    public synchronized long nextReset() {
        return nextReset;
    }

    public String nextResetFormatted() {
        return TimeUtil.formatDateTime(nextReset(), config.zone());
    }

    public String countdown() {
        return TimeUtil.formatCountdown(nextReset() - System.currentTimeMillis());
    }

    public synchronized boolean isDirty() {
        return dirty;
    }

    public synchronized void markDirty() {
        dirty = true;
    }

    private long intervalMillis() {
        return config.intervalHours() * 3_600_000L;
    }

    public void saveAsync() {
        if (!plugin.isEnabled()) {
            saveNow();
            return;
        }
        if (!saving.compareAndSet(false, true)) {
            return;
        }

        String data;
        synchronized (this) {
            if (!dirty) {
                saving.set(false);
                return;
            }
            data = serialize();
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                write(data);
            } catch (IOException exception) {
                synchronized (this) {
                    dirty = true;
                }
                plugin.getLogger().warning("Не удалось сохранить rotation.yml: " + exception.getMessage());
            } finally {
                saving.set(false);
            }
        });
    }

    public synchronized void saveNow() {
        if (!dirty && file.exists()) {
            return;
        }
        try {
            write(serialize());
        } catch (IOException exception) {
            plugin.getLogger().severe("Не удалось сохранить rotation.yml: " + exception.getMessage());
        }
    }

    private String serialize() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("window-start", windowStart);
        yaml.set("next-reset", nextReset);
        yaml.set("hot-sold", hotSold);
        for (LotCategory category : LotCategory.values()) {
            List<String> ids = new ArrayList<>();
            for (LotDefinition definition : current.get(category)) {
                ids.add(definition.id());
            }
            yaml.set("selected." + category.key(), ids);
        }
        for (Map.Entry<String, Integer> entry : sold.entrySet()) {
            yaml.set("sold." + entry.getKey(), entry.getValue());
        }
        dirty = false;
        return yaml.saveToString();
    }

    private void write(String data) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) {
            Files.createDirectories(parent.toPath());
        }
        Files.writeString(tempFile, data, StandardCharsets.UTF_8);
        try {
            Files.move(tempFile, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailure) {
            Files.move(tempFile, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
