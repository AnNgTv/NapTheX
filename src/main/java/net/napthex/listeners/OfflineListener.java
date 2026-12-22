package net.napthex.listeners;

import net.napthex.NapTheX;
import net.napthex.api.Card;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class OfflineListener implements Listener {
    private final File file;
    private final FileConfiguration data;

    public OfflineListener() {
        file = new File(NapTheX.getInstance().getDataFolder(), "offline.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException e) { e.printStackTrace(); }
        }
        data = YamlConfiguration.loadConfiguration(file);
        migrateLegacyEntries();
    }

    public void add(Card card) {
        List<String> entries = data.getStringList(card.player());
        // Only retain the approved amount and card type. Never persist PIN or serial.
        String transactionId = card.transID() == null ? "" : card.transID();
        if (!transactionId.matches("[A-Za-z0-9_-]{1,120}")) transactionId = "";
        entries.add(card.cardPrice() + "|" + card.cardType() + "|" + transactionId + "|" + card.internalID());
        data.set(card.player(), entries);
        save();
    }

    private void migrateLegacyEntries() {
        for (String playerName : new ArrayList<>(data.getKeys(false))) {
            List<String> safeEntries = new ArrayList<>();
            int entryIndex = 0;
            for (String entry : data.getStringList(playerName)) {
                int stableIndex = entryIndex++;
                String[] parts = entry.split("\\|", -1);
                if (parts.length >= 2) {
                    try {
                        int amount = Integer.parseInt(parts[0]);
                        if (amount > 0) {
                            String transactionId = parts.length >= 3 ? parts[2] : "";
                            if (!transactionId.matches("[A-Za-z0-9_-]{1,120}")) transactionId = "";
                            String internalId = parts.length >= 4 ? parts[3] : "";
                            if (!internalId.matches("[A-Za-z0-9_-]{1,120}")) {
                                internalId = UUID.nameUUIDFromBytes((playerName + "|" + entry + "|" + stableIndex)
                                        .getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
                            }
                            safeEntries.add(amount + "|" + parts[1] + "|" + transactionId + "|" + internalId);
                        }
                    } catch (NumberFormatException ignored) { }
                }
            }
            data.set(playerName, safeEntries.isEmpty() ? null : safeEntries);
        }
        save();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        List<String> entries = data.getStringList(player.getName());
        if (entries.isEmpty()) return;
        for (String entry : entries) {
            String[] parts = entry.split("\\|", -1);
            if (parts.length < 2) continue;
            try {
                int amount = Integer.parseInt(parts[0]);
                if (amount <= 0) continue;
                String transactionId = parts.length >= 3 ? parts[2] : "0";
                String internalId = parts.length >= 4 ? parts[3] : "";
                Card card = new Card().player(player.getName()).cardPrice(amount)
                        .cardType(parts[1]).transID(transactionId).internalID(internalId);
                Bukkit.getScheduler().runTaskLater(NapTheX.getInstance(), () -> {
                    if (!player.isOnline()) return;
                    NapTheX.getInstance().getQueueCardStatus().chargeSuccess(player, card, () -> {
                        List<String> remaining = data.getStringList(player.getName());
                        remaining.remove(entry);
                        data.set(player.getName(), remaining.isEmpty() ? null : remaining);
                        save();
                    });
                }, 20L);
            } catch (NumberFormatException ignored) { }
        }
    }

    private void save() {
        try { data.save(file); } catch (IOException e) { e.printStackTrace(); }
    }
}
