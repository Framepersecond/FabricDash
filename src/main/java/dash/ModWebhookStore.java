package dash;

import dash.rotation.WebhookStore;

import java.util.ArrayList;
import java.util.List;

/** Mod adapter of the rotation page's webhook list: reads and rewrites the entries of {@link DiscordWebhookManager}. */
final class ModWebhookStore implements WebhookStore {
    static final ModWebhookStore INSTANCE = new ModWebhookStore();

    private ModWebhookStore() {
    }

    @Override
    public List<Hook> list() {
        DiscordWebhookManager manager = FabricDash.getDiscordWebhookManager();
        List<Hook> hooks = new ArrayList<>();
        if (manager != null) {
            for (DiscordWebhookManager.WebhookEntry entry : manager.getWebhooks()) {
                hooks.add(new Hook(entry.url(), List.copyOf(entry.events())));
            }
        }
        return hooks;
    }

    @Override
    public synchronized boolean replaceUrl(int index, String newUrl) {
        DiscordWebhookManager manager = FabricDash.getDiscordWebhookManager();
        if (manager == null) {
            return false;
        }
        List<DiscordWebhookManager.WebhookEntry> entries = new ArrayList<>(manager.getWebhooks());
        if (index < 0 || index >= entries.size()) {
            return false;
        }
        entries.set(index, new DiscordWebhookManager.WebhookEntry(newUrl, entries.get(index).events()));
        try {
            manager.saveWebhooks(entries);
        } catch (RuntimeException ex) {
            return false;
        }
        return manager.getWebhooks().size() == entries.size() && manager.getWebhooks().get(index).url().equals(newUrl);
    }
}
