package id.selyux.core;

import id.selyux.core.arena.ArenaFeature;
import id.selyux.core.chat.ChatFeature;
import id.selyux.core.sit.SitFeature;
import id.selyux.core.tools.ToolsFeature;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SelyuxCore extends JavaPlugin implements CommandExecutor, TabCompleter {
    private static SelyuxCore instance;
    private final Map<String, Feature> features = new LinkedHashMap<>();

    public static SelyuxCore get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        for (String r : List.of("worth.yml")) {
            if (!new File(getDataFolder(), r).exists()) saveResource(r, false);
        }
        getServer().getPluginManager().registerEvents(new GuiListener(), this);

        add("sit", new SitFeature(this), "sit", "lay", "crawl");
        add("tools", new ToolsFeature(this), "tools");
        add("chat", new ChatFeature(this));
        add("arena", new ArenaFeature(this), "arena");

        PluginCommand main = getCommand("selyuxcore");
        if (main != null) {
            main.setExecutor(this);
            main.setTabCompleter(this);
        }
        getLogger().info("SelyuxSMPCore aktif: " + String.join(", ", features.keySet()));
    }

    @Override
    public void onDisable() {
        List<Feature> list = new ArrayList<>(features.values());
        java.util.Collections.reverse(list);
        for (Feature f : list) {
            try {
                f.disable();
            } catch (Exception ex) {
                getLogger().warning("Gagal mematikan modul: " + ex.getMessage());
            }
        }
        features.clear();
    }

    private void add(String key, Feature f, String... commands) {
        if (!getConfig().getBoolean("modules." + key, true)) return;
        try {
            f.enable();
        } catch (Exception ex) {
            getLogger().severe("Modul " + key + " gagal aktif: " + ex.getMessage());
            ex.printStackTrace();
            return;
        }
        features.put(key, f);
        getServer().getPluginManager().registerEvents(f, this);
        for (String c : commands) {
            PluginCommand pc = getCommand(c);
            if (pc != null) {
                pc.setExecutor(f);
                pc.setTabCompleter(f);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "info" : args[0].toLowerCase();
        switch (sub) {
            case "reload" -> {
                if (!Util.perm(sender, "selyux.admin")) return true;
                reloadConfig();
                features.values().forEach(Feature::reload);
                Util.send(sender, "&aKonfigurasi dimuat ulang.");
            }
            case "view" -> {
                if (!(sender instanceof Player p) || args.length < 2) return true;
                if (!Util.perm(sender, "selyux.chat.view")) return true;
                if (features.get("chat") instanceof ChatFeature chat) chat.open(p, args[1]);
            }
            default -> Util.send(sender, "&7SelyuxSMPCore v" + getPluginMeta().getVersion()
                    + " &8| &7Modul: &f" + String.join(", ", features.keySet()));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (args.length == 1 && s.hasPermission("selyux.admin")) return Util.filter(List.of("reload", "info"), args[0]);
        return List.of();
    }
}
