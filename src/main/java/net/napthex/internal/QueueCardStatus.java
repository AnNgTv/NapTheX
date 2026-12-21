package net.napthex.internal;

import com.google.gson.JsonObject;
import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.config.Config;
import net.napthex.config.Language;
import net.napthex.utils.Debug;
import net.napthex.utils.Task;
import net.napthex.utils.Utils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.text.MessageFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

public class QueueCardStatus {
    private final LinkedBlockingQueue<Card> queue = new LinkedBlockingQueue<>();
    private final Set<String> uniqueCards = ConcurrentHashMap.newKeySet();
    private volatile boolean isInit = false;

    public void addQueue(Card card) {
        if (!Config.callBack() || Config.customURL()) return;
        if (uniqueCards.add(card.internalID())) {
            card.setProcessCooldown(System.currentTimeMillis() + 10000L);
            queue.offer(card);
            if (Config.debug()) Debug.write("Add card to queue waiting for results", card);
        }
    }

    public void init() {
        if (isInit || !Config.callBack() || Config.customURL()) return;
        isInit = true;
        Task.async(() -> {
            while (isInit && !Thread.currentThread().isInterrupted()) {
                try {
                    Card card = queue.poll();
                    if (card == null) {
                        Thread.sleep(1000);
                        continue;
                    }
                    if (card.getProcessCooldown() > System.currentTimeMillis()) {
                        queue.offer(card);
                        Thread.sleep(1000);
                        continue;
                    }
                    card.setProcessCooldown(System.currentTimeMillis() + 10000L);
                    JsonObject response = fetchCardStatus(Config.APIKey(), Config.APISecret(), card.transID());
                    if (response == null || !response.has("status")) {
                        queue.offer(card);
                        continue;
                    }
                    String status = response.get("status").getAsString();
                    if ("-9".equals(status)) {
                        if (card.retry() >= 30) uniqueCards.remove(card.internalID());
                        else {
                            card.retry(card.retry() + 1);
                            queue.offer(card);
                        }
                        continue;
                    }
                    if ("-10".equals(status)) {
                        Player online = Bukkit.getPlayerExact(card.player());
                        if (online != null) online.sendMessage(Language.get("nap_the_that_bai"));
                        card.callbackMessage("that bai");
                        uniqueCards.remove(card.internalID());
                        continue;
                    }
                    if ("00".equals(status)) {
                        if (card.cardPrice() <= 0) {
                            Bukkit.getLogger().warning("[NapTheX] Approved card has no valid amount.");
                            uniqueCards.remove(card.internalID());
                            continue;
                        }
                        Player online = Bukkit.getPlayerExact(card.player());
                        if (online == null) {
                            NapTheX.getInstance().getOffline().add(card);
                        } else {
                            online.sendMessage(MessageFormat.format(Language.get("nap_the_thanh_cong"), card.cardPrice()));
                            chargeSuccess(online, card);
                        }
                        uniqueCards.remove(card.internalID());
                    } else {
                        queue.offer(card);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (Exception ex) {
                    Bukkit.getLogger().warning("[NapTheX] Card status check failed: " + ex.getClass().getSimpleName());
                }
            }
        }, 0, 20);
    }

    public void chargeSuccess(Player player, Card card) {
        List<String> commands = NapTheX.getInstance().getConfig().getStringList("card.command." + card.cardPrice());
        if (commands.isEmpty()) {
            Bukkit.getLogger().warning("[NapTheX] No rewards configured for price: " + card.cardPrice());
        } else {
            Task.sync(() -> {
                for (String cmd : commands) Utils.dispatchCommand(player, cmd);
            });
        }
        if (NapTheX.getDatabase() != null) {
            NapTheX.getDatabase().writeLog(player, card);
            int totalCharged = NapTheX.getDatabase().getPlayerTotalCharged(player);
            Task.sync(() -> Bukkit.getPluginManager().callEvent(
                    new net.napthex.event.PlayerCardChargedEvent(player, card.cardType(), card.cardPrice(), totalCharged)));
        }
        card.callbackMessage("thanh cong");
    }

    private JsonObject fetchCardStatus(String apiKey, String apiSecret, String transId) {
        String url = MessageFormat.format(
                "https://thesieutoc.net/API/get_status_card.php?APIkey={0}&APIsecret={1}&transaction_id={2}",
                apiKey, apiSecret, transId);
        return Utils.fetchJsonResponse(url);
    }
}
