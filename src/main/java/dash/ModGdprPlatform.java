package dash;

import dash.gdpr.GdprPlatform;
import dash.gdpr.PanelAccountsProvider;
import dash.gdpr.ServerListsProvider;
import dash.gdpr.Subject;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Mod side of the data-protection tool: the panel accounts (user, role and linked player from the account store, never
 * hashes or secrets), the ban list and whitelist of the server (read and changed on the server thread) and the lock of the
 * ticket page. Identical in ForgeDash and FabricDash. The player data stores (playerdata, guardian, intelligence, audit,
 * tickets) are plain files in the mod's data folder and are handled by the platform free providers; {@code usercache.json}
 * and the world's player files are not touched (stated on the page, as in Dash).
 */
final class ModGdprPlatform implements GdprPlatform, ServerListsProvider.Access {
    private final MinecraftServer server;
    private final Supplier<List<PanelAccountsProvider.Account>> accounts;

    ModGdprPlatform(MinecraftServer server, Supplier<List<PanelAccountsProvider.Account>> accounts) {
        this.server = server;
        this.accounts = accounts;
    }

    @Override
    public List<PanelAccountsProvider.Account> panelAccounts() {
        try {
            return accounts.get();
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    @Override
    public ServerListsProvider.Access serverLists() {
        return this;
    }

    @Override
    public Object ticketLock() {
        return dash.web.StaffPage.class;
    }

    // ------------------------------------------------------------------ ban list and whitelist

    /** Profiles an entry of the person can be stored under: the online profile, the known uuid, the offline profile. */
    private List<NameAndId> candidates(Subject subject) {
        List<NameAndId> out = new ArrayList<>();
        String playerName = subject.hasName() ? subject.name() : "";
        if (!playerName.isEmpty()) {
            ServerPlayer online = server.getPlayerList().getPlayerByName(playerName);
            if (online != null) {
                out.add(online.nameAndId());
            }
        }
        if (subject.hasUuid()) {
            try {
                out.add(new NameAndId(UUID.fromString(subject.uuid()), playerName.isEmpty() ? "unknown" : playerName));
            } catch (IllegalArgumentException ignored) {
                // not a uuid
            }
        }
        if (!playerName.isEmpty()) {
            out.add(NameAndId.createOffline(playerName));
        }
        return out;
    }

    @Override
    public List<ServerListsProvider.Entry> entries(Subject subject) {
        return ModOperations.onServer(server, () -> {
            List<ServerListsProvider.Entry> out = new ArrayList<>();
            String shownName = subject.hasName() ? subject.name() : "";
            String shownUuid = subject.hasUuid() ? subject.uuid() : "";
            for (NameAndId candidate : candidates(subject)) {
                UserBanListEntry ban = server.getPlayerList().getBans().get(candidate);
                if (ban != null) {
                    out.add(new ServerListsProvider.Entry("ban", shownName, shownUuid, String.valueOf(ban.getReason()),
                            String.valueOf(ban.getSource()), ban.getCreated() == null ? 0 : ban.getCreated().getTime(),
                            ban.getExpires() == null ? 0 : ban.getExpires().getTime()));
                    break;
                }
            }
            for (NameAndId candidate : candidates(subject)) {
                if (server.getPlayerList().getWhiteList().isWhiteListed(candidate)) {
                    out.add(new ServerListsProvider.Entry("whitelist", shownName, shownUuid, "", "", 0, 0));
                    break;
                }
            }
            return out;
        }, List.<ServerListsProvider.Entry>of());
    }

    @Override
    public long remove(Subject subject) {
        Long removed = ModOperations.onServer(server, () -> {
            long n = 0;
            boolean banRemoved = false;
            boolean whiteRemoved = false;
            for (NameAndId candidate : candidates(subject)) {
                if (!banRemoved && server.getPlayerList().getBans().isBanned(candidate)) {
                    server.getPlayerList().getBans().remove(candidate);
                    banRemoved = true;
                    n++;
                }
                if (!whiteRemoved && server.getPlayerList().getWhiteList().isWhiteListed(candidate)) {
                    server.getPlayerList().getWhiteList().remove(candidate);
                    whiteRemoved = true;
                    n++;
                }
            }
            return n;
        }, null);
        if (removed == null) {
            throw new IllegalStateException("the server thread did not answer");
        }
        return removed;
    }
}
