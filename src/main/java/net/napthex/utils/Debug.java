package net.napthex.utils;

import net.napthex.NapTheX;
import net.napthex.api.Card;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;

public final class Debug {
    private Debug() {
    }

    public static void write(String msg) {
        String safeMessage = msg == null ? "" : msg.trim();
        Date date = new Date();
        SimpleDateFormat format = new SimpleDateFormat("HH:mm:ss dd/MM/yyyy");
        File file = new File(NapTheX.getInstance().getDataFolder(), "debug.txt");
        if (!file.getParentFile().exists() && !file.getParentFile().mkdirs()) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Could not create debug directory.");
            return;
        }
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file, true))) {
            writer.append("[").append(format.format(date)).append("] ").append(safeMessage);
            writer.newLine();
        } catch (IOException ex) {
            NapTheX.getInstance().getLogger().warning("[NapTheX] Could not write debug log: "
                    + ex.getClass().getSimpleName());
        }
    }

    public static void write(String msg, Card card) {
        // Never persist card PIN or serial. These are payment credentials.
        String safeMessage = String.format(
                "%s (Player: %s, Type: %s, Price: %d, CardData: [REDACTED], TransID: %s, InternalID: %s)",
                msg == null ? "" : msg.trim(),
                card.player(), card.cardType(), card.cardPrice(),
                card.transID(), card.internalID());
        write(safeMessage);
        NapTheX.getInstance().getLogger().info(safeMessage);
    }
}
