package net.napthex.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.api.CardPrice;
import net.napthex.api.NapTheXAPI;
import net.napthex.config.Config;
import net.napthex.config.Language;
import net.napthex.utils.Debug;
import net.napthex.utils.Task;
import net.napthex.utils.Utils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.net.URLEncoder;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class TSTI {
    private static final ConcurrentMap<String, Long> transactionsInSystem = new ConcurrentHashMap<>();

    private TSTI() {
    }

    public static void processCard(Player player, Card card) {
        if (card == null || player == null) return;

        if (card.cardPrice() <= 0 || card.cardType().isEmpty()
                || card.SERIAL().isEmpty() || card.PIN().isEmpty()) {
            send(player, Language.get("nap_the_that_bai") + " (Thông tin thẻ không hợp lệ)");
            NapTheXAPI.removePromptCard(player);
            return;
        }

        if (Config.debug()) {
            Debug.write("Submitting card transaction", card);
        }

        send(player, Language.get("nap_the_dang_xu_ly"));

        JsonObject response = requestCardTransaction(
                Config.APIKey(), Config.APISecret(), card.cardType(),
                card.cardPrice(), card.SERIAL(), card.PIN());

        if (Config.debug()) {
            Debug.write("Card provider response received: " + (response == null ? "empty" : "JSON"), card);
        }

        if (response == null || !response.has("status") || response.get("status").isJsonNull()) {
            send(player, Language.get("nap_the_that_bai") + " (Không nhận được phản hồi hợp lệ)");
            NapTheXAPI.removePromptCard(player);
            return;
        }

        String status;
        try {
            status = response.get("status").getAsString();
        } catch (RuntimeException ex) {
            send(player, Language.get("nap_the_that_bai") + " (Trạng thái phản hồi không hợp lệ)");
            NapTheXAPI.removePromptCard(player);
            return;
        }

        // Only an explicit provider acceptance may enter the status queue.
        if (!"00".equals(status)) {
            String message = response.has("msg") && !response.get("msg").isJsonNull()
                    ? response.get("msg").getAsString() : "Nhà cung cấp từ chối giao dịch.";
            send(player, Language.get("nap_the_that_bai") + " " + message);
            NapTheXAPI.removePromptCard(player);
            return;
        }

        JsonElement transactionElement = response.get("transaction_id");
        if (transactionElement == null || transactionElement.isJsonNull()) {
            send(player, Language.get("nap_the_that_bai") + " (Thiếu mã giao dịch)");
            NapTheX.getInstance().getLogger().warning("[NapTheX] Provider accepted a card but omitted transaction_id; manual reconciliation is required.");
            NapTheXAPI.removePromptCard(player);
            return;
        }

        String transId = transactionElement.getAsString().trim();
        if (!transId.matches("[A-Za-z0-9_-]{1,120}")) {
            send(player, Language.get("nap_the_that_bai") + " (Mã giao dịch không hợp lệ)");
            NapTheX.getInstance().getLogger().warning("[NapTheX] Provider returned an invalid transaction id.");
            NapTheXAPI.removePromptCard(player);
            return;
        }

        Long previous = transactionsInSystem.putIfAbsent(transId, System.currentTimeMillis());
        if (previous != null) {
            send(player, Language.get("nap_the_that_bai") + " (Giao dịch trùng lặp)");
            NapTheXAPI.removePromptCard(player);
            return;
        }

        card.transID(transId);
        String randomMD5 = response.has("randomMD5") && !response.get("randomMD5").isJsonNull()
                ? response.get("randomMD5").getAsString() : Utils.randomMD5();

        Task.sync(() -> Bukkit.getPluginManager().callEvent(
                new net.napthex.event.PlayerCardProcessEvent(
                        player, card.SERIAL(), card.PIN(), card.cardType(),
                        card.cardPrice(), randomMD5, System.currentTimeMillis())));

        NapTheXAPI.removePromptCard(player);
        NapTheX.getInstance().getQueueCardStatus().addQueue(card);
    }

    private static JsonObject requestCardTransaction(String apiKey, String apiSecret,
                                                       String type, int amount,
                                                       String serial, String pin) {
        if (apiKey == null || apiKey.trim().isEmpty()
                || apiSecret == null || apiSecret.trim().isEmpty()) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Card provider credentials are not configured.");
            return null;
        }

        String url;
        try {
            String endpoint = "https://vnpt.thesieutoc.net/API/transaction";
            if (Config.customURL()) {
                endpoint = Config.customURLValue();
                if (endpoint == null || !endpoint.trim().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
                    NapTheX.getInstance().getLogger().warning("[NapTheX] Custom card API URL must use HTTPS.");
                    return null;
                }
            }

            String randomMD5 = Utils.randomMD5();
            String encodedKey = URLEncoder.encode(apiKey, "UTF-8");
            String encodedSecret = URLEncoder.encode(apiSecret, "UTF-8");
            String encodedPin = URLEncoder.encode(pin, "UTF-8");
            String encodedSerial = URLEncoder.encode(serial, "UTF-8");
            String encodedType = URLEncoder.encode(type, "UTF-8");
            String priceId = String.valueOf(CardPrice.getPrice(amount).getId());

            if (Config.customURL()) {
                url = java.text.MessageFormat.format(endpoint,
                        encodedKey, encodedSecret, encodedPin, encodedSerial,
                        encodedType, URLEncoder.encode(String.valueOf(amount), "UTF-8"),
                        URLEncoder.encode(randomMD5, "UTF-8"));
            } else {
                url = endpoint + "?APIkey=" + encodedKey
                        + "&APIsecret=" + encodedSecret
                        + "&mathe=" + encodedPin
                        + "&seri=" + encodedSerial
                        + "&type=" + encodedType
                        + "&menhgia=" + URLEncoder.encode(priceId, "UTF-8");
            }

            JsonObject json = Utils.fetchJsonResponse(url);
            if (json != null) json.addProperty("randomMD5", randomMD5);
            return json;
        } catch (Exception ex) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Could not prepare the card provider request: "
                    + ex.getClass().getSimpleName());
            return null;
        }
    }
    private static void send(Player player, String message) {
        Task.sync(() -> {
            if (player.isOnline()) player.sendMessage(message);
        });
    }
}
