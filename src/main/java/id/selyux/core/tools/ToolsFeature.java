package id.selyux.core.tools;

import id.selyux.core.Eco;
import id.selyux.core.Feature;
import id.selyux.core.SelyuxCore;
import id.selyux.core.Util;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pickaxe multibreak + Sellaxe dengan masa berlaku (pengganti n4tools). */
public final class ToolsFeature extends Feature {
    private record Data(String type, double value, long expire) {
    }

    private final SelyuxCore pl;
    private NamespacedKey kType, kVal, kExp;
    private final Map<Material, Double> worth = new HashMap<>();
    private final Set<UUID> breaking = new HashSet<>();
    private final Set<UUID> busy = new HashSet<>();
    private BukkitTask ticker;

    public ToolsFeature(SelyuxCore pl) {
        this.pl = pl;
    }

    @Override
    public void enable() {
        kType = new NamespacedKey(pl, "tool_type");
        kVal = new NamespacedKey(pl, "tool_value");
        kExp = new NamespacedKey(pl, "tool_expire");
        loadWorth();
        ticker = Bukkit.getScheduler().runTaskTimer(pl, this::refreshAll, 200L, 600L);
    }

    @Override
    public void disable() {
        if (ticker != null) ticker.cancel();
    }

    @Override
    public void reload() {
        loadWorth();
    }

    private void loadWorth() {
        worth.clear();
        walk(YamlConfiguration.loadConfiguration(new File(pl.getDataFolder(), "worth.yml")));
        pl.getLogger().info("Tools: " + worth.size() + " harga item dimuat.");
    }

    private void walk(ConfigurationSection s) {
        for (String k : s.getKeys(false)) {
            ConfigurationSection sub = s.getConfigurationSection(k);
            if (sub != null) {
                walk(sub);
                continue;
            }
            Material m = Material.matchMaterial(k);
            double v = s.getDouble(k, 0);
            if (m != null && v > 0) worth.put(m, v);
        }
    }

    // ---------- data item ----------

    private Data read(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        PersistentDataContainer c = it.getItemMeta().getPersistentDataContainer();
        String t = c.get(kType, PersistentDataType.STRING);
        if (t == null) return null;
        Double v = c.get(kVal, PersistentDataType.DOUBLE);
        Long ex = c.get(kExp, PersistentDataType.LONG);
        return new Data(t, v == null ? 1 : v, ex == null ? 0 : ex);
    }

    private boolean expired(Data d) {
        return d.expire() > 0 && System.currentTimeMillis() >= d.expire();
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private List<Component> loreFor(String type, double value, long expire) {
        ConfigurationSection c = pl.getConfig().getConfigurationSection("tools." + type);
        int size = (int) value;
        String time = expire <= 0 ? "∞" : Util.formatDuration(expire - System.currentTimeMillis());
        List<Component> lore = new ArrayList<>();
        if (c == null) return lore;
        for (String l : c.getStringList("lore")) lore.add(Util.item(replace(l, size, value, time)));
        return lore;
    }

    private String replace(String s, int size, double value, String time) {
        return s.replace("{size}", size + "x" + size + "x" + size)
                .replace("{blocks}", String.valueOf(size * size * size))
                .replace("{multiplier}", fmt(value))
                .replace("{time}", time);
    }

    private ItemStack make(String type, double value, long expire) {
        ConfigurationSection c = pl.getConfig().getConfigurationSection("tools." + type);
        Material m = Material.matchMaterial(c == null ? "" : c.getString("material", ""));
        if (m == null) m = type.equals("pickaxe") ? Material.NETHERITE_PICKAXE : Material.NETHERITE_AXE;
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        int size = (int) value;
        String time = expire <= 0 ? "∞" : Util.formatDuration(expire - System.currentTimeMillis());
        if (c != null) meta.displayName(Util.item(replace(c.getString("name", "&f" + type), size, value, time)));
        meta.lore(loreFor(type, value, expire));
        meta.setUnbreakable(true);
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(kType, PersistentDataType.STRING, type);
        pdc.set(kVal, PersistentDataType.DOUBLE, value);
        pdc.set(kExp, PersistentDataType.LONG, expire);
        it.setItemMeta(meta);
        if (c != null) {
            for (String e : c.getStringList("enchants")) {
                String[] a = e.split(":");
                Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(a[0].toLowerCase(Locale.ROOT)));
                if (en == null) continue;
                int lvl = 1;
                try {
                    if (a.length > 1) lvl = Integer.parseInt(a[1]);
                } catch (NumberFormatException ignored) {
                }
                it.addUnsafeEnchantment(en, lvl);
            }
        }
        return it;
    }

