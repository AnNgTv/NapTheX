package net.napthex.integration;

import com.google.gson.JsonObject;
import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.config.Config;
import net.napthex.utils.Task;
import org.bukkit.entity.Player;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Sends already-approved NapTheX transactions to the NIGHTMARE backend.
 * This never sends card PINs or serial numbers.
 */
public final class BackendSync {
    private BackendSync() { }

    public static void sync(Player player, Card card) {
        if (player == null || card == null || !Config.backendSyncEnabled()) return;
        final String baseUrl = Config.backendSyncUrl();
        final String sharedKey = Config.backendSyncKey();
        if (baseUrl.isEmpty() || sharedKey.isEmpty()) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync is enabled but URL/shared-key is missing.");
            return;
        }
        Task.async(() -> sendWithRetry(baseUrl, sharedKey, player.getName(), card));
    }

    private static void sendWithRetry(String baseUrl, String sharedKey, String username, Card card) {
        HttpURLConnection connection = null;
        try {
            URL base = new URL(baseUrl);
            if (!"https".equalsIgnoreCase(base.getProtocol())) {
                NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync requires HTTPS.");
                return;
            }
            URL endpoint = new URL(base, "/internal/plugin/napthex/recharges");
            JsonObject payload = new JsonObject();
            payload.addProperty("request_id", requestId(card));
            payload.addProperty("username", username);
            payload.addProperty("telco", card.cardType());
            payload.addProperty("amount", card.cardPrice());
            payload.addProperty("transaction_id", card.transID() == null ? "" : card.transID());
            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);

            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    connection = (HttpURLConnection) endpoint.openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(8000);
                    connection.setReadTimeout(8000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("X-Plugin-Key", sharedKey);
                    connection.setFixedLengthStreamingMode(body.length);
                    try (OutputStream output = connection.getOutputStream()) {
                        output.write(body);
                    }
                    int status = connection.getResponseCode();
                    if (status >= 200 && status < 300) return;
                    if (status >= 400 && status < 500 && status != 429) {
                        NapTheX.getInstance().getLogger().warning("[NapTheX] Backend rejected recharge sync (HTTP " + status + ").");
                        return;
                    }
                    NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync attempt " + attempt + " failed (HTTP " + status + ").");
                } catch (Exception ex) {
                    NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync attempt " + attempt + " failed: "
                            + ex.getClass().getSimpleName());
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                        connection = null;
                    }
                }
                if (attempt < 3) Thread.sleep(attempt * 1500L);
            }
            NapTheX.getInstance().getLogger().severe("[NapTheX] Backend sync failed after 3 attempts. The local recharge remains credited.");
        } catch (Exception ex) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync could not be prepared: " + ex.getClass().getSimpleName());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String requestId(Card card) throws Exception {
        String transactionId = card.transID();
        if (transactionId == null || transactionId.trim().isEmpty() || "0".equals(transactionId)) {
            transactionId = card.internalID();
        }
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(transactionId.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder("napthex_");
        for (byte value : digest) hex.append(String.format("%02x", value & 0xff));
        return hex.toString();
    }
}
