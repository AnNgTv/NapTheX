package net.napthex.integration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.napthex.NapTheX;
import net.napthex.config.Config;
import net.napthex.utils.Task;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Minecraft-to-NIGHTMARE SePay order bridge. All payment verification stays on the backend. */
public final class SePayBankPayment {
    private SePayBankPayment() { }

    public static void createOrder(Player player, int amount, String destination) {
        if (player == null || !player.isOnline()) return;
        if (!Config.backendSyncEnabled() || Config.backendSyncUrl().isEmpty() || Config.backendSyncKey().isEmpty()) {
            player.sendMessage("§cThanh toán SePay chưa được kết nối với backend NIGHTMARE.");
            return;
        }
        if (!"wallet".equals(destination) && !"points".equals(destination)) {
            player.sendMessage("§cPhương thức nạp không hợp lệ.");
            return;
        }
        final String username = player.getName();
        player.sendMessage("§eĐang tạo đơn thanh toán SePay...");
        Task.async(() -> {
            try {
                JsonObject request = new JsonObject();
                request.addProperty("username", username);
                request.addProperty("amount", amount);
                request.addProperty("destination", destination);
                JsonObject response = request("POST", "/internal/plugin/payments/orders", request);
                if (!"success".equals(response.get("status").getAsString())) {
                    String message = response.has("message") ? response.get("message").getAsString() : "Không tạo được đơn.";
                    send(username, "§c" + message);
                    return;
                }
                JsonObject order = response.getAsJsonObject("order");
                String id = order.get("id").getAsString();
                String paymentCode = order.get("paymentCode").getAsString();
                String qrUrl = order.get("qrUrl").getAsString();
                int points = order.get("totalPoints").getAsInt();
                send(username, "§aĐã tạo đơn thanh toán NIGHTMARE.");
                send(username, "§eSố tiền: §f" + amount + "đ §7| §eMã: §f" + paymentCode);
                send(username, "§ePhần thưởng dự kiến: §f" + points + " Point");
                send(username, "§eNội dung chuyển khoản: §b" + paymentCode);
                TextComponent qr = new TextComponent("§b§l[MỞ MÃ QR SEPAY]");
                qr.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, qrUrl));
                Task.sync(() -> {
                    Player online = Bukkit.getPlayerExact(username);
                    if (online != null) online.spigot().sendMessage(qr);
                });
                watchOrder(username, id, destination);
            } catch (Exception ex) {
                String detail = ex.getMessage();
                if (detail == null || detail.trim().isEmpty()) detail = ex.getClass().getSimpleName();
                NapTheX.getInstance().getLogger().warning("[NapTheX] SePay order creation failed: " +
                        ex.getClass().getSimpleName() + ": " + detail);
                send(username, "§cKhông tạo được đơn SePay: §f" + safePlayerMessage(detail));
            }
        });
    }

    private static void watchOrder(String username, String id, String destination) {
        pollOrder(username, id, destination, 0, false);
    }

    // Schedule each HTTPS poll independently. Never park an async worker with Thread.sleep.
    private static void pollOrder(String username, String id, String destination,
                                  int attempt, boolean paymentAnnounced) {
        if (attempt >= 360) {
            send(username, "§eĐơn vẫn có thể được xử lý trên backend. Kiểm tra lịch sử giao dịch trên website NIGHTMARE.");
            return;
        }
        Task.async(() -> {
            boolean announced = paymentAnnounced;
            try {
                JsonObject response = request("GET", "/internal/plugin/payments/orders/" + id, null);
                if ("success".equals(response.get("status").getAsString())) {
                    JsonObject order = response.getAsJsonObject("order");
                    String status = order.get("status").getAsString();
                    if ("expired".equals(status)) {
                        send(username, "§cĐơn thanh toán đã hết hạn. Nếu đã chuyển tiền, liên hệ staff để đối soát.");
                        return;
                    }
                    if ("needs_review".equals(status)) {
                        send(username, "§cGiao dịch cần staff kiểm tra và đối soát. Vui lòng liên hệ hỗ trợ.");
                        return;
                    }
                    if ("paid".equals(status) && !announced) {
                        announced = true;
                        send(username, "§aSePay đã xác nhận tiền. Đang xử lý phần thưởng...");
                    }
                    if ("fulfilled".equals(status)) {
                        if ("wallet".equals(destination)) {
                            send(username, "§aĐã nạp tiền vào ví NIGHTMARE thành công. Dùng website để đổi sang Point khi cần.");
                        } else {
                            send(username, "§aĐã hoàn tất nạp Point vào Minecraft!");
                        }
                        return;
                    }
                }
            } catch (Exception ex) {
                NapTheX.getInstance().getLogger().warning("[NapTheX] SePay status check temporarily failed.");
            }
            pollOrder(username, id, destination, attempt + 1, announced);
        }, 100);
    }

    private static JsonObject request(String method, String path, JsonObject body) throws Exception {
        String base = Config.backendSyncUrl();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        URL url = new URL(base + path);
        if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IllegalArgumentException("HTTPS required");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("X-Plugin-Key", Config.backendSyncKey());
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new IllegalStateException("Empty backend response");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            try (InputStream in = stream) {
                while ((read = in.read(buffer)) != -1) output.write(buffer, 0, read);
            }
            JsonObject json = new JsonParser().parse(new String(output.toByteArray(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (status < 200 || status >= 300) {
                String message = json.has("message") && !json.get("message").isJsonNull()
                        ? json.get("message").getAsString() : "Backend returned HTTP " + status;
                throw new IllegalStateException("HTTP " + status + ": " + message);
            }
            return json;
        } finally {
            connection.disconnect();
        }
    }

    private static String safePlayerMessage(String detail) {
        String value = detail == null ? "Lỗi không xác định." : detail;
        // Do not echo technical internals or credentials into public chat.
        if (value.length() > 180 || value.toLowerCase().contains("sql") ||
                value.toLowerCase().contains("database") || value.toLowerCase().contains("secret") ||
                value.toLowerCase().contains("token")) {
            return "Backend từ chối yêu cầu hoặc đang gặp sự cố. Kiểm tra console để biết chi tiết.";
        }
        return value;
    }

    private static void send(String username, String message) {
        Task.sync(() -> {
            Player player = Bukkit.getPlayerExact(username);
            if (player != null) player.sendMessage(message);
        });
    }
}
