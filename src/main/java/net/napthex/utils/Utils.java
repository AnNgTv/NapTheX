package net.napthex.utils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.napthex.NapTheX;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

public final class Utils {
    private Utils() {
    }

    public static String randomMD5() {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            String value = String.valueOf(System.nanoTime()) + FNum.randomInt(0, 999999);
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            BigInteger bigInt = new BigInteger(1, digest);
            StringBuilder result = new StringBuilder(bigInt.toString(16));
            while (result.length() < 32) result.insert(0, "0");
            return result.toString();
        } catch (Exception ex) {
            return "";
        }
    }

    public static JsonObject fetchJsonResponse(String urlStr) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlStr);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                NapTheX.getInstance().getLogger().warning("[NapTheX] Refused a non-HTTPS provider request.");
                return null;
            }

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "NapTheX/1.0");

            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            if (status < 200 || status >= 300 || stream == null) {
                NapTheX.getInstance().getLogger().warning(
                        "[NapTheX] Provider returned HTTP " + status + ".");
                return null;
            }

            StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                    if (response.length() > 65536) {
                        NapTheX.getInstance().getLogger().warning("[NapTheX] Provider response exceeded the size limit.");
                        return null;
                    }
                }
            }

            return new JsonParser().parse(response.toString()).getAsJsonObject();
        } catch (Exception ex) {
            // Do not print the URL: it contains provider credentials and card data.
            NapTheX.getInstance().getLogger().warning(
                    "[NapTheX] Provider request failed: " + ex.getClass().getSimpleName());
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    public static void dispatchCommand(Player player, String command) {
        Task.sync(() -> {
            String type = command.replaceAll("(?ium)^(player:|op:|console:|)(.*)$", "$1")
                    .replace(":", "").toLowerCase();
            String cmd = command.replaceAll("(?ium)^(player:|op:|console:|)(.*)$", "$2")
                    .replaceAll("(?ium)([{]Player[}])", player.getName());

            switch (type) {
                case "op":
                    boolean wasOp = player.isOp();
                    try {
                        player.setOp(true);
                        player.performCommand(cmd);
                    } finally {
                        player.setOp(wasOp);
                    }
                    break;
                case "player":
                case "":
                    player.performCommand(cmd);
                    break;
                case "console":
                default:
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                    break;
            }
        });
    }

    public static LinkedHashMap<Integer, String> sortByComparator(
            Map<String, Integer> unsortMap, final boolean order, int limit) {
        List<Map.Entry<String, Integer>> list = new LinkedList<>(unsortMap.entrySet());
        list.sort((left, right) -> order
                ? left.getValue().compareTo(right.getValue())
                : right.getValue().compareTo(left.getValue()));

        LinkedHashMap<Integer, String> sortedMap = new LinkedHashMap<>();
        int index = 1;
        for (Map.Entry<String, Integer> entry : list) {
            if (index > limit) break;
            sortedMap.put(index++, entry.getKey());
        }
        return sortedMap;
    }
}
