package ru.cloudseller.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;
import ru.cloudseller.CloudSeller;

import java.util.Locale;

public final class EconomyBridge {

    private final CloudSeller plugin;
    private Economy economy;

    public EconomyBridge(CloudSeller plugin) {
        this.plugin = plugin;
    }

    public boolean setup() {
        RegisteredServiceProvider<Economy> registration =
                plugin.getServer().getServicesManager().getRegistration(Economy.class);
        if (registration == null) {
            plugin.getLogger().severe("Vault economy service не найден. Установите VaultUnlocked и экономический плагин (EssentialsX).");
            return false;
        }
        Economy provider = registration.getProvider();
        if (provider == null || !provider.isEnabled()) {
            plugin.getLogger().severe("Экономический провайдер Vault не активен.");
            return false;
        }
        this.economy = provider;
        plugin.getLogger().info("Экономика: " + provider.getName() + " (Vault API).");
        return true;
    }

    public boolean isReady() {
        return economy != null && economy.isEnabled();
    }

    public double balance(OfflinePlayer player) {
        if (!isReady()) {
            return 0.0;
        }
        return economy.getBalance(player);
    }

    public boolean deposit(OfflinePlayer player, double amount) {
        if (amount <= 0.0) {
            return true;
        }
        if (!isReady()) {
            return false;
        }
        EconomyResponse response = economy.depositPlayer(player, amount);
        return response != null && response.transactionSuccess();
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        if (amount <= 0.0) {
            return true;
        }
        if (!isReady()) {
            return false;
        }
        EconomyResponse response = economy.withdrawPlayer(player, amount);
        return response != null && response.transactionSuccess();
    }

    public String format(double amount) {
        if (isReady()) {
            try {
                return economy.format(amount);
            } catch (RuntimeException ignored) {
                // Fall through to a plain fallback.
            }
        }
        return String.format(Locale.ROOT, "%.2f", amount);
    }
}
