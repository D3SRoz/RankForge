package dev.rankforge.util;

import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/** Turns configured text into chat components, and colours the plugin's own messages. */
public final class Text {
    private static final Pattern TAG = Pattern.compile("<[a-zA-Z#/!][^<>]*>");
    private static final Pattern LEGACY = Pattern.compile("(?i)[&\u00a7][0-9a-fk-or#]");

    private static final LegacyComponentSerializer LEGACY_WRITER =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private Text() {}

    /** Reads either MiniMessage tags or the older & colour codes. */
    public static Component parse(String input) {
        if (!TAG.matcher(input).find() && LEGACY.matcher(input).find()) {
            return LegacyComponentSerializer.legacyAmpersand().deserialize(input.replace('\u00a7', '&'));
        }
        try {
            return MiniMessage.miniMessage().deserialize(input);
        } catch (RuntimeException e) {
            return Component.text(input);
        }
    }

    /** Turns either style into & codes, which is what plugins using Vault expect. */
    public static String toLegacy(String input) {
        return LEGACY_WRITER.serialize(parse(input));
    }

    /** Item names and lore are italic unless told otherwise. */
    public static Component item(Component text) {
        return text.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static Component info(String text) {
        return Component.text(text, NamedTextColor.GRAY);
    }

    public static Component good(String text) {
        return Component.text(text, NamedTextColor.GREEN);
    }

    public static Component bad(String text) {
        return Component.text(text, NamedTextColor.RED);
    }
}
