package ru.cloudseller;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import ru.cloudseller.command.SellerCommand;
import ru.cloudseller.config.Config;
import ru.cloudseller.economy.EconomyBridge;
import ru.cloudseller.gui.SellerMenu;
import ru.cloudseller.listener.MenuListener;
import ru.cloudseller.lot.LotRegistry;
import ru.cloudseller.pricing.PriceCalculator;
import ru.cloudseller.rotation.RotationManager;
import ru.cloudseller.towny.TownyBridge;
import ru.cloudseller.util.Text;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CloudSeller extends JavaPlugin {

    private final Map<UUID, Long> clickCooldowns = new ConcurrentHashMap<>();

    private Config settings;
    private EconomyBridge economy;
    private TownyBridge towny;
    private LotRegistry lotRegistry;
    private RotationManager rotation;
    private PriceCalculator prices;

    private BukkitTask rotationTask;
    private BukkitTask saveTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("lots.yml", false);

        settings = new Config(this);
        settings.reload();

        economy = new EconomyBridge(this);
        if (!economy.setup()) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        towny = new TownyBridge(this, economy);
        boolean requireTowny = settings.worldBankEnabled() && settings.requireTowny();
        if (!towny.setup(requireTowny)) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        lotRegistry = new LotRegistry(this);
        lotRegistry.load();
        if (lotRegistry.all().isEmpty()) {
            getLogger().severe("В lots.yml нет ни одного корректного лота. Плагин будет отключён.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        rotation = new RotationManager(this, settings, lotRegistry);
        rotation.load();
        if (rotation.checkAndRotate()) {
            getLogger().info("Сформирован новый ассортимент. Следующее обновление: "
                    + rotation.nextResetFormatted());
        }

        prices = new PriceCalculator(this);

        SellerCommand executor = new SellerCommand(this);
        PluginCommand command = getCommand("seller");
        if (command == null) {
            getLogger().severe("Команда seller не зарегистрирована в plugin.yml.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getServer().getPluginManager().registerEvents(new MenuListener(this), this);
        scheduleTasks();

        getLogger().info("CloudSeller включён. Лотов в файле: " + lotRegistry.all().size()
                + ", следующий сброс: " + rotation.nextResetFormatted() + ".");
    }

    @Override
    public void onDisable() {
        if (rotationTask != null) {
            rotationTask.cancel();
            rotationTask = null;
        }
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }
        if (rotation != null) {
            rotation.shutdown();
        }
        clickCooldowns.clear();
    }

    private void scheduleTasks() {
        rotationTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (rotation.checkAndRotate()) {
                refreshOpenMenus();
                if (settings.broadcastRotation()) {
                    broadcastRotation();
                }
            }
        }, 20L, 100L);

        long period = 20L * settings.saveIntervalSeconds();
        saveTask = Bukkit.getScheduler().runTaskTimer(this, () -> rotation.saveAsync(), period, period);
    }

    public void reloadAll() {
        settings.reload();

        if (!economy.setup()) {
            getLogger().warning("Не удалось переподключить экономику Vault.");
        }

        boolean requireTowny = settings.worldBankEnabled() && settings.requireTowny();
        if (!towny.setup(requireTowny)) {
            getLogger().severe("Towny больше не доступен, но world-bank.require-towny=true.");
        }

        lotRegistry.load();
        rotation.revalidate();
        rotation.checkAndRotate();
        refreshOpenMenus();
    }

    public void rotateNow() {
        rotation.rotateNow();
        refreshOpenMenus();
        if (settings.broadcastRotation()) {
            broadcastRotation();
        }
    }

    public void refreshOpenMenus() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof SellerMenu menu) {
                menu.refresh();
            }
        }
    }

    private void broadcastRotation() {
        String message = settings.message("rotation-broadcast", Map.of("next", rotation.nextResetFormatted()));
        for (Player player : Bukkit.getOnlinePlayers()) {
            for (String line : message.split("\\n", -1)) {
                player.sendMessage(Text.component(line));
            }
        }
    }

    public boolean isClickOnCooldown(Player player) {
        long cooldown = settings.clickCooldownMillis();
        if (cooldown <= 0L) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long last = clickCooldowns.get(player.getUniqueId());
        if (last != null && now - last < cooldown) {
            return true;
        }
        clickCooldowns.put(player.getUniqueId(), now);
        return false;
    }

    public void clearCooldown(UUID uuid) {
        clickCooldowns.remove(uuid);
    }

    public Config settings() {
        return settings;
    }

    public EconomyBridge economy() {
        return economy;
    }

    public TownyBridge towny() {
        return towny;
    }

    public LotRegistry lotRegistry() {
        return lotRegistry;
    }

    public RotationManager rotation() {
        return rotation;
    }

    public PriceCalculator prices() {
        return prices;
    }
}
