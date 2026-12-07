package id.selyux.core;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Pembungkus Vault. Aman dipanggil walau Vault tidak terpasang. */
public final class Eco {
    private Eco() {
    }

    private static Economy get() {
        RegisteredServiceProvider<Economy> r = Bukkit.getServicesManager().getRegistration(Economy.class);
        return r == null ? null : r.getProvider();
    }

    public static boolean available() {
        try {
            return get() != null;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean has(OfflinePlayer p, double amount) {
        try {
            Economy e = get();
            return e != null && e.has(p, amount);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean withdraw(OfflinePlayer p, double amount) {
        try {
            Economy e = get();
            return e != null && e.withdrawPlayer(p, amount).transactionSuccess();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean deposit(OfflinePlayer p, double amount) {
        try {
            Economy e = get();
            return e != null && e.depositPlayer(p, amount).transactionSuccess();
        } catch (Throwable t) {
            return false;
        }
    }

    public static String format(double amount) {
        try {
            Economy e = get();
            if (e != null) return e.format(amount);
        } catch (Throwable ignored) {
        }
        return String.format("%,.2f", amount);
    }
}
