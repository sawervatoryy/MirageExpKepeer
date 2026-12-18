package org.github.sawervatoryy.mirageExpKeeper.storage;

import org.github.sawervatoryy.mirageExpKeeper.model.EffectRow;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** SQLite с одним выделенным потоком и одним соединением. */
public final class SqliteStorageManager implements StorageManager {

    private final File file;
    private final Logger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "MirageExpKeeper-DB");
        thread.setDaemon(true);
        return thread;
    });
    private Connection connection;

    public SqliteStorageManager(File dataFolder, Logger logger) {
        this.file = new File(dataFolder, "data.db");
        this.logger = logger;
    }

    @FunctionalInterface
    private interface SqlTask<T> {
        T run(Connection connection) throws SQLException;
    }

    private <T> CompletableFuture<T> submit(SqlTask<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.run(connection());
            } catch (SQLException exception) {
                logger.log(Level.SEVERE, "Ошибка базы данных", exception);
                throw new CompletionException(exception);
            }
        }, executor);
    }

    private Connection connection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException exception) {
                throw new SQLException("JDBC-драйвер не найден", exception);
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        }
        return connection;
    }

    @Override
    public CompletableFuture<Void> init() {
        return submit(c -> {
            try (Statement statement = c.createStatement()) {
                statement.executeUpdate("CREATE TABLE IF NOT EXISTS effects ("
                        + "kind TEXT NOT NULL, owner TEXT NOT NULL, effect TEXT NOT NULL, "
                        + "amplifier INTEGER NOT NULL, remaining INTEGER NOT NULL, "
                        + "expires_at INTEGER NOT NULL, paused INTEGER NOT NULL, "
                        + "PRIMARY KEY (kind, owner, effect))");
            }
            return null;
        });
    }

    private static EffectRow read(ResultSet result) throws SQLException {
        return new EffectRow(result.getString("effect"), result.getInt("amplifier"),
                result.getLong("remaining"), result.getLong("expires_at"), result.getInt("paused") != 0);
    }

    @Override
    public CompletableFuture<List<EffectRow>> load(EffectSet.Kind kind, UUID owner) {
        return submit(c -> {
            List<EffectRow> rows = new ArrayList<>();
            try (PreparedStatement statement =
                         c.prepareStatement("SELECT * FROM effects WHERE kind = ? AND owner = ?")) {
                statement.setString(1, kind.name());
                statement.setString(2, owner.toString());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        rows.add(read(result));
                    }
                }
            }
            return rows;
        });
    }

    @Override
    public CompletableFuture<Map<UUID, List<EffectRow>>> loadAll(EffectSet.Kind kind) {
        return submit(c -> {
            Map<UUID, List<EffectRow>> all = new HashMap<>();
            try (PreparedStatement statement = c.prepareStatement("SELECT * FROM effects WHERE kind = ?")) {
                statement.setString(1, kind.name());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        all.computeIfAbsent(UUID.fromString(result.getString("owner")), id -> new ArrayList<>())
                                .add(read(result));
                    }
                }
            }
            return all;
        });
    }

    @Override
    public CompletableFuture<Void> save(EffectSet.Snapshot... snapshots) {
        return submit(c -> {
            c.setAutoCommit(false);
            try (PreparedStatement delete =
                         c.prepareStatement("DELETE FROM effects WHERE kind = ? AND owner = ?");
                 PreparedStatement insert = c.prepareStatement(
                         "INSERT INTO effects (kind, owner, effect, amplifier, remaining, expires_at, paused) "
                                 + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                for (EffectSet.Snapshot snapshot : snapshots) {
                    delete.setString(1, snapshot.kind().name());
                    delete.setString(2, snapshot.owner().toString());
                    delete.executeUpdate();
                    for (EffectRow row : snapshot.rows()) {
                        insert.setString(1, snapshot.kind().name());
                        insert.setString(2, snapshot.owner().toString());
                        insert.setString(3, row.key());
                        insert.setInt(4, row.amplifier());
                        insert.setLong(5, row.remaining());
                        insert.setLong(6, row.expiresAt());
                        insert.setInt(7, row.paused() ? 1 : 0);
                        insert.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException exception) {
                c.rollback();
                throw exception;
            } finally {
                c.setAutoCommit(true);
            }
            return null;
        });
    }

    @Override
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                logger.severe("Очередь сохранения не успела завершиться за 15 секунд!");
            }
            if (connection != null) {
                connection.close();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Не удалось закрыть соединение", exception);
        }
    }
}
