package id.selyux.core.arena;

import id.selyux.core.Feature;
import id.selyux.core.SelyuxCore;
import id.selyux.core.Util;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Arena: simpan snapshot blok suatu area lalu reset kapan saja (pengganti Gaia versi sederhana). */
public final class ArenaFeature extends Feature {
    private record Region(String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        int sx() { return x2 - x1 + 1; }
        int sy() { return y2 - y1 + 1; }
        int sz() { return z2 - z1 + 1; }
        long volume() { return (long) sx() * sy() * sz(); }
    }

    private final SelyuxCore pl;
    private File dir, metaFile;
    private YamlConfiguration meta = new YamlConfiguration();
    private final Map<UUID, Location[]> sel = new HashMap<>();
    private final Set<String> busy = new HashSet<>();
    private final Map<String, Long> next = new HashMap<>();
    private BukkitTask ticker;

    public ArenaFeature(SelyuxCore pl) {
        this.pl = pl;
    }

    @Override
    public void enable() {
        dir = new File(pl.getDataFolder(), "arenas");
        dir.mkdirs();
        metaFile = new File(pl.getDataFolder(), "arenas.yml");
        meta = YamlConfiguration.loadConfiguration(metaFile);
        ticker = Bukkit.getScheduler().runTaskTimer(pl, this::autoTick, 100L, 20L);
    }

    @Override
    public void disable() {
        if (ticker != null) ticker.cancel();
    }

    @Override
    public void reload() {
        meta = YamlConfiguration.loadConfiguration(metaFile);
    }

    private void saveMeta() {
        try {
            meta.save(metaFile);
        } catch (IOException ex) {
            pl.getLogger().warning("Gagal menyimpan arenas.yml: " + ex.getMessage());
        }
    }

    private Region region(String name) {
        ConfigurationSection s = meta.getConfigurationSection("arenas." + name);
        if (s == null) return null;
        return new Region(s.getString("world", "world"), s.getInt("x1"), s.getInt("y1"), s.getInt("z1"),
                s.getInt("x2"), s.getInt("y2"), s.getInt("z2"));
    }

    private File dataFile(String name) {
        return new File(dir, name + ".dat");
    }

    private List<String> names() {
        ConfigurationSection s = meta.getConfigurationSection("arenas");
        return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
    }

    // ---------- auto reset ----------

    private void autoTick() {
        long now = System.currentTimeMillis();
        for (String n : names()) {
            long interval = meta.getLong("arenas." + n + ".interval", 0);
            if (interval <= 0) continue;
            long due = next.computeIfAbsent(n, k -> now + interval * 1000L);
            if (now >= due && !busy.contains(n)) {
                next.put(n, now + interval * 1000L);
                restore(n, null);
            }
        }
    }

    // ---------- simpan snapshot ----------

