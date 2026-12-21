package net.napthex.database.a;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import net.napthex.api.Card;
import net.napthex.config.Config;
import net.napthex.database.DatabaseType;
import net.napthex.utils.Transaction;
import org.bukkit.entity.Player;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class MySQL implements DatabaseType {
    private HikariDataSource dataSource;

    public void init() {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl("jdbc:mysql://" + Config.SQLHost() + ":" + Config.SQLPort()
                + "/" + Config.SQLDatabase() + "?useSSL=true&requireSSL=true");
        hikariConfig.setDriverClassName("com.mysql.cj.jdbc.Driver");
        hikariConfig.setUsername(Config.SQLUser());
        hikariConfig.setPassword(Config.SQLPassword());
        hikariConfig.setMaximumPoolSize(5);
        hikariConfig.setMinimumIdle(1);
        hikariConfig.setConnectionTimeout(10000L);
        hikariConfig.setValidationTimeout(5000L);
        hikariConfig.setIdleTimeout(300000L);
        hikariConfig.setMaxLifetime(1500000L);
        hikariConfig.addDataSourceProperty("cachePrepStmts", "true");
        hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250");
        hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");

        HikariDataSource candidate = null;
        try {
            candidate = new HikariDataSource(hikariConfig);
            try (Connection connection = candidate.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate("CREATE TABLE IF NOT EXISTS napthex_logs ("
                        + "id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                        + "player VARCHAR(64) NOT NULL,"
                        + "amount INT NOT NULL,"
                        + "type VARCHAR(32) NOT NULL,"
                        + "serial VARCHAR(64) NULL,"
                        + "pin VARCHAR(64) NULL,"
                        + "status VARCHAR(32) NOT NULL,"
                        + "date TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
                // Remove credentials written by older plugin versions.
                statement.executeUpdate("UPDATE napthex_logs SET serial = NULL, pin = NULL");
            }
            dataSource = candidate;
        } catch (Exception ex) {
            if (candidate != null) candidate.close();
            throw new IllegalStateException("MySQL initialization failed: "
                    + ex.getClass().getSimpleName(), ex);
        }
    }

    @Override
    public void writeLog(Player player, Card card) {
        if (dataSource == null || dataSource.isClosed()) {
            throw new IllegalStateException("MySQL database is not initialized.");
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO napthex_logs (player, amount, type, status) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, player.getName());
            statement.setInt(2, card.cardPrice());
            statement.setString(3, card.cardType());
            statement.setString(4, "SUCCESS");
            statement.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not write recharge history.", ex);
        }
    }

    @Override
    public int getPlayerTotalCharged(Player player) {
        if (dataSource == null || dataSource.isClosed()) return 0;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COALESCE(SUM(amount), 0) FROM napthex_logs WHERE player = ?")) {
            statement.setString(1, player.getName());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not read recharge total.", ex);
        }
    }

    @Override
    public List<Transaction> transactions() {
        List<Transaction> list = new ArrayList<>();
        if (dataSource == null || dataSource.isClosed()) return list;
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT player, amount, date FROM napthex_logs")) {
            while (result.next()) {
                list.add(new Transaction(result.getString("player"),
                        result.getInt("amount"), result.getTimestamp("date")));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not read recharge history.", ex);
        }
        return list;
    }

    @Override
    public List<Transaction> transactions(Date start, Date end) {
        List<Transaction> list = new ArrayList<>();
        if (dataSource == null || dataSource.isClosed()) return list;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT player, amount, date FROM napthex_logs WHERE date BETWEEN ? AND ?")) {
            statement.setTimestamp(1, new Timestamp(start.getTime()));
            statement.setTimestamp(2, new Timestamp(end.getTime()));
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    list.add(new Transaction(result.getString("player"),
                            result.getInt("amount"), result.getTimestamp("date")));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not read recharge history range.", ex);
        }
        return list;
    }

    @Override
    public void disable() {
        if (dataSource != null && !dataSource.isClosed()) dataSource.close();
    }
}
