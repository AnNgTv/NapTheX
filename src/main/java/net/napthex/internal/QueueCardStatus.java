package net.napthex.internal;

import com.google.gson.JsonObject;
import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.config.Config;
import net.napthex.config.Language;
import net.napthex.utils.Debug;
import net.napthex.integration.BackendSync;
import net.napthex.utils.Task;
import net.napthex.utils.Utils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.net.URLEncoder;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

public class QueueCardStatus {
    private final LinkedBlockingQueue<Card> queue = new LinkedBlockingQueue<>();
    private final Set<String> uniqueCards = ConcurrentHashMap.newKeySet();
    private volatile boolean isInit = false;

    public void addQueue(Card card) {
        if (card == null || !Config.callBack() || Config.customURL()) return;
        if (uniqueCards.add(card.internalID())) {
            card.setProcessCooldown(System.currentTimeMillis() + 10000L);
            queue.offer(card);
            if (Config.debug()) Debug.write("Added accepted card to status queue", card);
        }
    }

    public void shutdown() {
        isInit = false;
        queue.clear();
        uniqueCards.clear();
    }

    public void init() {
        if (isInit || !Config.callBack() || Config.customURL()) return;
        isInit = true;
        Task.async(() -> {
            while (isInit && !Thread.currentThread().isInterrupted()) {
                Card currentCard = null;
                try {
                    currentCard = queue.poll();
                    if (currentCard == null) {
                        Thread.sleep(1000L);
                        continue;
                    }

                    if (currentCard.getProcessCooldown() > System.currentTimeMillis()) {
                        queue.offer(currentCard);
                        Thread.sleep(500L);
                        continue;
                    }

                    currentCard.setProcessCooldown(System.currentTimeMillis() + 10000L);
                    JsonObject response = fetchCardStatus(
                            Config.APIKey(), Config.APISecret(), currentCard.transID());

                    if (response == null || !response.has("status") || response.get("status").isJsonNull()) {
                        queue.offer(currentCard);
                        Thread.sleep(1000L);
                        continue;
                    }

                    String status = response.get("status").getAsString();
                    if ("-9".equals(status)) {
                        if (currentCard.retry() >= 30) {
                            final Card timedOut = currentCard;
                            uniqueCards.remove(timedOut.internalID());
                            Task.sync(() -> {
                                Player online = Bukkit.getPlayerExact(timedOut.player());
                                if (online != null) {
                                    online.sendMessage("§cKhông thể xác minh trạng thái thẻ sau nhiều lần kiểm tra. Vui lòng liên hệ quản trị viên và cung cấp mã giao dịch.");
                                }
                            });
                        } else {
                            currentCard.retry(currentCard.retry() + 1);
                            queue.offer(currentCard);
                        }
                        continue;
                    }

                    if ("-10".equals(status)) {
                        final Card rejected = currentCard;
                        uniqueCards.remove(rejected.internalID());
                        Task.sync(() -> {
                            Player online = Bukkit.getPlayerExact(rejected.player());
                            if (online != null) online.sendMessage(Language.get("nap_the_that_bai"));
                        });
                        continue;
                    }

                    if ("00".equals(status)) {
                        if (currentCard.cardPrice() <= 0) {
                            Bukkit.getLogger().warning("[NapTheX] Approved card has no valid amount; manual review is required.");
                            uniqueCards.remove(currentCard.internalID());
                            continue;
                        }

                        final Card approved = currentCard;
                        Task.sync(() -> {
                            Player online = Bukkit.getPlayerExact(approved.player());
                            if (online == null) {
                                NapTheX.getInstance().getOffline().add(approved);
                            } else {
                                online.sendMessage(java.text.MessageFormat.format(
                                        Language.get("nap_the_thanh_cong"), approved.cardPrice()));
                                chargeSuccess(online, approved);
                            }
                        });
                        uniqueCards.remove(approved.internalID());
                        continue;
                    }

                    // Unknown states are pending, not successful. Keep checking them.
                    queue.offer(currentCard);
                    Thread.sleep(1000L);
                } catch (InterruptedException ex) {
                    if (currentCard != null) queue.offer(currentCard);
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception ex) {
                    // Do not silently lose a transaction on a temporary API/database error.
                    if (currentCard != null) queue.offer(currentCard);
                    Bukkit.getLogger().warning("[NapTheX] Card status check failed: "
                            + ex.getClass().getSimpleName());
                    try {
                        Thread.sleep(2000L);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        });
    }

    public void chargeSuccess(Player player, Card card) {
        chargeSuccess(player, card, null);
    }

    public void chargeSuccess(Player player, Card card, Runnable afterDispatch) {
        List<String> commands = NapTheX.getInstance().getConfig()
                .getStringList("card.command." + card.cardPrice());
        if (commands.isEmpty()) {
            Bukkit.getLogger().warning("[NapTheX] No rewards configured for price: " + card.cardPrice());
        }
        Task.sync(() -> {
            for (String cmd : commands) Utils.dispatchCommand(player, cmd);
            // Send only after the reward command batch has been dispatched on the server thread.
            BackendSync.sync(player, card);
            if (afterDispatch != null) afterDispatch.run();
        });

        if (NapTheX.getDatabase() != null) {
            NapTheX.getDatabase().writeLog(player, card);
            int totalCharged = NapTheX.getDatabase().getPlayerTotalCharged(player);
            Task.sync(() -> Bukkit.getPluginManager().callEvent(
                    new net.napthex.event.PlayerCardChargedEvent(
                            player, card.cardType(), card.cardPrice(), totalCharged)));
        }
        card.callbackMessage("thanh cong");
    }

    private JsonObject fetchCardStatus(String apiKey, String apiSecret, String transId) {
        if (apiKey == null || apiKey.trim().isEmpty()
                || apiSecret == null || apiSecret.trim().isEmpty()
                || transId == null || !transId.matches("[A-Za-z0-9_-]{1,120}")) {
            return null;
        }
        try {
            String url = "https://thesieutoc.net/API/get_status_card.php?APIkey="
                    + URLEncoder.encode(apiKey, "UTF-8")
                    + "&APIsecret=" + URLEncoder.encode(apiSecret, "UTF-8")
                    + "&transaction_id=" + URLEncoder.encode(transId, "UTF-8");
            return Utils.fetchJsonResponse(url);
        } catch (Exception ex) {
            Bukkit.getLogger().warning("[NapTheX] Could not prepare card status request: "
                    + ex.getClass().getSimpleName());
            return null;
        }
    }
}
