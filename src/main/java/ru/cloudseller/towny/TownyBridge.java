package ru.cloudseller.towny;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.TownyEconomyHandler;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownyWorld;
import com.palmergames.bukkit.towny.object.economy.Account;
import com.palmergames.bukkit.towny.object.economy.TownyServerAccount;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import ru.cloudseller.CloudSeller;
import ru.cloudseller.economy.EconomyBridge;
import ru.cloudseller.pricing.SaleQuote;

public final class TownyBridge {

    public enum PaymentResult {
        SUCCESS,
        BANK_EMPTY,
        ERROR,
        NO_TOWNY
    }

    private final CloudSeller plugin;
    private final EconomyBridge economy;
    private boolean available;
    private boolean closedEconomy;

    public TownyBridge(CloudSeller plugin, EconomyBridge economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    public boolean setup(boolean required) {
        Plugin townyPlugin = Bukkit.getPluginManager().getPlugin("Towny");
        if (townyPlugin == null || !townyPlugin.isEnabled()) {
            available = false;
            if (required) {
                plugin.getLogger().severe("Towny не найден, но world-bank.require-towny=true. Плагин будет отключён.");
            } else {
                plugin.getLogger().warning("Towny не найден. Мировой банк и налог города недоступны.");
            }
            return !required;
        }

        try {
            if (!TownyEconomyHandler.isActive()) {
                available = false;
                if (required) {
                    plugin.getLogger().severe("Экономика Towny не активна. Проверьте, что Towny использует Vault/VaultUnlocked и EssentialsX.");
                } else {
                    plugin.getLogger().warning("Экономика Towny не активна. Мировой банк и налог города недоступны.");
                }
                return !required;
            }

            available = true;
            closedEconomy = TownySettings.isEcoClosedEconomyEnabled();
            String actualAccount = TownyServerAccount.ACCOUNT.getName();
            double balance = TownyServerAccount.ACCOUNT.getHoldingBalance();

            if (!actualAccount.equalsIgnoreCase(plugin.settings().serverAccountName())) {
                plugin.getLogger().warning("Имя счёта мирового банка Towny: '" + actualAccount
                        + "', в config.yml указано '" + plugin.settings().serverAccountName()
                        + "'. Используется фактический счёт Towny.");
            }

            plugin.getLogger().info("Мировой банк Towny: " + actualAccount
                    + ", баланс: " + economy.format(balance)
                    + ", closed-economy: " + closedEconomy + ".");
            return true;
        } catch (Throwable throwable) {
            available = false;
            plugin.getLogger().severe("Не удалось инициализировать Towny API: " + throwable.getMessage());
            if (plugin.settings().debug()) {
                throwable.printStackTrace();
            }
            return !required;
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isClosedEconomy() {
        return closedEconomy;
    }

    public double serverBalance() {
        if (!available) {
            return 0.0;
        }
        try {
            return TownyServerAccount.ACCOUNT.getHoldingBalance();
        } catch (Throwable throwable) {
            plugin.getLogger().warning("Не удалось получить баланс мирового банка: " + throwable.getMessage());
            return 0.0;
        }
    }

    public String serverAccountName() {
        if (!available) {
            return plugin.settings().serverAccountName();
        }
        try {
            return TownyServerAccount.ACCOUNT.getName();
        } catch (Throwable throwable) {
            return plugin.settings().serverAccountName();
        }
    }

    public boolean canPayFromServer(double amount) {
        return available && serverBalance() + 0.0000001 >= amount;
    }

    public boolean isCitizen(Player player) {
        if (!available) {
            return false;
        }
        Resident resident = TownyAPI.getInstance().getResident(player);
        return resident != null && resident.getTownOrNull() != null;
    }

    public String townName(Player player) {
        if (!available) {
            return "";
        }
        Resident resident = TownyAPI.getInstance().getResident(player);
        if (resident == null || resident.getTownOrNull() == null) {
            return "";
        }
        return resident.getTownOrNull().getName();
    }

    /**
     * Pays the player from the Towny server account and deposits the tax into the town bank.
     * <p>
     * With Towny closed economy enabled, Towny itself pulls town deposits from the server
     * account. Therefore only the net amount is withdrawn explicitly; the tax is pulled by
     * {@link Account#deposit(double, String)} on the town account. With closed economy disabled,
     * the full gross amount is withdrawn and the tax is simply added to the town account.
     */
    public PaymentResult pay(Player player, SaleQuote quote) {
        if (!available) {
            return PaymentResult.NO_TOWNY;
        }

        Resident resident = TownyAPI.getInstance().getResident(player);
        if (resident == null) {
            return PaymentResult.ERROR;
        }
        Account playerAccount = resident.getAccount();
        if (playerAccount == null) {
            return PaymentResult.ERROR;
        }

        double gross = quote.gross();
        double net = quote.net();
        double tax = quote.tax();
        if (gross <= 0.0) {
            return PaymentResult.SUCCESS;
        }

        Town town = resident.getTownOrNull();
        if (tax > 0.0 && town == null) {
            return PaymentResult.ERROR;
        }

        TownyWorld world = TownyAPI.getInstance().getTownyWorld(player.getWorld());
        if (world == null) {
            world = TownyServerAccount.ACCOUNT.getWorld();
        }

        if (!canPayFromServer(gross)) {
            return PaymentResult.BANK_EMPTY;
        }

        double fromServer = closedEconomy ? net : gross;
        if (fromServer > 0.0 && !TownyServerAccount.subtractFromServer(playerAccount, fromServer, world)) {
            return PaymentResult.BANK_EMPTY;
        }

        if (!economy.deposit(player, net)) {
            if (fromServer > 0.0) {
                TownyServerAccount.addToServer(playerAccount, fromServer, world);
            }
            return PaymentResult.ERROR;
        }

        if (tax > 0.0 && town != null) {
            if (!town.getAccount().deposit(tax, "CloudSeller tax")) {
                plugin.getLogger().warning("Не удалось перевести налог CloudSeller в казну города "
                        + town.getName() + ": " + economy.format(tax));
                if (!closedEconomy) {
                    TownyServerAccount.addToServer(playerAccount, tax, world);
                }
            }
        }

        return PaymentResult.SUCCESS;
    }
}
