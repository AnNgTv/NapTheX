package net.napthex.database.a;

import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.database.DatabaseType;
import net.napthex.utils.Transaction;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class Flatfile implements DatabaseType {
    private final File file;
    private final FileConfiguration config;

    public Flatfile() {
        file = new File(NapTheX.getInstance().getDataFolder(), "naptheomoc.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException e) { e.printStackTrace(); }
        }
        config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection logs = config.getConfigurationSection("logs");
        if (logs != null) {
            for (String key : logs.getKeys(false)) {
                config.set("logs." + key + ".serial", null);
                config.set("logs." + key + ".pin", null);
            }
            save();
        }
    }

    @Override
    public void writeLog(Player player, Card card) {
        String path = "logs." + System.currentTimeMillis() + "-" + player.getUniqueId().toString().substring(0, 8);
        config.set(path + ".player", player.getName());
        config.set(path + ".amount", card.cardPrice());
        config.set(path + ".type", card.cardType());
        config.set(path + ".status", "SUCCESS");
        config.set(path + ".date", System.currentTimeMillis());
        save();
    }

    @Override
    public int getPlayerTotalCharged(Player player) {
        int total = 0;
        ConfigurationSection logs = config.getConfigurationSection("logs");
        if (logs == null) return 0;
        for (String key : logs.getKeys(false)) {
            if (player.getName().equalsIgnoreCase(config.getString("logs." + key + ".player", ""))) {
                total += config.getInt("logs." + key + ".amount");
            }
        }
        return total;
    }

    @Override
    public List<Transaction> transactions() {
        List<Transaction> list = new ArrayList<>();
        ConfigurationSection logs = config.getConfigurationSection("logs");
        if (logs == null) return list;
        for (String key : logs.getKeys(false)) {
            list.add(new Transaction(config.getString("logs." + key + ".player"),
                    config.getInt("logs." + key + ".amount"),
                    new Date(config.getLong("logs." + key + ".date"))));
        }
        return list;
    }

    @Override
    public List<Transaction> transactions(Date start, Date end) {
        List<Transaction> list = new ArrayList<>();
        for (Transaction transaction : transactions()) {
            Date date = transaction.getDate();
            if (date != null && !date.before(start) && !date.after(end)) list.add(transaction);
        }
        return list;
    }

    @Override
    public void disable() { save(); }

    private void save() {
        try { config.save(file); } catch (IOException e) { e.printStackTrace(); }
    }
}
