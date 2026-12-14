package dash.web;

import dash.FabricDash;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Teleport a player to coordinates or another player, in the "Dash M3 Expressive v2" design language. */
public class TeleportPage {

    public static String render(String targetPlayerName) {
        boolean canModerate = HtmlTemplate.can("dash.web.players.moderate");
        String target = M3.esc(targetPlayerName);
        ServerPlayer targetPlayer = targetPlayerName == null || FabricDash.getServer() == null ? null : FabricDash.getServer().getPlayerList().getPlayerByName(targetPlayerName);
        String dis = canModerate ? "" : " disabled";

        StringBuilder players = new StringBuilder();
        int index = 0;
        java.util.List<ServerPlayer> online = new java.util.ArrayList<>(FabricDash.getServer() == null ? java.util.List.<ServerPlayer>of() : FabricDash.getServer().getPlayerList().getPlayers());
        online.removeIf(p -> p.getName().getString().equalsIgnoreCase(targetPlayerName));
        for (ServerPlayer p : online) {
            String name = M3.esc(p.getName().getString());
            BlockPos loc = p.blockPosition();
            String inner = M3.avatar(p.getName().getString(), index, 40, 16, 700, null)
                    + "<span style=\"flex:1;min-width:0\"><span style=\"display:block;font-weight:600\">" + name + "</span><span style=\"display:block;font:12px 'JetBrains Mono',monospace;color:var(--onv)\">"
                    + M3.esc(p.level().dimension().identifier().getPath()) + " · " + loc.getX() + " " + loc.getY() + " " + loc.getZ() + "</span></span>"
                    + "<span class=\"material-symbols-rounded\" style=\"color:var(--p)\">near_me</span>";
            String style = "display:flex;align-items:center;gap:12px;width:100%;padding:8px 14px 8px 8px;border:0;border-radius:" + M3.stackRadius(index, online.size()) + ";background:var(--bg);color:var(--on);text-align:left;font:inherit;box-sizing:border-box";
            if (canModerate) {
                players.append(M3.actionForm("tp_player_to_player", "data-toast=\"Teleported " + target + " to " + name + "\"",
                        "<button type=\"submit\" style=\"" + style + ";cursor:pointer\" style-hover=\"background:var(--sch)\">" + inner + "</button>",
                        "target", targetPlayerName, "destination", p.getName().getString()));
            } else {
                players.append("<div style=\"").append(style).append(";opacity:.7\">").append(inner).append("</div>");
            }
            index++;
        }
        if (online.isEmpty()) {
            players.append(M3.empty("group_off", "No other players online", null));
        }

        String where = "";
        if (targetPlayer != null) {
            BlockPos loc = targetPlayer.blockPosition();
            where = "<div style=\"display:flex;align-items:center;gap:14px;padding:14px 16px;border-radius:24px;background:var(--bg)\">" + M3.avatar(targetPlayer.getName().getString(), 0, 48, 20, 800, null)
                    + "<div style=\"flex:1;min-width:0\"><div style=\"font-weight:650\">" + target + " is in " + M3.esc(targetPlayer.level().dimension().identifier().getPath()) + "</div><div style=\"font:13px 'JetBrains Mono',monospace;color:var(--onv)\">X "
                    + loc.getX() + " · Y " + loc.getY() + " · Z " + loc.getZ() + "</div></div></div>";
        }

        StringBuilder html = new StringBuilder(8_000);
        html.append("<div data-screen-label=\"Teleport\" style=\"display:grid;grid-template-columns:repeat(auto-fit,minmax(min(340px,100%),1fr));gap:16px;align-items:start;max-width:1100px\">")
                .append(M3.section("my_location", "Teleport to coordinates", null,
                        where + (canModerate ? "" : M3.banner("lock", "Read-only access: teleport actions are disabled.", "info"))
                                + "<form action=\"/action\" method=\"post\" data-toast=\"Teleported " + target + "\" style=\"display:flex;flex-direction:column;gap:16px;margin:8px 0 0\">"
                                + M3.hidden("action", "tp_to_coords") + M3.hidden("player", targetPlayerName == null ? "" : targetPlayerName)
                                + "<div style=\"display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px\">"
                                + M3.field("X", "<input type=\"number\" name=\"x\" placeholder=\"0\" required" + dis + ">", null)
                                + M3.field("Y", "<input type=\"number\" name=\"y\" placeholder=\"64\" required" + dis + ">", null)
                                + M3.field("Z", "<input type=\"number\" name=\"z\" placeholder=\"0\" required" + dis + ">", null) + "</div>"
                                + "<div style=\"display:flex;justify-content:flex-end\">" + M3.button("filled", "near_me", "Teleport", canModerate ? null : "disabled") + "</div></form>"))
                .append(M3.section("group", "Teleport to player", M3.chip(online.size() + " online", "neutral"),
                        "<div style=\"display:flex;flex-direction:column;gap:4px;max-height:480px;overflow-y:auto\">" + players + "</div>"))
                .append("</div>");
        return HtmlTemplate.page("Teleport " + targetPlayerName, "/players", html.toString(),
                new HtmlTemplate.Header("profile", "Teleport", targetPlayerName == null ? "Player" : targetPlayerName,
                        "/players/" + java.net.URLEncoder.encode(targetPlayerName == null ? "" : targetPlayerName, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20") + "/profile"));
    }
}
