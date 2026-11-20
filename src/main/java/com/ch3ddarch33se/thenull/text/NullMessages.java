package com.ch3ddarch33se.thenull.text;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/**
 * Player-facing text in the house style of the shared {@code sh.harold.library}
 * message module, rendered with vanilla components.
 *
 * <p>The library itself is not a dependency: it is GPL-3.0 (this mod is
 * Apache-2.0), its Fabric lane targets Minecraft 26.2, and it renders through
 * Adventure. This class reproduces its visual contract instead:
 * <ul>
 *   <li>{@link #info}: gray body, aqua values</li>
 *   <li>{@link #success}: green body, yellow values</li>
 *   <li>{@link #error}: red body, red values</li>
 *   <li>{@link #topic}: bold colored label, gray body, yellow values</li>
 * </ul>
 * Templates use the library's {@code {slot}} syntax; slot values are filled
 * positionally. Copy is short, second person, sentence case, and ends with
 * punctuation.
 */
public final class NullMessages {
    /** The Null's topic label, styled like the library's {@code SOUL!} topic. */
    public static final Topic NULL = new Topic("THE NULL!", ChatFormatting.DARK_AQUA);
    private static final Pattern SLOT = Pattern.compile("\\{([a-z0-9_]+)}");

    private NullMessages() { }

    public record Topic(String label, ChatFormatting color) { }

    private enum Style {
        INFO(ChatFormatting.GRAY, ChatFormatting.AQUA),
        SUCCESS(ChatFormatting.GREEN, ChatFormatting.YELLOW),
        ERROR(ChatFormatting.RED, ChatFormatting.RED),
        TOPIC(ChatFormatting.GRAY, ChatFormatting.YELLOW);

        final ChatFormatting body;
        final ChatFormatting value;

        Style(ChatFormatting body, ChatFormatting value) {
            this.body = body;
            this.value = value;
        }
    }

    public static Component info(String template, Object... values) {
        return render(Style.INFO, template, values);
    }

    public static Component success(String template, Object... values) {
        return render(Style.SUCCESS, template, values);
    }

    public static Component error(String template, Object... values) {
        return render(Style.ERROR, template, values);
    }

    public static Component topic(Topic topic, String template, Object... values) {
        return Component.empty()
            .append(Component.literal(topic.label()).withStyle(topic.color(), ChatFormatting.BOLD))
            .append(Component.literal(" "))
            .append(render(Style.TOPIC, template, values));
    }

    public static void send(ServerPlayer player, Component message) {
        player.sendSystemMessage(message, false);
    }

    public static void send(CommandSourceStack source, Component message) {
        source.sendSystemMessage(message);
    }

    private static Component render(Style style, String template, Object... values) {
        MutableComponent result = Component.empty();
        Matcher matcher = SLOT.matcher(template);
        int cursor = 0;
        int slot = 0;
        while (matcher.find()) {
            if (matcher.start() > cursor) {
                result.append(Component.literal(template.substring(cursor, matcher.start())).withStyle(style.body));
            }
            if (slot >= values.length) {
                throw new IllegalArgumentException("Missing value for {" + matcher.group(1) + "} in: " + template);
            }
            result.append(value(values[slot++], style.value));
            cursor = matcher.end();
        }
        if (slot != values.length) {
            throw new IllegalArgumentException("Unused message values for: " + template);
        }
        if (cursor < template.length()) {
            result.append(Component.literal(template.substring(cursor)).withStyle(style.body));
        }
        return result;
    }

    private static Component value(Object value, ChatFormatting color) {
        if (value instanceof Component component) {
            // Explicit colors win, as with the library's value color override.
            return component.getStyle().getColor() == null ? component.copy().withStyle(color) : component;
        }
        return Component.literal(String.valueOf(value)).withStyle(color);
    }
}
