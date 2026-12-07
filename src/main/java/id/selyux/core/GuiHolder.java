package id.selyux.core;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.function.Consumer;

/** Holder untuk semua GUI buatan plugin ini (klik otomatis dibatalkan). */
public final class GuiHolder implements InventoryHolder {
    public final String type;
    public Consumer<InventoryClickEvent> click;
    private final Inventory inv;

    public GuiHolder(String type, int size, Component title) {
        this.type = type;
        this.inv = Bukkit.createInventory(this, size, title);
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }
}
