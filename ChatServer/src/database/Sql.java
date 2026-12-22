package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Utilidades JDBC para los DAO: piden una conexión al pool, cierran los
 * recursos con try-with-resources y centralizan el log de errores.
 * El SQL y el mapeo de filas siguen viviendo en cada DAO.
 */
public final class Sql {

    @FunctionalInterface
    public interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    @FunctionalInterface
    public interface Work<T> {
        T apply(Connection con) throws SQLException;
    }

    public static final Binder NO_PARAMS = ps -> {
    };

    private Sql() {
    }

    /** Ejecuta trabajo arbitrario sobre una conexión del pool. */
    public static <T> T withConnection(String label, Work<T> work, T fallback) {
        try (Connection con = DatabaseConnection.getConnection()) {
            return work.apply(con);
        } catch (SQLException e) {
            log(label, e);
            return fallback;
        }
    }

    /** Ejecuta trabajo dentro de una transacción (commit/rollback/autoCommit). */
    public static <T> T transaction(String label, Work<T> work, T fallback) {
        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                T result = work.apply(con);
                con.commit();
                return result;
            } catch (SQLException e) {
                try {
                    con.rollback();
                } catch (SQLException rollbackEx) {
                    log(label, rollbackEx);
                }
                throw e;
            } finally {
                try {
                    con.setAutoCommit(true);
                } catch (SQLException autoCommitEx) {
                    log(label, autoCommitEx);
                }
            }
        } catch (SQLException e) {
            log(label, e);
            return fallback;
        }
    }

    /** Ejecuta un SELECT y mapea el ResultSet completo. */
    public static <T> T query(String label, String sql, Binder binder, RowMapper<T> mapper, T fallback) {
        return withConnection(label, con -> {
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                binder.bind(ps);
                try (ResultSet rs = ps.executeQuery()) {
                    return mapper.map(rs);
                }
            }
        }, fallback);
    }

    /** Ejecuta un SELECT y devuelve todas las filas mapeadas (lista vacía si falla). */
    public static <T> List<T> queryList(String label, String sql, Binder binder, RowMapper<T> mapper) {
        return query(label, sql, binder, rs -> {
            List<T> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(mapper.map(rs));
            }
            return rows;
        }, new ArrayList<>());
    }

    /** SELECT COUNT(*) > 0. */
    public static boolean exists(String label, String sql, Binder binder) {
        return query(label, sql, binder, rs -> rs.next() && rs.getInt(1) > 0, false);
    }

    /** SELECT de un único entero (primera columna de la primera fila). */
    public static int queryInt(String label, String sql, Binder binder, int fallback) {
        return query(label, sql, binder, rs -> rs.next() ? rs.getInt(1) : fallback, fallback);
    }

    /** INSERT/UPDATE/DELETE; devuelve filas afectadas o -1 si hubo error. */
    public static int update(String label, String sql, Binder binder) {
        return withConnection(label, con -> {
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                binder.bind(ps);
                return ps.executeUpdate();
            }
        }, -1);
    }

    /** INSERT con clave autogenerada; devuelve la clave o -1 si falló. */
    public static int insert(String label, String sql, Binder binder) {
        return withConnection(label, con -> {
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                binder.bind(ps);
                if (ps.executeUpdate() == 0) {
                    return -1;
                }
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    return keys.next() ? keys.getInt(1) : -1;
                }
            }
        }, -1);
    }

    private static void log(String label, SQLException e) {
        System.out.println("[" + label + "] " + e.getMessage());
    }
}
