package net.napthex.integration;

import com.google.gson.JsonObject;
import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.config.Config;
import net.napthex.utils.Task;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Durable, retrying delivery of approved recharge metadata to NIGHTMARE.
 * PINs and serials are intentionally never copied into this outbox.
 */
public final class BackendSync {
    private static final Object LOCK = new Object();
    private static final String FILE_NAME = "backend-sync-queue.yml";
    private static volatile boolean running;
    private static File file;
    private static YamlConfiguration queue;

    private BackendSync() { }

    public static void start() {
        synchronized (LOCK) {
            file = new File(NapTheX.getInstance().getDataFolder(), FILE_NAME);
            queue = YamlConfiguration.loadConfiguration(file);
            running = true;
        }
        Task.async(() -> {
            while (running && NapTheX.getInstance() != null) {
                try {
                    deliverNext();
                    Thread.sleep(30000L);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception ex) {
                    NapTheX.getInstance().getLogger().warning("[NapTheX] Backend outbox worker failed: "
                            + ex.getClass().getSimpleName());
                    try { Thread.sleep(30000L); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        });
    }

    public static void stop() {
        running = false;
    }

    public static void sync(org.bukkit.entity.Player player, Card card) {
        if (player == null || card == null || !Config.backendSyncEnabled()) return;
        String baseUrl = Config.backendSyncUrl();
        String sharedKey = Config.backendSyncKey();
        if (baseUrl.isEmpty() || sharedKey.isEmpty()) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync is enabled but URL/shared-key is missing.");
            return;
        }
        String requestId;
        try { requestId = requestId(card); }
        catch (Exception ex) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Cannot create stable recharge ID.");
            return;
        }
        synchronized (LOCK) {
            if (queue == null) {
                NapTheX.getInstance().getLogger().warning("[NapTheX] Backend outbox is not initialized; recharge was not queued.");
                return;
            }
            String path = "items." + requestId;
            if (queue.contains(path)) return;
            queue.set(path + ".username", player.getName());
            queue.set(path + ".telco", card.cardType());
            queue.set(path + ".amount", card.cardPrice());
            queue.set(path + ".transaction_id", card.transID() == null ? "" : card.transID());
            saveQueue();
        }
    }

    private static void deliverNext() throws Exception {
        if (!Config.backendSyncEnabled()) return;
        String id = null;
        JsonObject payload = null;
        synchronized (LOCK) {
            if (queue == null) return;
            for (String candidate : queue.getConfigurationSection("items") == null
                    ? new ArrayList<String>() : queue.getConfigurationSection("items").getKeys(false)) {
                id = candidate;
                String path = "items." + id;
                payload = new JsonObject();
                payload.addProperty("request_id", id);
                payload.addProperty("username", queue.getString(path + ".username", ""));
                payload.addProperty("telco", queue.getString(path + ".telco", ""));
                payload.addProperty("amount", queue.getInt(path + ".amount", 0));
                payload.addProperty("transaction_id", queue.getString(path + ".transaction_id", ""));
                break;
            }
        }
        if (id == null || payload == null) return;
        String baseUrl = Config.backendSyncUrl();
        String sharedKey = Config.backendSyncKey();
        if (baseUrl.isEmpty() || sharedKey.isEmpty()) return;
        URL base = new URL(baseUrl);
        if (!"https".equalsIgnoreCase(base.getProtocol())) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync requires HTTPS.");
            return;
        }
        String origin = base.toExternalForm();
        while (origin.endsWith("/")) origin = origin.substring(0, origin.length() - 1);
        URL endpoint = new URL(origin + "/internal/plugin/napthex/recharges");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) endpoint.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("X-Plugin-Key", sharedKey);
            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream output = connection.getOutputStream()) { output.write(body); }
            int status = connection.getResponseCode();
            if (status >= 200 && status < 300) {
                synchronized (LOCK) {
                    queue.set("items." + id, null);
                    saveQueue();
                }
                NapTheX.getInstance().getLogger().info("[NapTheX] Recharge " + id + " synced to NIGHTMARE.");
            } else {
                NapTheX.getInstance().getLogger().warning("[NapTheX] Backend sync pending for " + id
                        + " (HTTP " + status + "); it will retry.");
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void saveQueue() {
        try { queue.save(file); }
        catch (Exception ex) {
            NapTheX.getInstance().getLogger().severe("[NapTheX] Could not persist backend sync queue: "
                    + ex.getClass().getSimpleName());
        }
    }

    private static String requestId(Card card) throws Exception {
        String transactionId = card.transID();
        if (transactionId == null || transactionId.trim().isEmpty() || "0".equals(transactionId)) {
            transactionId = card.internalID();
        }
        String seed = card.player() + "|" + card.cardType() + "|" + card.cardPrice() + "|" + transactionId;
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(seed.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder("napthex_");
        for (byte value : digest) hex.append(String.format("%02x", value & 0xff));
        return hex.toString();
    }
}
