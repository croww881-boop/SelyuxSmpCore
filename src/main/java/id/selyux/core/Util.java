package id.selyux.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Util {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEG =
            LegacyComponentSerializer.builder().character('&').hexColors().build();
    private static final Pattern DUR_FULL = Pattern.compile("^(\\d{1,9}\\s*[dhms]\\s*)+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DUR_PART = Pattern.compile("(\\d{1,9})\\s*([dhms])", Pattern.CASE_INSENSITIVE);

    private Util() {
    }

    /** Teks dengan kode warna &a dan &#RRGGBB. */
    public static Component color(String s) {
        return LEG.deserialize(s == null ? "" : s);
    }

    /** Sama seperti color() tapi tanpa italic (untuk nama/lore item). */
    public static Component item(String s) {
        return color(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Pakai MiniMessage bila ada tag <...>, selain itu kode & biasa. */
    public static Component parse(String s) {
        if (s == null) return Component.empty();
        if (s.indexOf('<') >= 0 && s.indexOf('>') > s.indexOf('<')) return MM.deserialize(s);
        return color(s);
    }

    public static void send(CommandSender to, String msg) {
        String prefix = SelyuxCore.get().getConfig().getString("prefix", "&8[&dSelyux&8] &r");
        to.sendMessage(color(prefix + msg));
    }

    public static boolean perm(CommandSender s, String perm) {
        if (s.hasPermission(perm)) return true;
        send(s, "&cKamu tidak memiliki izin.");
        return false;
    }

    /** "1d12h30m" -> milidetik. -1 jika tidak valid. */
    public static long parseDuration(String s) {
        if (s == null || !DUR_FULL.matcher(s.trim()).matches()) return -1;
        Matcher m = DUR_PART.matcher(s);
        long total = 0;
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            switch (m.group(2).toLowerCase(Locale.ROOT)) {
                case "d" -> total += n * 86_400_000L;
                case "h" -> total += n * 3_600_000L;
                case "m" -> total += n * 60_000L;
                default -> total += n * 1_000L;
            }
        }
        return total;
    }

    public static String formatDuration(long ms) {
        if (ms <= 0) return "0s";
        long s = ms / 1000;
        long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (d > 0) return d + "d " + h + "h " + m + "m";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + sec + "s";
        return sec + "s";
    }

    public static String join(String[] a, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(a, Math.min(from, a.length), a.length));
    }

    public static List<String> filter(Collection<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(p)).sorted().toList();
    }
}
