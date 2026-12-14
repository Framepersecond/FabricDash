package dash;

import dash.api.TokenApiBackend;
import dash.mcp.McpPlatform;
import dash.web.StaffPage;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Mod side of the MCP tools (identical in ForgeDash and FabricDash): the server and data folders and the staff tickets. */
public final class ModMcpPlatform implements McpPlatform {

    @Override
    public Path serverRoot() {
        return FabricDash.getServerRootDirectory().toPath().toAbsolutePath().normalize();
    }

    @Override
    public Path panelDataDir() {
        return FabricDash.getDataDir().toAbsolutePath().normalize();
    }

    @Override
    public List<TicketRow> tickets(String status, int limit) {
        List<TicketRow> rows = new ArrayList<>();
        for (StaffPage.TicketSummary item : StaffPage.summaries(FabricDash.getDataDir(), status, limit)) {
            rows.add(new TicketRow(item.id(), item.type(), item.status(), item.priority(), item.author(), item.title(),
                    item.target(), item.createdAt(), item.excerpt()));
        }
        return rows;
    }

    @Override
    public TokenApiBackend.Outcome createTicket(String title, String body, String priority, String player, String author) {
        String message = StaffPage.createDetailed(FabricDash.getDataDir(), title, body, priority, player, author, "other");
        boolean created = message.toLowerCase(Locale.ROOT).contains("created");
        return created ? TokenApiBackend.Outcome.ok("Ticket created.") : TokenApiBackend.Outcome.failed(message);
    }
}
