package dash.web;

import dash.FabricDash;
import dash.web.adp.AdpUi;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Teleport a player: pick a spot on a live map of the world, or another player. */
public class TeleportPage {

    /** Platform-neutral view of a player standing in the world. */
    private record Who(String name, String uuid, String world, double x, double y, double z) {
        int bx() {
            return (int) Math.floor(x);
        }

        int by() {
            return (int) Math.floor(y);
        }

        int bz() {
            return (int) Math.floor(z);
        }
    }

    private static Who who(ServerPlayer p) {
        return new Who(p.getName().getString(), p.getUUID().toString(), p.level().dimension().identifier().getPath(), p.getX(), p.getY(), p.getZ());
    }

    public static String render(String targetPlayerName) {
        boolean canModerate = HtmlTemplate.can("dash.web.players.moderate");
        String target = M3.esc(targetPlayerName);
        ServerPlayer live = targetPlayerName == null || FabricDash.getServer() == null ? null : FabricDash.getServer().getPlayerList().getPlayerByName(targetPlayerName);
        Who targetPlayer = live == null ? null : who(live);
        String dis = canModerate ? "" : " disabled";

        List<Who> online = new ArrayList<>();
        if (FabricDash.getServer() != null) {
            for (ServerPlayer p : FabricDash.getServer().getPlayerList().getPlayers()) {
                online.add(who(p));
            }
        }
        online.removeIf(p -> p.name().equalsIgnoreCase(targetPlayerName));
        String world = targetPlayer != null ? targetPlayer.world() : online.isEmpty() ? "" : online.get(0).world();

        // map bounds: everybody in the same world, padded, kept square
        List<Who> onMap = new ArrayList<>();
        for (Who p : online) {
            if (p.world().equals(world)) {
                onMap.add(p);
            }
        }
        double minX = 0;
        double maxX = 0;
        double minZ = 0;
        double maxZ = 0;
        boolean first = true;
        List<Who> bounds = new ArrayList<>(onMap);
        if (targetPlayer != null && targetPlayer.world().equals(world)) {
            bounds.add(targetPlayer);
        }
        for (Who l : bounds) {
            if (first) {
                minX = maxX = l.x();
                minZ = maxZ = l.z();
                first = false;
            } else {
                minX = Math.min(minX, l.x());
                maxX = Math.max(maxX, l.x());
                minZ = Math.min(minZ, l.z());
                maxZ = Math.max(maxZ, l.z());
            }
        }
        double span = Math.max(Math.max(maxX - minX, maxZ - minZ) * 1.5, 64);
        double cx = (minX + maxX) / 2;
        double cz = (minZ + maxZ) / 2;
        double x0 = cx - span / 2;
        double z0 = cz - span / 2;

        StringBuilder dots = new StringBuilder();
        if (targetPlayer != null && targetPlayer.world().equals(world)) {
            dots.append(dot(targetPlayer, x0, z0, span, true));
        }
        for (Who p : onMap) {
            dots.append(dot(p, x0, z0, span, false));
        }

        StringBuilder players = new StringBuilder();
        Who from = targetPlayer;
        for (Who p : online) {
            String name = M3.esc(p.name());
            Who loc = p;
            String dist = from != null && from.world().equals(loc.world()) ? Math.round(Math.hypot(loc.x() - from.x(), loc.z() - from.z())) + " blocks away" : "other world";
            players.append("<button type=\"button\" class=\"adp-tp-p\" data-tp-pick=\"").append(name).append("\"").append(canModerate ? "" : " disabled").append(">")
                    .append(AdpUi.avatar(p.name(), p.uuid(), false, 44)).append("<span class=\"adp-tp-pt\"><b>").append(name).append("</b><small><code>")
                    .append(M3.esc(p.world())).append(" · ").append(loc.bx()).append(" ").append(loc.by()).append(" ").append(loc.bz())
                    .append("</code></small></span><span class=\"adp-tp-d\">").append(M3.esc(dist)).append("</span></button>");
        }
        if (online.isEmpty()) {
            players.append(AdpUi.empty("group_off", "No other players online", "When someone joins, you can send " + (targetPlayerName == null ? "the player" : targetPlayerName) + " to them from here.", null));
        }

        String where = "";
        int defY = 100;
        if (targetPlayer != null) {
            Who loc = targetPlayer;
            defY = loc.by();
            where = "<div class=\"adp-tp-now\">" + AdpUi.avatar(targetPlayer.name(), targetPlayer.uuid(), true, 52) + "<span class=\"adp-tp-pt\"><b>" + target + "</b><small>"
                    + "<code>" + M3.esc(targetPlayer.world()) + " · " + loc.bx() + " " + loc.by() + " " + loc.bz() + "</code></small></span></div>";
        }

        StringBuilder html = new StringBuilder(12_000);
        html.append(AdpUi.styles("adp-teleport.css")).append("<div class=\"adp\" data-screen-label=\"Teleport\">")
                .append(AdpUi.hero("tertiary", "near_me", targetPlayerName == null ? "Teleport" : "Teleport " + targetPlayerName,
                        M3.esc("Click the map to pick a spot, or choose another player. Nothing happens until you press the button."),
                        targetPlayer == null ? null : AdpUi.chip(targetPlayer.world(), "ok", "public"), null,
                        AdpUi.tile("group", String.valueOf(online.size()), "Other players online", null)))
                .append(canModerate ? "" : M3.banner("lock", "Read-only access: teleport actions are disabled.", "info"))
                .append("<div class=\"adp-tp\">");
        // the map
        html.append("<section class=\"adp-card\"><h3 class=\"adp-h\">").append(AdpUi.icon("explore")).append("<span class=\"adp-grow\">Map of ").append(M3.esc(world.isEmpty() ? "the world" : world))
                .append("</span>").append(AdpUi.chip(Math.round(span) + " blocks wide", "neutral", "straighten")).append("</h3>")
                .append("<div class=\"adp-map\" id=\"tp-map\" data-x0=\"").append(String.format(Locale.ROOT, "%.2f", x0)).append("\" data-z0=\"").append(String.format(Locale.ROOT, "%.2f", z0))
                .append("\" data-span=\"").append(String.format(Locale.ROOT, "%.2f", span)).append("\"").append(canModerate ? "" : " data-ro").append(">")
                .append("<span class=\"adp-map-c adp-map-nw\">").append(Math.round(x0)).append(", ").append(Math.round(z0)).append("</span><span class=\"adp-map-c adp-map-se\">")
                .append(Math.round(x0 + span)).append(", ").append(Math.round(z0 + span)).append("</span>")
                .append("<span class=\"adp-pin\" id=\"tp-pin\" hidden>").append(AdpUi.icon("location_on")).append("</span>").append(dots).append("</div></section>");
        // the controls
        html.append("<div class=\"adp-col\"><section class=\"adp-card\"><h3 class=\"adp-h\">").append(AdpUi.icon("my_location")).append("<span class=\"adp-grow\">Teleport to coordinates</span></h3>").append(where)
                .append("<form action=\"/action\" method=\"post\" data-toast=\"Teleported ").append(target).append("\" class=\"adp-tp-form\">")
                .append(M3.hidden("action", "tp_to_coords")).append(M3.hidden("player", targetPlayerName == null ? "" : targetPlayerName))
                .append("<div class=\"adp-tp-xyz\">")
                .append(M3.field("X", "<input type=\"number\" name=\"x\" placeholder=\"0\" required" + dis + ">", null))
                .append(M3.field("Y", "<input type=\"number\" name=\"y\" placeholder=\"64\" value=\"" + defY + "\" required" + dis + ">", null))
                .append(M3.field("Z", "<input type=\"number\" name=\"z\" placeholder=\"0\" required" + dis + ">", null)).append("</div>")
                .append(M3.button("filled", "near_me", "Teleport", canModerate ? null : "disabled")).append("</form></section>");
        html.append("<section class=\"adp-card\"><h3 class=\"adp-h\">").append(AdpUi.icon("group")).append("<span class=\"adp-grow\">Teleport to player</span>")
                .append(AdpUi.chip(online.size() + " online", "neutral", null)).append("</h3><div class=\"adp-tp-list\">").append(players).append("</div>");
        if (canModerate && !online.isEmpty()) {
            html.append(M3.actionForm("tp_player_to_player", "data-toast=\"Teleported " + target + "\" id=\"tp-pform\"",
                    "<input type=\"hidden\" name=\"destination\" id=\"tp-dest\"><button type=\"submit\" class=\"adp-btn m3b\" data-kind=\"filled\" id=\"tp-go\" disabled>" + AdpUi.icon("near_me")
                            + "<span id=\"tp-go-t\">Pick a player</span></button>", "target", targetPlayerName == null ? "" : targetPlayerName));
        }
        html.append("</section></div></div></div>").append(AdpUi.script("adp-teleport.js"));
        return HtmlTemplate.page("Teleport " + targetPlayerName, "/players", html.toString(),
                new HtmlTemplate.Header("profile", "Teleport", targetPlayerName == null ? "Player" : targetPlayerName,
                        "/players/" + java.net.URLEncoder.encode(targetPlayerName == null ? "" : targetPlayerName, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20") + "/profile"));
    }

    private static String dot(Who l, double x0, double z0, double span, boolean self) {
        double px = Math.max(2, Math.min(98, (l.x() - x0) / span * 100));
        double pz = Math.max(2, Math.min(98, (l.z() - z0) / span * 100));
        String name = M3.esc(l.name());
        return "<button type=\"button\" class=\"adp-dot\"" + (self ? " data-self" : " data-tp-pick=\"" + name + "\"") + " style=\"left:" + String.format(Locale.ROOT, "%.2f", px) + "%;top:"
                + String.format(Locale.ROOT, "%.2f", pz) + "%\" title=\"" + name + " · " + l.bx() + " " + l.by() + " " + l.bz() + "\" aria-label=\"" + name + "\">"
                + AdpUi.avatar(l.name(), l.uuid(), false, 40) + "<span class=\"adp-dot-n\">" + name + "</span></button>";
    }
}
