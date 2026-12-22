package database;

import java.io.FileInputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Fuente de conexiones JDBC con un pool acotado propio (sin dependencias
 * externas).
 *
 * Cada llamada a {@link #getConnection()} presta una conexión del pool. La
 * conexión devuelta es un proxy cuyo {@code close()} devuelve la conexión real
 * al pool en lugar de cerrarla, de modo que los DAO pueden usarla con
 * try-with-resources sin filtrar conexiones a MySQL.
 *
 * Configuración (en .env o variables de entorno):
 *   DB_URL, DB_USER, DB_PASSWORD
 *   DB_POOL_SIZE       (opcional, por defecto 8)
 *   DB_POOL_TIMEOUT_MS (opcional, por defecto 2000)
 */
public final class DatabaseConnection {

    private static final int DEFAULT_POOL_SIZE = 8;
    private static final int MAX_POOL_SIZE = 64;
    private static final long DEFAULT_BORROW_TIMEOUT_MS = 2000L;

    private static final Config CONFIG = loadConfig();
    private static final Pool POOL = new Pool(CONFIG.poolSize);

    private DatabaseConnection() {
    }

    /**
     * Presta una conexión del pool. Debe cerrarse con try-with-resources;
     * {@code close()} la devuelve al pool.
     */
    public static Connection getConnection() throws SQLException {
        if (CONFIG.url == null) {
            throw new SQLException("DB settings missing! Please copy .env.example to .env and fill it out.");
        }

        boolean acquired;
        try {
            acquired = POOL.semaphore.tryAcquire(CONFIG.borrowTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrumpido esperando una conexión del pool", e);
        }
        if (!acquired) {
            throw new SQLException("Pool de conexiones agotado (max " + CONFIG.poolSize
                    + ", espera " + CONFIG.borrowTimeoutMs + " ms)");
        }

        Connection real = null;
        try {
            while ((real = POOL.idle.poll()) != null) {
                if (isHealthy(real)) {
                    break;
                }
                closeQuietly(real);
                real = null;
            }
            if (real == null) {
                real = DriverManager.getConnection(CONFIG.url, CONFIG.user, CONFIG.password);
            }
            return wrap(real);
        } catch (SQLException | RuntimeException e) {
            if (real != null) {
                closeQuietly(real);
            }
            POOL.semaphore.release();
            throw e;
        }
    }

    private static Connection wrap(Connection real) {
        AtomicBoolean returned = new AtomicBoolean(false);
        return (Connection) Proxy.newProxyInstance(
                DatabaseConnection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("close".equals(name) && (args == null || args.length == 0)) {
                        if (returned.compareAndSet(false, true)) {
                            returnToPool(real);
                        }
                        return null;
                    }
                    if ("isClosed".equals(name) && (args == null || args.length == 0)) {
                        if (returned.get()) {
                            return true;
                        }
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getTargetException();
                    }
                });
    }

    private static void returnToPool(Connection real) {
        boolean reusable = true;
        try {
            if (real.isClosed()) {
                reusable = false;
            } else {
                // No devolver al pool una transacción a medias.
                if (!real.getAutoCommit()) {
                    real.rollback();
                    real.setAutoCommit(true);
                }
                real.clearWarnings();
            }
        } catch (SQLException e) {
            reusable = false;
        }

        if (reusable) {
            if (!POOL.idle.offer(real)) {
                closeQuietly(real);
            }
        } else {
            closeQuietly(real);
        }
        POOL.semaphore.release();
    }

    private static boolean isHealthy(Connection real) {
        try {
            return !real.isClosed() && real.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    private static void closeQuietly(Connection real) {
        try {
            real.close();
        } catch (SQLException ignored) {
        }
    }

    private static Config loadConfig() {
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(".env")) {
            props.load(fis);
        } catch (IOException e) {
            System.out.println("[INFO] No local .env file found. Falling back to system environment.");
        }

        String url = props.getProperty("DB_URL", System.getenv("DB_URL"));
        String user = props.getProperty("DB_USER", System.getenv("DB_USER"));
        String password = props.getProperty("DB_PASSWORD", System.getenv("DB_PASSWORD"));

        int poolSize = parseInt(props.getProperty("DB_POOL_SIZE", System.getenv("DB_POOL_SIZE")),
                DEFAULT_POOL_SIZE, 1, MAX_POOL_SIZE);
        long borrowTimeoutMs = parseLong(props.getProperty("DB_POOL_TIMEOUT_MS", System.getenv("DB_POOL_TIMEOUT_MS")),
                DEFAULT_BORROW_TIMEOUT_MS, 100L, 60000L);

        if (url == null) {
            System.err.println("[ERROR] DB settings missing! Please copy .env.example to .env and fill it out.");
        }
        return new Config(url, user, password, poolSize, borrowTimeoutMs);
    }

    private static int parseInt(String value, int defaultValue, int min, int max) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            System.out.println("[INFO] Valor no válido para DB_POOL_SIZE ('" + value + "'), usando " + defaultValue);
            return defaultValue;
        }
    }

    private static long parseLong(String value, long defaultValue, long min, long max) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            return Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            System.out.println("[INFO] Valor no válido para DB_POOL_TIMEOUT_MS ('" + value + "'), usando " + defaultValue);
            return defaultValue;
        }
    }

    private static final class Config {
        private final String url;
        private final String user;
        private final String password;
        private final int poolSize;
        private final long borrowTimeoutMs;

        private Config(String url, String user, String password, int poolSize, long borrowTimeoutMs) {
            this.url = url;
            this.user = user;
            this.password = password;
            this.poolSize = poolSize;
            this.borrowTimeoutMs = borrowTimeoutMs;
        }
    }

    private static final class Pool {
        private final Semaphore semaphore;
        private final ArrayBlockingQueue<Connection> idle;

        private Pool(int size) {
            this.semaphore = new Semaphore(size, true);
            this.idle = new ArrayBlockingQueue<>(size);
        }
    }
}
