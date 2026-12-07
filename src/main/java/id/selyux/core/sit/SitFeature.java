package id.selyux.core.sit;

import id.selyux.core.Feature;
import id.selyux.core.SelyuxCore;
import id.selyux.core.Util;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.spigotmc.event.entity.EntityDismountEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Sit / Lay / Crawl (pengganti GSit). */
public final class SitFeature extends Feature {
    private record Seat(ArmorStand stand, boolean lay) {
    }

    private final SelyuxCore pl;
    private final Map<UUID, Seat> seats = new HashMap<>();
    /** Pemain yang sedang merangkak -> lokasi barrier palsu saat ini (bisa null). */
    private final Map<UUID, Location> crawlers = new HashMap<>();

    public SitFeature(SelyuxCore pl) {
        this.pl = pl;
    }

    @Override
    public void enable() {
    }

    @Override
    public void disable() {
        for (UUID id : new java.util.ArrayList<>(seats.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Seat s = seats.remove(id);
            if (s != null) s.stand().remove();
            if (p != null) p.setPose(Pose.STANDING, false);
        }
        for (UUID id : new java.util.ArrayList<>(crawlers.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) stopCrawl(p);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Util.send(sender, "&cHanya untuk pemain.");
            return true;
        }
        switch (cmd.getName().toLowerCase()) {
            case "sit" -> {
                if (!Util.perm(p, "selyux.sit")) return true;
                if (seats.containsKey(p.getUniqueId())) standUp(p);
                else sit(p, null, false);
            }
            case "lay" -> {
                if (!Util.perm(p, "selyux.lay")) return true;
                if (seats.containsKey(p.getUniqueId())) standUp(p);
                else sit(p, null, true);
            }
            case "crawl" -> {
                if (!Util.perm(p, "selyux.crawl")) return true;
                if (crawlers.containsKey(p.getUniqueId())) stopCrawl(p);
                else startCrawl(p);
            }
            default -> {
            }
        }
        return true;
    }

    private double offset() {
        return pl.getConfig().getDouble("sit.y-offset", -0.2);
    }

    private void sit(Player p, Location base, boolean lay) {
        if (p.isInsideVehicle()) {
            Util.send(p, "&cKamu sedang menaiki sesuatu.");
            return;
        }
        if (base == null && !p.isOnGround()) {
            Util.send(p, "&cKamu harus berdiri di tanah.");
            return;
        }
        stopCrawl(p);
        Location loc = (base != null ? base : p.getLocation()).clone().add(0, offset(), 0);
        loc.setYaw(p.getLocation().getYaw());
        loc.setPitch(0);
        ArmorStand as = loc.getWorld().spawn(loc, ArmorStand.class, a -> {
            a.setVisible(false);
            a.setGravity(false);
            a.setMarker(true);
            a.setSmall(true);
            a.setBasePlate(false);
            a.setInvulnerable(true);
            a.setPersistent(false);
            a.addScoreboardTag("selyux_seat");
        });
        as.addPassenger(p);
        if (lay) p.setPose(Pose.SLEEPING, true);
        seats.put(p.getUniqueId(), new Seat(as, lay));
    }

    private void standUp(Player p) {
        Seat s = seats.remove(p.getUniqueId());
        if (s == null) return;
        Location up = s.stand().getLocation().add(0, -offset() + 0.1, 0);
        s.stand().removePassenger(p);
        s.stand().remove();
        if (s.lay()) p.setPose(Pose.STANDING, false);
        if (p.isOnline()) {
            up.setYaw(p.getLocation().getYaw());
            up.setPitch(p.getLocation().getPitch());
            p.teleport(up);
        }
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Seat s = seats.get(p.getUniqueId());
        if (s != null && s.stand().equals(e.getDismounted())) {
            Bukkit.getScheduler().runTask(pl, () -> standUp(p));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (b == null || p.isSneaking() || !p.getInventory().getItemInMainHand().getType().isAir()) return;
        if (!pl.getConfig().getBoolean("sit.sit-on-stairs", true) || !p.hasPermission("selyux.sit.block")) return;
        if (seats.containsKey(p.getUniqueId())) return;
        BlockData d = b.getBlockData();
        boolean ok = (d instanceof Stairs st && st.getHalf() == Bisected.Half.BOTTOM)
                || (d instanceof Slab sl && sl.getType() == Slab.Type.BOTTOM);
        if (!ok || b.getRelative(BlockFace.UP).getType().isSolid()) return;
        Location center = b.getLocation().add(0.5, 0.5, 0.5);
        if (p.getLocation().distanceSquared(center) > 9) return;
        e.setCancelled(true);
        sit(p, center, false);
    }

    // ---- Crawl: barrier palsu (hanya terlihat oleh pemain itu) di atas kepala ----

    private void startCrawl(Player p) {
        if (p.isInsideVehicle()) return;
        crawlers.put(p.getUniqueId(), null);
        placeFake(p, p.getLocation());
        Util.send(p, "&aMode merangkak aktif. Tekan shift atau /crawl untuk berhenti.");
    }

    private void stopCrawl(Player p) {
        if (!crawlers.containsKey(p.getUniqueId())) return;
        Location old = crawlers.remove(p.getUniqueId());
        if (old != null) p.sendBlockChange(old, old.getBlock().getBlockData());
    }

    private void placeFake(Player p, Location at) {
        Location old = crawlers.get(p.getUniqueId());
        Location now = at.getBlock().getLocation().add(0, 1, 0);
        if (old != null && old.equals(now)) return;
        if (old != null) p.sendBlockChange(old, old.getBlock().getBlockData());
        if (now.getBlock().getType().isAir()) {
            p.sendBlockChange(now, org.bukkit.Material.BARRIER.createBlockData());
            crawlers.put(p.getUniqueId(), now);
        } else {
            crawlers.put(p.getUniqueId(), null);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock() || !crawlers.containsKey(e.getPlayer().getUniqueId())) return;
        placeFake(e.getPlayer(), e.getTo());
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        if (e.isSneaking() && crawlers.containsKey(e.getPlayer().getUniqueId())) stopCrawl(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        standUp(e.getPlayer());
        crawlers.remove(e.getPlayer().getUniqueId());
    }
}
