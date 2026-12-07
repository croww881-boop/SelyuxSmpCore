package id.selyux.core;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;

import java.util.List;

/** Dasar semua modul SelyuxSMPCore. */
public abstract class Feature implements Listener, CommandExecutor, TabCompleter {
    public abstract void enable();

    public void disable() {
    }

    public void reload() {
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
