package dash;

import dash.cmd.Line;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;

import java.net.URI;
import java.util.List;

/** Turns the platform-free {@link Line} of the {@code /dash} engine into vanilla components, and sends them. */
final class ModChat {
    private ModChat() {
    }

    static MutableComponent render(Line line) {
        MutableComponent out = Component.empty();
        for (Line.Seg seg : line.segments()) {
            Style style = Style.EMPTY;
            if (seg.rgb() >= 0) {
                style = style.withColor(TextColor.fromRgb(seg.rgb()));
            }
            if (seg.bold()) {
                style = style.withBold(true);
            }
            if (seg.italic()) {
                style = style.withItalic(true);
            }
            if (seg.underline()) {
                style = style.withUnderlined(true);
            }
            if (seg.hover() != null && !seg.hover().isEmpty()) {
                style = style.withHoverEvent(new HoverEvent.ShowText(render(seg.hover())));
            }
            if (seg.click() != null) {
                ClickEvent click = click(seg.click());
                if (click != null) {
                    style = style.withClickEvent(click);
                }
            }
            out.append(Component.literal(seg.text()).withStyle(style));
        }
        return out;
    }

    /** Only well-formed clicks are attached: a web address must be http or https, a command must start with a slash. */
    private static ClickEvent click(Line.Click c) {
        String v = c.value() == null ? "" : c.value();
        switch (c.kind()) {
            case OPEN_URL:
                if (v.startsWith("https://") || v.startsWith("http://")) {
                    try {
                        return new ClickEvent.OpenUrl(URI.create(v));
                    } catch (IllegalArgumentException ex) {
                        return null;
                    }
                }
                return null;
            case RUN:
                return v.startsWith("/") ? new ClickEvent.RunCommand(v) : null;
            case SUGGEST:
                return v.startsWith("/") ? new ClickEvent.SuggestCommand(v) : null;
            case COPY:
                return new ClickEvent.CopyToClipboard(v);
            default:
                return null;
        }
    }

    /** Sends the lines to a player as components. */
    static void send(ServerPlayer to, List<Line> lines) {
        for (Line line : lines) {
            to.sendSystemMessage(render(line));
        }
    }

    /** The plain text of the lines for the console (addresses spelled out). */
    static void log(net.minecraft.server.MinecraftServer server, List<Line> lines) {
        for (Line line : lines) {
            server.sendSystemMessage(Component.literal(line.console()));
        }
    }
}
