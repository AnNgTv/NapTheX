package net.napthex.api;

import net.napthex.internal.TSTI;
import org.bukkit.entity.Player;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class NapTheXAPI {
    private static final ConcurrentMap<String, Card> promptCard = new ConcurrentHashMap<>();

    private NapTheXAPI() {
    }

    public static void processCard(Player player, Card card) {
        TSTI.processCard(player, card);
    }

    public static Card getPromptCard(Player player) {
        String uuid = player.getUniqueId().toString();
        Card current = promptCard.get(uuid);
        if (current != null) return current;

        Card created = new Card().player(player.getName());
        Card previous = promptCard.putIfAbsent(uuid, created);
        return previous == null ? created : previous;
    }

    public static void updatePromptCard(Player player, Card card) {
        if (player != null && card != null) {
            promptCard.put(player.getUniqueId().toString(), card);
        }
    }

    public static void removePromptCard(Player player) {
        if (player != null) promptCard.remove(player.getUniqueId().toString());
    }
}
