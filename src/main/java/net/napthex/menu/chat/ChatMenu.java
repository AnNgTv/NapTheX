package net.napthex.menu.chat;

import net.napthex.NapTheX;
import net.napthex.api.Card;
import net.napthex.api.NapTheXAPI;
import net.napthex.config.Language;
import net.napthex.integration.SePayBankPayment;
import net.napthex.utils.Task;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import java.net.URLEncoder;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChatMenu implements Listener {
    private static final Map<UUID, String> cardPrompts = new ConcurrentHashMap<>();
    private static final Map<UUID, String> bankPrompts = new ConcurrentHashMap<>();

    public static void prompt(Player player) {
        cardPrompts.put(player.getUniqueId(), "seri");
        player.sendMessage(Language.get("chat_nhap_seri"));
    }

    public static void setPromptBank(Player player, String destination) {
        if (!NapTheX.getInstance().getConfig().getBoolean("bank-transfer.enable", false)) {
            player.sendMessage("§cNạp ngân hàng hiện đang tắt.");
            return;
        }
        bankPrompts.put(player.getUniqueId(), destination);
        player.sendMessage("§eNhập số tiền muốn nạp. Gõ 'huy' để hủy.");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void chat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (!cardPrompts.containsKey(id) && !bankPrompts.containsKey(id)
                && !event.getMessage().equalsIgnoreCase("huy")) return;

        event.setCancelled(true);
        final String message = event.getMessage();
        Bukkit.getScheduler().runTask(NapTheX.getInstance(), () -> handlePrompt(player, id, message));
    }

    private void handlePrompt(Player player, UUID id, String message) {
        if (!player.isOnline()) return;
        if (message.equalsIgnoreCase("huy")) {
            boolean hadPrompt = cardPrompts.remove(id) != null;
            hadPrompt = bankPrompts.remove(id) != null || hadPrompt;
            if (hadPrompt) {
                NapTheXAPI.removePromptCard(player);
                player.sendMessage(Language.get("nap_the_huy"));
            }
            return;
        }

        if (bankPrompts.containsKey(id)) {
            try {
                int amount = Integer.parseInt(message.trim());
                int maxAmount = NapTheX.getInstance().getConfig()
                        .getInt("bank-transfer.max-amount", 5000000);
                if (amount <= 0 || amount > maxAmount ||
                        !(amount == 10000 || amount == 20000 || amount == 50000 ||
                          amount == 100000 || amount == 200000 || amount == 500000 ||
                          amount == 1000000)) throw new NumberFormatException();
                String destination = bankPrompts.remove(id);
                SePayBankPayment.createOrder(player, amount, destination);
            } catch (NumberFormatException ex) {
                player.sendMessage("§cMệnh giá hỗ trợ: 10k, 20k, 50k, 100k, 200k, 500k, 1.000k.");
                player.sendMessage("§7Nhập lại số tiền hoặc gõ 'huy' để hủy.");
            }
            return;
        }

        String step = cardPrompts.get(id);
        if (step == null) return;
        Card card = NapTheXAPI.getPromptCard(player);
        if (card == null) {
            cardPrompts.remove(id);
            player.sendMessage("§cPhiên nạp thẻ đã hết hạn. Hãy thử lại.");
            return;
        }
        if ("seri".equalsIgnoreCase(step)) {
            if (message.trim().isEmpty() || message.length() > 64) {
                player.sendMessage("§cSerial không hợp lệ. Vui lòng nhập lại.");
                return;
            }
            card.cardSerial(message.trim());
            cardPrompts.put(id, "pin");
            player.sendMessage(Language.get("chat_nhap_pin"));
        } else if ("pin".equalsIgnoreCase(step)) {
            if (message.trim().isEmpty() || message.length() > 64) {
                player.sendMessage("§cMã thẻ không hợp lệ. Vui lòng nhập lại.");
                return;
            }
            card.cardPin(message.trim());
            cardPrompts.remove(id);
            NapTheXAPI.removePromptCard(player);
            player.sendMessage(Language.get("nap_the_dang_xu_ly"));
            Task.async(() -> NapTheXAPI.processCard(player, card));
        }
    }

    private String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException ignored) {
            return value;
        }
    }

    private void showBankInfo(Player player, int amount) {
        FileConfiguration config = NapTheX.getInstance().getConfig();
        String bank = config.getString("bank-transfer.bank-name", "");
        String account = config.getString("bank-transfer.account-number", "");
        String holder = config.getString("bank-transfer.account-holder", "");
        String prefix = config.getString("bank-transfer.content-prefix", "NAP");
        if (bank.isEmpty() || account.isEmpty() || holder.isEmpty()) {
            player.sendMessage("§cQuản trị viên chưa cấu hình đầy đủ thông tin ngân hàng.");
            return;
        }
        String content = prefix + " " + player.getName();
        String template = config.getString("bank-transfer.qr-template", "");
        String qrUrl = template.replace("{bank}", bank)
                .replace("{account}", account)
                .replace("{amount}", String.valueOf(amount))
                .replace("{content}", urlEncode(content))
                .replace("{accountHolder}", urlEncode(holder))
                .replace("{accountName}", urlEncode(holder));

        for (String line : config.getStringList("bank_info")) {
            player.sendMessage(line.replace("{bank}", bank)
                    .replace("{account}", account)
                    .replace("{holder}", holder)
                    .replace("{amount}", String.valueOf(amount))
                    .replace("{content}", content)
                    .replace("{qr_url}", qrUrl));
        }
        if (config.getStringList("bank_info").isEmpty()) {
            player.sendMessage("§eNgân hàng: §f" + bank);
            player.sendMessage("§eSố tài khoản: §f" + account);
            player.sendMessage("§eChủ tài khoản: §f" + holder);
            player.sendMessage("§eSố tiền: §f" + amount);
            player.sendMessage("§eNội dung chuyển khoản: §f" + content);
            player.sendMessage("§7QR: §f" + qrUrl);
            player.sendMessage("§cLưu ý: chuyển khoản chưa được tự động xác nhận nếu chưa tích hợp webhook ngân hàng.");
        }
    }
}
