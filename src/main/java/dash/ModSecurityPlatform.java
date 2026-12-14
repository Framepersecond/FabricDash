package dash;

import dash.securitycheck.SecurityPlatform;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Mod side of {@link SecurityPlatform}: version and cached update state from {@link GithubUpdater}, operator chat lines.
 * Identical in ForgeDash and FabricDash.
 */
final class ModSecurityPlatform implements SecurityPlatform {
    private static final int LINE_LIMIT = 220;
    private final MinecraftServer server;

    ModSecurityPlatform(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public String panelVersion() {
        String version = FabricDash.getModVersion();
        return version == null ? "" : version;
    }

    @Override
    public boolean updateCheckEnabled() {
        GithubUpdater updater = FabricDash.getGithubUpdater();
        return updater != null && updater.isEnabled();
    }

    @Override
    public long lastUpdateCheck() {
        GithubUpdater updater = FabricDash.getGithubUpdater();
        return updater == null ? 0L : updater.getLastCheckAt();
    }

    @Override
    public String lastUpdateError() {
        GithubUpdater updater = FabricDash.getGithubUpdater();
        String error = updater == null ? null : updater.getLastCheckError();
        return error == null ? "" : error;
    }

    @Override
    public boolean updateAvailable() {
        GithubUpdater updater = FabricDash.getGithubUpdater();
        return updater != null && updater.isEnabled() && updater.isUpdateAvailableCached();
    }

    @Override
    public void notifyOps(String line) {
        if (line == null || line.isBlank() || server == null) {
            return;
        }
        String text = line.length() > LINE_LIMIT ? line.substring(0, LINE_LIMIT) : line;
        try {
            server.execute(() -> {
                for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                    if (server.getPlayerList().isOp(online.nameAndId())) {
                        online.sendSystemMessage(Component.literal("[Dash] ").withStyle(ChatFormatting.AQUA)
                                .append(Component.literal(text).withStyle(ChatFormatting.YELLOW)));
                    }
                }
            });
        } catch (RuntimeException ex) {
            FabricDash.LOGGER.warn("Login alert could not be sent in game: {}", ex.getMessage());
        }
    }
}
