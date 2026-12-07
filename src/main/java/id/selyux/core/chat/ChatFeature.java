package id.selyux.core.chat;

import id.selyux.core.Feature;
import id.selyux.core.GuiHolder;
import id.selyux.core.SelyuxCore;
import id.selyux.core.Util;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Token [item], [inv], [ender] di chat dengan hover/klik (pengganti InteractiveChat). */
public final class ChatFeature extends Feature {
    private record Snap(ItemStack hand, ItemStack[] inv, ItemStack[] ender) {
    }

    private record View(String owner, boolean ender, ItemStack[] items) {
    }

    private final SelyuxCore pl;
    private final AtomicLong counter = new AtomicLong(System.currentTimeMillis() % 100000);
    private final Map<String, View> views = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, View> eldest) {
            return size() > 200;
        }
    };

    public ChatFeature(SelyuxCore pl) {
        this.pl = pl;
    }

    @Override
    public void enable() {
    }

    private static ItemStack[] copy(ItemStack[] a) {
        ItemStack[] out = new ItemStack[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] == null ? null : a[i].clone();
        return out;
    }

    private boolean has(String lowerPlain, java.util.List<String> tokens) {
        for (String t : tokens) if (lowerPlain.contains(t.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        String plain = PlainTextComponentSerializer.plainText().serialize(e.message()).toLowerCase(Locale.ROOT);
        var cfg = pl.getConfig();
        var itemT = cfg.getStringList("chat.item-tokens");
        var invT = cfg.getStringList("chat.inv-tokens");
        var endT = cfg.getStringList("chat.ender-tokens");
        boolean wantItem = p.hasPermission("selyux.chat.item") && has(plain, itemT);
        boolean wantInv = p.hasPermission("selyux.chat.inv") && has(plain, invT);
        boolean wantEnd = p.hasPermission("selyux.chat.ender") && has(plain, endT);
        if (!wantItem && !wantInv && !wantEnd) return;

        Snap snap;
        try {
            snap = Bukkit.getScheduler().callSyncMethod(pl, () -> new Snap(
                    p.getInventory().getItemInMainHand().clone(),
                    copy(p.getInventory().getContents()),
                    copy(p.getEnderChest().getContents()))).get(2, TimeUnit.SECONDS);
        } catch (Exception ex) {
            return;
        }

        Component msg = e.message();
        if (wantItem && !snap.hand().getType().isAir()) {
            Component c = snap.hand().displayName();
            if (snap.hand().getAmount() > 1)
                c = c.append(Component.text(" x" + snap.hand().getAmount(), NamedTextColor.GRAY));
            for (String t : itemT) {
                final Component rep = c;
                msg = msg.replaceText(b -> b.matchLiteral(t).once().replacement(rep));
            }
        }
        if (wantInv) {
            Component c = viewComponent(p, false, snap.inv());
            for (String t : invT) msg = msg.replaceText(b -> b.matchLiteral(t).once().replacement(c));
        }
        if (wantEnd) {
            Component c = viewComponent(p, true, snap.ender());
            for (String t : endT) msg = msg.replaceText(b -> b.matchLiteral(t).once().replacement(c));
        }
        e.message(msg);
    }

    private Component viewComponent(Player p, boolean ender, ItemStack[] items) {
        String id = Long.toString(counter.incrementAndGet(), 36);
        synchronized (views) {
            views.put(id, new View(p.getName(), ender, items));
        }
        String label = ender ? "[Ender Chest " + p.getName() + "]" : "[Inventaris " + p.getName() + "]";
        return Component.text(label, ender ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA)
                .hoverEvent(HoverEvent.showText(Component.text("Klik untuk melihat isi", NamedTextColor.GRAY)))
                .clickEvent(ClickEvent.runCommand("/selyuxcore view " + id));
    }

    /** Dipanggil dari /selyuxcore view <id>. */
    public void open(Player viewer, String id) {
        View v;
        synchronized (views) {
            v = views.get(id);
        }
        if (v == null) {
            Util.send(viewer, "&cTampilan ini sudah kedaluwarsa.");
            return;
        }
        GuiHolder h;
        if (v.ender()) {
            h = new GuiHolder("chat-ender", 27, Util.color("&8Ender Chest " + v.owner()));
            for (int i = 0; i < v.items().length && i < 27; i++) h.getInventory().setItem(i, v.items()[i]);
        } else {
            h = new GuiHolder("chat-inv", 54, Util.color("&8Inventaris " + v.owner()));
            ItemStack[] a = v.items();
            for (int i = 0; i < a.length; i++) {
                int slot;
                if (i >= 9 && i <= 35) slot = i - 9;          // isi tas
                else if (i <= 8) slot = 27 + i;               // hotbar
                else slot = 45 + (i - 36);                    // armor + offhand
                if (slot < 54) h.getInventory().setItem(slot, a[i]);
            }
        }
        viewer.openInventory(h.getInventory());
    }
}
