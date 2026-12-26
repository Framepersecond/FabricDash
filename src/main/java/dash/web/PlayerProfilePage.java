package dash.web;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import dash.FabricDash;
import dash.FreezeManager;
import dash.WebAuth;
import dash.data.PlayerDataManager;
import dash.web.adp.AdpUi;
import dash.web.adp.ProfileView;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Player profile: the mod side collects the facts, {@link ProfileView} draws the dossier (identical in all four projects). */
public class PlayerProfilePage {

    private static ServerPlayer onlinePlayer(String name) {
        try {
            return FabricDash.getServer() == null || name == null ? null : FabricDash.getServer().getPlayerList().getPlayerByName(name);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isWhitelisted(String uuid, String name) {
        try {
            NameAndId profile = new NameAndId(UUID.fromString(uuid), name);
            return FabricDash.getServer().getPlayerList().getWhiteList().isWhiteListed(profile);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static ProfileView.Ban banOf(String uuid, String name) {
        try {
            UserBanListEntry e = FabricDash.getServer().getPlayerList().getBans().get(new NameAndId(UUID.fromString(uuid), name));
            if (e == null) {
                return null;
            }
            return new ProfileView.Ban(e.getReason(), e.getSource(), e.getCreated() == null ? 0 : e.getCreated().getTime(),
                    e.getExpires() == null ? 0 : e.getExpires().getTime());
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String render(String playerName) {
        return render(playerName, null);
    }

    public static String render(String playerName, WebAuth auth) {
        PlayerDataManager pdm = FabricDash.getPlayerDataManager();
        if (pdm == null) {
            return notFound(playerName, "Player data is not available yet", "The player database has not been initialised on this server.");
        }
        PlayerDataManager.PlayerInfo info = pdm.getPlayerInfo(playerName);
        ServerPlayer live = onlinePlayer(playerName);
        if (info == null && live != null) {
            long t = System.currentTimeMillis();
            info = new PlayerDataManager.PlayerInfo(live.getUUID().toString(), live.getName().getString(), t, t, 0L);
        }
        if (info == null) {
            return notFound(playerName, "Player not found", "No data recorded for “" + playerName + "” yet.");
        }
        String name = info.name();
        long now = System.currentTimeMillis();
        String liveIp = "";
        if (live != null) {
            String raw = ModPlatform.playerIp(live);
            liveIp = "Unknown".equals(raw) ? "" : raw;
        }
        List<ProfileView.Session> sessions = new ArrayList<>();
        for (PlayerDataManager.SessionInfo s : pdm.getPlayerSessions(info.uuid(), 40)) {
            String ip = s.ipAddress();
            if ((ip == null || ip.isEmpty()) && s.leaveTime() == 0 && live != null) {
                ip = liveIp;
            }
            sessions.add(new ProfileView.Session(s.joinTime(), s.leaveTime(), ip));
        }
        List<ProfileView.Note> notes = new ArrayList<>();
        for (PlayerDataManager.NoteInfo n : pdm.getPlayerNotes(info.uuid())) {
            notes.add(new ProfileView.Note(n.id(), n.adminName(), n.note(), n.createdAt()));
        }
        String linked = "";
        if (auth != null) {
            WebAuth.UserInfo user = auth.findLinkedUser(name, info.uuid());
            if (user != null) {
                linked = user.username() + " · " + user.role();
            }
        }
        long playtime = info.totalPlaytime();
        // the stored total already includes the running session of an online player (PlayerDataManager.withLive); it can never be
        // smaller than the play time the listed sessions prove
        playtime = Math.max(playtime, ProfileView.provenMillis(sessions, now, live != null));
        String world = "";
        int x = 0, y = 0, z = 0, ping = 0;
        boolean op = false;
        if (live != null) {
            world = live.level().dimension().identifier().getPath();
            x = live.blockPosition().getX();
            y = live.blockPosition().getY();
            z = live.blockPosition().getZ();
            ping = live.connection.latency();
            try {
                op = FabricDash.getServer().getPlayerList().isOp(live.nameAndId());
            } catch (Throwable ignored) {
            }
        }
        ProfileView.Data data = new ProfileView.Data(name, info.uuid(), live != null, info.firstJoin(), info.lastJoin(), playtime, pdm.getSessionCount(info.uuid()), sessions, notes, linked,
                isWhitelisted(info.uuid(), name), banOf(info.uuid(), name), liveIp, world, x, y, z, ping, op, live != null && FreezeManager.isFrozen(live.getUUID()));
        ProfileView.Perms perms = new ProfileView.Perms(HtmlTemplate.can("dash.web.players.kick"), HtmlTemplate.can("dash.web.players.ban"), HtmlTemplate.can("dash.web.players.notes"),
                HtmlTemplate.can("dash.web.players.moderate"), HtmlTemplate.can("dash.web.whitelist.manage"), HtmlTemplate.can("dash.web.guardian.read"),
                HtmlTemplate.can("dash.web.chatmod.read"), HtmlTemplate.can("dash.web.players.read"));
        return HtmlTemplate.page(name + " - Profile", "/players/" + name + "/profile", ProfileView.render(data, perms, now),
                new HtmlTemplate.Header("profile", name, "Players", "/players"));
    }

    private static String notFound(String playerName, String title, String body) {
        String html = "<div class=\"adp\" data-screen-label=\"Player profile\">" + AdpUi.styles() + AdpUi.empty("person_off", title, body,
                "<a href=\"/players\" class=\"adp-btn m3b\" data-m3-soft>" + AdpUi.icon("arrow_back") + "<span>Back to players</span></a>") + "</div>";
        return HtmlTemplate.page(title, "/players/" + playerName + "/profile", html,
                new HtmlTemplate.Header("profile", playerName == null ? "Player" : playerName, "Players", "/players"));
    }
}