    private void capture(String name, Region r, Player who) {
        World w = Bukkit.getWorld(r.world());
        if (w == null) return;
        busy.add(name);
        int total = (int) r.volume();
        short[] data = new short[total];
        List<String> palette = new ArrayList<>();
        Map<BlockData, Short> index = new HashMap<>();
        int per = Math.max(100, pl.getConfig().getInt("arena.blocks-per-tick", 5000));
        int syz = r.sy() * r.sz();
        new BukkitRunnable() {
            int i = 0;

            @Override
            public void run() {
                try {
                    for (int n = 0; n < per && i < total; n++, i++) {
                        int x = r.x1() + i / syz, rem = i % syz;
                        int y = r.y1() + rem / r.sz(), z = r.z1() + rem % r.sz();
                        BlockData bd = w.getBlockAt(x, y, z).getBlockData();
                        Short id = index.get(bd);
                        if (id == null) {
                            id = (short) palette.size();
                            palette.add(bd.getAsString());
                            index.put(bd, id);
                        }
                        data[i] = id;
                    }
                } catch (RuntimeException ex) {
                    busy.remove(name);
                    cancel();
                    msg(who, "&cGagal menyimpan: " + ex.getMessage());
                    return;
                }
                if (i < total) return;
                cancel();
                Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
                    try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                            new GZIPOutputStream(new FileOutputStream(dataFile(name)))))) {
                        out.writeInt(1);
                        out.writeInt(r.sx());
                        out.writeInt(r.sy());
                        out.writeInt(r.sz());
                        out.writeInt(palette.size());
                        for (String s : palette) out.writeUTF(s);
                        for (short s : data) out.writeShort(s);
                        Bukkit.getScheduler().runTask(pl, () -> {
                            busy.remove(name);
                            msg(who, "&aSnapshot arena &f" + name + "&a tersimpan (" + total + " blok).");
                        });
                    } catch (IOException ex) {
                        Bukkit.getScheduler().runTask(pl, () -> {
                            busy.remove(name);
                            msg(who, "&cGagal menulis file: " + ex.getMessage());
                        });
                    }
                });
            }
        }.runTaskTimer(pl, 1L, 1L);
    }

    // ---------- reset ----------

    private void restore(String name, CommandSender who) {
        Region r = region(name);
        World w = r == null ? null : Bukkit.getWorld(r.world());
        File f = dataFile(name);
        if (r == null || w == null || !f.exists()) {
            msg(who, "&cArena/snapshot/world tidak ditemukan.");
            return;
        }
        if (!busy.add(name)) {
            msg(who, "&eArena sedang diproses.");
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                    new GZIPInputStream(new FileInputStream(f))))) {
                in.readInt();
                int sx = in.readInt(), sy = in.readInt(), sz = in.readInt();
                int pn = in.readInt();
                String[] pal = new String[pn];
                for (int i = 0; i < pn; i++) pal[i] = in.readUTF();
                int total = sx * sy * sz;
                short[] data = new short[total];
                for (int i = 0; i < total; i++) data[i] = in.readShort();
                Bukkit.getScheduler().runTask(pl, () -> place(name, r, w, pal, data, who));
            } catch (IOException ex) {
                Bukkit.getScheduler().runTask(pl, () -> {
                    busy.remove(name);
                    msg(who, "&cGagal membaca snapshot: " + ex.getMessage());
                });
            }
        });
    }

    private void place(String name, Region r, World w, String[] pal, short[] data, CommandSender who) {
        BlockData[] blocks = new BlockData[pal.length];
        for (int i = 0; i < pal.length; i++) {
            try {
                blocks[i] = Bukkit.createBlockData(pal[i]);
            } catch (IllegalArgumentException ex) {
                blocks[i] = org.bukkit.Material.AIR.createBlockData();
            }
        }
        if (pl.getConfig().getBoolean("arena.clear-items", true)) {
            BoundingBox box = new BoundingBox(r.x1(), r.y1(), r.z1(), r.x2() + 1, r.y2() + 1, r.z2() + 1);
            w.getNearbyEntities(box, e -> e instanceof Item).forEach(org.bukkit.entity.Entity::remove);
        }
        int per = Math.max(100, pl.getConfig().getInt("arena.blocks-per-tick", 5000));
        int syz = r.sy() * r.sz();
        new BukkitRunnable() {
            int i = 0;

            @Override
            public void run() {
                try {
                    for (int n = 0; n < per && i < data.length; n++, i++) {
                        int x = r.x1() + i / syz, rem = i % syz;
                        int y = r.y1() + rem / r.sz(), z = r.z1() + rem % r.sz();
                        Block b = w.getBlockAt(x, y, z);
                        BlockData target = blocks[data[i]];
                        if (!b.getBlockData().equals(target)) b.setBlockData(target, false);
                    }
                } catch (RuntimeException ex) {
                    busy.remove(name);
                    cancel();
                    msg(who, "&cReset gagal: " + ex.getMessage());
                    return;
                }
                if (i >= data.length) {
                    busy.remove(name);
                    cancel();
                    msg(who, "&aArena &f" + name + "&a berhasil direset.");
                }
            }
        }.runTaskTimer(pl, 1L, 1L);
    }

    private void msg(CommandSender to, String m) {
        if (to != null) Util.send(to, m);
    }

    // ---------- command ----------

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sel.remove(e.getPlayer().getUniqueId());
    }

    private Location pick(Player p) {
        Block b = p.getTargetBlockExact(100);
        return (b != null ? b.getLocation() : p.getLocation().getBlock().getLocation());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            Util.send(sender, "&eGunakan: &f/arena <pos1|pos2|create|save|reset|delete|list|tp|auto>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("selyux.arena.admin");
        if (sub.equals("reset")) {
            if (!sender.hasPermission("selyux.arena.reset") && !admin) {
                Util.send(sender, "&cKamu tidak memiliki izin.");
                return true;
            }
            if (args.length < 2) return true;
            restore(args[1].toLowerCase(Locale.ROOT), sender);
            return true;
        }
        if (!Util.perm(sender, "selyux.arena.admin")) return true;
        if (sub.equals("list")) {
            Util.send(sender, "&7Arena: &f" + String.join(", ", names()));
            return true;
        }
        if (sub.equals("pos1") || sub.equals("pos2")) {
            if (!(sender instanceof Player p)) return true;
            Location[] s = sel.computeIfAbsent(p.getUniqueId(), k -> new Location[2]);
            Location l = pick(p);
            s[sub.equals("pos1") ? 0 : 1] = l;
            Util.send(p, "&a" + sub + " = &f" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ());
            return true;
        }
        if (args.length < 2) {
            Util.send(sender, "&cArgumen kurang.");
            return true;
        }
        String name = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create", "save" -> {
                if (!(sender instanceof Player p)) return true;
                Region r;
                if (sub.equals("save") && args.length == 2 && region(name) != null) {
                    r = region(name);
                } else {
                    Location[] s = sel.get(p.getUniqueId());
                    if (s == null || s[0] == null || s[1] == null || s[0].getWorld() != s[1].getWorld()) {
                        Util.send(p, "&cSet /arena pos1 dan /arena pos2 (satu world) dulu.");
                        return true;
                    }
                    r = new Region(s[0].getWorld().getName(),
                            Math.min(s[0].getBlockX(), s[1].getBlockX()), Math.min(s[0].getBlockY(), s[1].getBlockY()),
                            Math.min(s[0].getBlockZ(), s[1].getBlockZ()), Math.max(s[0].getBlockX(), s[1].getBlockX()),
                            Math.max(s[0].getBlockY(), s[1].getBlockY()), Math.max(s[0].getBlockZ(), s[1].getBlockZ()));
                }
                if (r.volume() > pl.getConfig().getLong("arena.max-volume", 2_000_000)) {
                    Util.send(p, "&cArea terlalu besar (maks " + pl.getConfig().getLong("arena.max-volume", 2_000_000) + " blok).");
                    return true;
                }
                if (busy.contains(name)) {
                    Util.send(p, "&eArena sedang diproses.");
                    return true;
                }
                String b = "arenas." + name;
                meta.set(b + ".world", r.world());
                meta.set(b + ".x1", r.x1());
                meta.set(b + ".y1", r.y1());
                meta.set(b + ".z1", r.z1());
                meta.set(b + ".x2", r.x2());
                meta.set(b + ".y2", r.y2());
                meta.set(b + ".z2", r.z2());
                saveMeta();
                Util.send(p, "&7Menyimpan " + r.volume() + " blok...");
                capture(name, r, p);
            }
            case "delete" -> {
                if (region(name) == null) {
                    Util.send(sender, "&cArena tidak ditemukan.");
                    return true;
                }
                meta.set("arenas." + name, null);
                saveMeta();
                dataFile(name).delete();
                next.remove(name);
                Util.send(sender, "&aArena dihapus.");
            }
            case "tp" -> {
                Region r = region(name);
                World w = r == null ? null : Bukkit.getWorld(r.world());
                if (sender instanceof Player p && w != null)
                    p.teleport(new Location(w, (r.x1() + r.x2()) / 2.0 + 0.5, r.y2() + 1, (r.z1() + r.z2()) / 2.0 + 0.5));
            }
            case "auto" -> {
                if (region(name) == null || args.length < 3) {
                    Util.send(sender, "&cGunakan: /arena auto <nama> <detik|off>");
                    return true;
                }
                long sec = 0;
                if (!args[2].equalsIgnoreCase("off")) {
                    try {
                        sec = Math.max(10, Long.parseLong(args[2]));
                    } catch (NumberFormatException ex) {
                        Util.send(sender, "&cAngka tidak valid.");
                        return true;
                    }
                }
                meta.set("arenas." + name + ".interval", sec);
                saveMeta();
                next.remove(name);
                Util.send(sender, sec == 0 ? "&aAuto-reset dimatikan." : "&aAuto-reset tiap " + sec + " detik.");
            }
            default -> Util.send(sender, "&cSub-perintah tidak dikenal.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (!s.hasPermission("selyux.arena.admin")) return List.of();
        if (args.length == 1)
            return Util.filter(List.of("pos1", "pos2", "create", "save", "reset", "delete", "list", "tp", "auto"), args[0]);
        if (args.length == 2 && !List.of("pos1", "pos2", "create", "list").contains(args[0].toLowerCase()))
            return Util.filter(names(), args[1]);
        return List.of();
    }
}
