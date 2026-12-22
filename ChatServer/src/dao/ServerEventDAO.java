package dao;

import database.Sql;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;

/**
 * DAO para la tabla server_events: registro persistente de los eventos
 * generados por usuarios y por el servidor (RQNF90). Cada evento lleva tipo,
 * descripción y marca temporal (RQNF94).
 *
 * @author adotal
 */
public class ServerEventDAO {

    /** Inserta un evento y devuelve su marca temporal generada (o null). */
    public String insertEvent(String type, String description) {
        String sql = "INSERT INTO server_events (type, description) VALUES (?, ?)";
        String fetch = "SELECT created_at FROM server_events WHERE id_event = ?";
        return Sql.withConnection("ServerEventDAO", con -> {
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, type);
                ps.setString(2, description);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        return null;
                    }
                    int id = keys.getInt(1);
                    try (PreparedStatement ps2 = con.prepareStatement(fetch)) {
                        ps2.setInt(1, id);
                        try (ResultSet rs = ps2.executeQuery()) {
                            return rs.next() ? rs.getString("created_at") : null;
                        }
                    }
                }
            }
        }, null);
    }

    /** Devuelve los eventos más recientes (orden cronológico) para la vista admin. */
    public List<String> getRecentEvents(int limit) {
        String sql = "SELECT created_at, type, description FROM server_events "
                + "ORDER BY id_event DESC LIMIT ?";
        List<String> events = Sql.queryList("ServerEventDAO", sql, ps -> ps.setInt(1, limit),
                rs -> "[" + rs.getString("created_at") + "] "
                        + rs.getString("type") + " - " + rs.getString("description"));
        Collections.reverse(events);
        return events;
    }
}
