package me.axoauction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class Text {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    private Text() {}

    /** Replaces {key} pairs. Values are escaped so player text cannot inject MiniMessage tags. */
    public static String fill(String template, Object... pairs) {
        String out = template;
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            out = out.replace("{" + pairs[i] + "}", MM.escapeTags(String.valueOf(pairs[i + 1])));
        }
        return out;
    }

    public static Component mm(String template, Object... pairs) {
        return MM.deserialize(fill(template, pairs)).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Small caps for literal text only; &lt;tags&gt; and {placeholders} are left alone. */
    public static String smallCaps(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int depth = 0;
        for (char c : s.toCharArray()) {
            if (c == '<' || c == '{') depth++;
            else if ((c == '>' || c == '}') && depth > 0) depth--;
            char lower = Character.toLowerCase(c);
            out.append(depth == 0 && lower >= 'a' && lower <= 'z' ? SMALL.charAt(lower - 'a') : c);
        }
        return out.toString();
    }

    public static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    public static String duration(long millis) {
        long s = Math.max(0, millis / 1000);
        long d = s / 86400, h = s % 86400 / 3600, m = s % 3600 / 60;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + s % 60 + "s";
        return s + "s";
    }
}