    /** Hapus tool kedaluwarsa & perbarui sisa waktu di lore. */
    private void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerInventory inv = p.getInventory();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                Data d = read(it);
                if (d == null) continue;
                if (expired(d)) {
                    inv.setItem(i, null);
                    Util.send(p, "&cTool sudah kedaluwarsa dan hancur.");
                    continue;
                }
                List<Component> fresh = loreFor(d.type(), d.value(), d.expire());
                ItemMeta meta = it.getItemMeta();
                if (!fresh.equals(meta.lore())) {
                    meta.lore(fresh);
                    it.setItemMeta(meta);
                }
            }
        }
    }

    // ---------- pickaxe ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (breaking.contains(id) || busy.contains(id)) return;
        Data d = read(p.getInventory().getItemInMainHand());
        if (d == null || !d.type().equals("pickaxe")) return;
        if (expired(d)) {
            p.getInventory().setItemInMainHand(null);
            Util.send(p, "&cTool sudah kedaluwarsa dan hancur.");
            return;
        }
        int size = Math.max(1, Math.min(pl.getConfig().getInt("tools.max-size", 16), (int) d.value()));
        Set<Material> disabled = EnumSet.noneOf(Material.class);
        for (String s : pl.getConfig().getStringList("tools.pickaxe.disabled-blocks")) {
            Material m = Material.matchMaterial(s);
            if (m != null) disabled.add(m);
        }
        List<Block> targets = cube(e.getBlock(), size, disabled);
        if (targets.isEmpty()) return;
        busy.add(id);
        int per = Math.max(1, pl.getConfig().getInt("tools.blocks-per-tick", 50));
        Block center = e.getBlock();
        new BukkitRunnable() {
            int i = 0;

            @Override
            public void run() {
                Data cur = p.isOnline() ? read(p.getInventory().getItemInMainHand()) : null;
                if (cur == null || !cur.type().equals("pickaxe")) {
                    busy.remove(id);
                    cancel();
                    return;
                }
                for (int n = 0; n < per && i < targets.size(); n++, i++) {
                    Block b = targets.get(i);
                    if (b.getType().isAir()) continue;
                    breaking.add(id);
                    try {
                        p.breakBlock(b);
                    } finally {
                        breaking.remove(id);
                    }
                }
                if (i >= targets.size()) {
                    busy.remove(id);
                    cancel();
                    center.getWorld().spawnParticle(Particle.FALLING_DUST, center.getLocation().add(0.5, 0.5, 0.5),
                            10, 0.5, 0.5, 0.5, Material.PURPLE_CONCRETE_POWDER.createBlockData());
                    String snd = pl.getConfig().getString("tools.sound", "");
                    if (!snd.isBlank()) p.playSound(p.getLocation(), snd, 1f, 1f);
                }
            }
        }.runTaskTimer(pl, 1L, 1L);
    }

    private List<Block> cube(Block c, int s, Set<Material> disabled) {
        int lo = -((s - 1) / 2), hi = s / 2;
        List<Block> out = new ArrayList<>();
        for (int dx = lo; dx <= hi; dx++)
            for (int dy = lo; dy <= hi; dy++)
                for (int dz = lo; dz <= hi; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Block b = c.getRelative(dx, dy, dz);
                    Material t = b.getType();
                    if (t.isAir() || b.isLiquid() || disabled.contains(t) || t.getHardness() < 0) continue;
                    if (b.getState(false) instanceof Container) continue;
                    out.add(b);
                }
        return out;
    }

    // ---------- sellaxe ----------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        if (e.useInteractedBlock() == Event.Result.DENY) return;
        Data d = read(e.getItem());
        if (d == null || !d.type().equals("sellaxe")) return;
        Block b = e.getClickedBlock();
        if (b == null || !(b.getState(false) instanceof Container c)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (expired(d)) {
            p.getInventory().setItemInMainHand(null);
            Util.send(p, "&cTool sudah kedaluwarsa dan hancur.");
            return;
        }
        if (c.isLocked()) {
            Util.send(p, "&cContainer ini terkunci.");
            return;
        }
        if (!Eco.available()) {
            Util.send(p, "&cPlugin ekonomi belum tersedia. Hubungkan Vault dengan plugin ekonomi.");
            return;
        }
        sell(p, c.getInventory(), d.value());
    }

    private void sell(Player p, Inventory inv, double mult) {
        Map<Integer, ItemStack> changes = new HashMap<>();
        double total = 0;
        int amount = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir() || read(it) != null) continue;
            ItemMeta im = it.getItemMeta();
            if (im instanceof BundleMeta bm && bm.hasItems()) continue;
            if (im instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof ShulkerBox sb) {
                Inventory si = sb.getInventory();
                boolean changed = false;
                for (int j = 0; j < si.getSize(); j++) {
                    ItemStack s = si.getItem(j);
                    if (s == null || s.getType().isAir() || read(s) != null) continue;
                    Double pr = worth.get(s.getType());
                    if (pr == null) continue;
                    total += pr * s.getAmount() * mult;
                    amount += s.getAmount();
                    si.setItem(j, null);
                    changed = true;
                }
                boolean empty = true;
                for (ItemStack s : si.getContents()) {
                    if (s != null && !s.getType().isAir()) {
                        empty = false;
                        break;
                    }
                }
                Double shulkerPrice = worth.get(it.getType());
                if (empty && shulkerPrice != null) {
                    total += shulkerPrice * it.getAmount() * mult;
                    amount += it.getAmount();
                    changes.put(i, null);
                } else if (changed) {
                    ItemStack copy = it.clone();
                    bsm.setBlockState(sb);
                    copy.setItemMeta(bsm);
                    changes.put(i, copy);
                }
                continue;
            }
            Double pr = worth.get(it.getType());
            if (pr == null) continue;
            total += pr * it.getAmount() * mult;
            amount += it.getAmount();
            changes.put(i, null);
        }
        if (amount == 0 || total <= 0) {
            Util.send(p, "&eTidak ada item yang bisa dijual di container ini.");
            return;
        }
        if (!Eco.deposit(p, total)) {
            Util.send(p, "&cPenjualan gagal. Item tetap berada di container.");
            return;
        }
        changes.forEach(inv::setItem);
        Util.send(p, "&aTerjual " + amount + " item dengan multiplier x" + fmt(mult) + ": &e" + Eco.format(total) + "&a.");
    }

    // ---------- command ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!Util.perm(sender, "selyux.tools.admin")) return true;
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            loadWorth();
            Util.send(sender, "&aHarga dimuat ulang (" + worth.size() + ").");
            return true;
        }
        if (args.length < 3 || !args[0].equalsIgnoreCase("give")) {
            Util.send(sender, "&eGunakan: &f/tools give pickaxe <ukuran> [durasi] [pemain]");
            Util.send(sender, "&eatau:    &f/tools give sellaxe <multiplier> [durasi] [pemain]");
            return true;
        }
        String type = args[1].toLowerCase(Locale.ROOT);
        if (!type.equals("pickaxe") && !type.equals("sellaxe")) {
            Util.send(sender, "&cTipe harus pickaxe atau sellaxe.");
            return true;
        }
        double value;
        try {
            value = Double.parseDouble(args[2]);
        } catch (NumberFormatException ex) {
            Util.send(sender, "&cAngka tidak valid.");
            return true;
        }
        if (value <= 0 || (type.equals("pickaxe") && (value != Math.rint(value)
                || value > pl.getConfig().getInt("tools.max-size", 16)))) {
            Util.send(sender, "&cNilai tidak valid (pickaxe: bilangan bulat 1-"
                    + pl.getConfig().getInt("tools.max-size", 16) + ").");
            return true;
        }
        long dur = Util.parseDuration(args.length > 3 ? args[3]
                : pl.getConfig().getString("tools.default-duration", "1d"));
        long max = Util.parseDuration(pl.getConfig().getString("tools.max-duration", "3650d"));
        if (dur <= 0 || dur > max) {
            Util.send(sender, "&cDurasi tidak valid atau melebihi batas. Contoh: 1d, 30m, 1d12h30m.");
            return true;
        }
        Player target;
        if (args.length > 4) target = Bukkit.getPlayerExact(args[4]);
        else target = sender instanceof Player sp ? sp : null;
        if (target == null) {
            Util.send(sender, "&cPemain harus online. Console wajib menyertakan nama pemain.");
            return true;
        }
        ItemStack it = make(type, value, System.currentTimeMillis() + dur);
        if (!target.getInventory().addItem(it).isEmpty()) {
            Util.send(sender, "&cInventory pemain penuh. Kosongkan satu slot dahulu.");
            return true;
        }
        Util.send(sender, "&aMemberikan " + type + " x" + fmt(value) + " ke " + target.getName()
                + ", berlaku " + Util.formatDuration(dur) + ".");
        if (target != sender) Util.send(target, "&aKamu menerima " + type + " x" + fmt(value)
                + ", berlaku " + Util.formatDuration(dur) + ".");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (!s.hasPermission("selyux.tools.admin")) return List.of();
        return switch (args.length) {
            case 1 -> Util.filter(List.of("give", "reload"), args[0]);
            case 2 -> Util.filter(List.of("pickaxe", "sellaxe"), args[1]);
            case 3 -> args[1].equalsIgnoreCase("pickaxe") ? Util.filter(List.of("3", "5", "7", "10"), args[2])
                    : Util.filter(List.of("1", "2", "3", "5"), args[2]);
            case 4 -> Util.filter(List.of("1d", "7d", "30d"), args[3]);
            case 5 -> Util.filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[4]);
            default -> List.of();
        };
    }
}
