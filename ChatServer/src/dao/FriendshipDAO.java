package dao;

/**
 *
 * @author GLENNCAMILOGOITIASAN
 */
import database.Sql;
import model.FriendRequest;
import model.Request.RequestStatus;
import model.User;
import java.util.List;

/**
 * DAO para la tabla friendships.
 *
 * La tabla "friendships" maneja tres cosas en una sola:
 *  1. Solicitudes pendientes  (status = PENDING)
 *  2. Amistades confirmadas   (status = APPROVED)
 *  3. Solicitudes rechazadas  (status = DENIED)
 *
 * Estructura (ver schema.sql):
 *  id_friendship (PK), id_sender (FK users), id_receiver (FK users),
 *  created_at (timestamp), status ENUM(PENDING, APPROVED, DENIED)
 */
public class FriendshipDAO {

    // Crear --------------------------------------------------------------
    /*
        Inserta una solicitud en estado PENDING.
        Antes valida que no sean ya amigos (areFriends) y que no exista
        una solicitud previa entre ellos (requestAlreadyExists).
        Devuelve el id de la solicitud creada, o -1 si no se creó.
     */
    public int sendFriendRequest(int idSender, int idReceiver) {
        if (areFriends(idSender, idReceiver)) {
            System.out.println("[FriendshipDAO] Los usuarios " + idSender
                    + " y " + idReceiver + " ya son amigos.");
            return -1;
        }
        if (requestAlreadyExists(idSender, idReceiver)) {
            System.out.println("[FriendshipDAO] Ya existe una solicitud entre "
                    + idSender + " y " + idReceiver + ".");
            return -1;
        }

        String sql = "INSERT INTO friendships (id_sender, id_receiver, status) "
                + "VALUES (?, ?, 'PENDING')";
        int id = Sql.insert("FriendshipDAO", sql, ps -> {
            ps.setInt(1, idSender);
            ps.setInt(2, idReceiver);
        });
        if (id == -1) {
            // Sin clave autogenerada: recuperar el id real de la solicitud insertada.
            id = getRequestId(idSender, idReceiver);
        }
        if (id != -1) {
            System.out.println("[FriendshipDAO] Solicitud " + id + " enviada de "
                    + idSender + " a " + idReceiver);
        }
        return id;
    }

    /**
     * Devuelve el id de la solicitud (más reciente) entre dos usuarios en esa
     * dirección, o -1 si no existe.
     */
    private int getRequestId(int idSender, int idReceiver) {
        String sql = "SELECT id_friendship FROM friendships "
                + "WHERE id_sender = ? AND id_receiver = ? "
                + "ORDER BY id_friendship DESC LIMIT 1";
        return Sql.queryInt("FriendshipDAO", sql, ps -> {
            ps.setInt(1, idSender);
            ps.setInt(2, idReceiver);
        }, -1);
    }

    // Lectura ------------------------------------------------------------
    /*
        Devuelve la lista de amigos confirmados (APPROVED) de un usuario.
        Bidireccional: el usuario puede ser remitente o destinatario.
     */
    public List<User> getFriendsByUser(int idUser) {
        String sql
                = "SELECT "
                + "  CASE WHEN f.id_sender = ? THEN u2.id_user      ELSE u1.id_user      END AS id_user, "
                + "  CASE WHEN f.id_sender = ? THEN u2.name         ELSE u1.name         END AS name, "
                + "  CASE WHEN f.id_sender = ? THEN u2.email        ELSE u1.email        END AS email, "
                + "  CASE WHEN f.id_sender = ? THEN u2.is_connected ELSE u1.is_connected END AS is_connected, "
                + "  CASE WHEN f.id_sender = ? THEN u2.last_access  ELSE u1.last_access  END AS last_access "
                + "FROM friendships f "
                + "JOIN users u1 ON f.id_sender   = u1.id_user "
                + "JOIN users u2 ON f.id_receiver = u2.id_user "
                + "WHERE (f.id_sender = ? OR f.id_receiver = ?) "
                + "  AND f.status = 'APPROVED'";
        return Sql.queryList("FriendshipDAO", sql, ps -> {
            for (int i = 1; i <= 5; i++) {
                ps.setInt(i, idUser);
            }
            ps.setInt(6, idUser);
            ps.setInt(7, idUser);
        }, rs -> new User(
                rs.getInt("id_user"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getBoolean("is_connected"),
                rs.getString("last_access")
        ));
    }

    /*
        Solicitudes PENDIENTES recibidas por un usuario (es el receptor).
        Devuelve FriendRequest con el User remitente para la UI.
     */
    public List<FriendRequest> getPendingRequests(int idReceiver) {
        String sql
                = "SELECT f.id_friendship, "
                + "       u.id_user, u.name, u.email, u.is_connected, u.last_access "
                + "FROM friendships f "
                + "JOIN users u ON f.id_sender = u.id_user "
                + "WHERE f.id_receiver = ? AND f.status = 'PENDING'";
        return Sql.queryList("FriendshipDAO", sql, ps -> ps.setInt(1, idReceiver), rs -> {
            User sender = new User(
                    rs.getInt("id_user"),
                    rs.getString("name"),
                    rs.getString("email"),
                    rs.getBoolean("is_connected"),
                    rs.getString("last_access")
            );
            return new FriendRequest(rs.getInt("id_friendship"), sender, null, RequestStatus.PENDING);
        });
    }

    /*
        Solicitudes ENVIADAS por un usuario (es el remitente), en cualquier
        estado, para que vea PENDIENTE/ACEPTADO/RECHAZADO (RQF19/RQNF33).
        Devuelve FriendRequest con el User destinatario.
     */
    public List<FriendRequest> getSentRequests(int idSender) {
        String sql
                = "SELECT f.id_friendship, f.status, "
                + "       u.id_user, u.name, u.email, u.is_connected, u.last_access "
                + "FROM friendships f "
                + "JOIN users u ON f.id_receiver = u.id_user "
                + "WHERE f.id_sender = ?";
        return Sql.queryList("FriendshipDAO", sql, ps -> ps.setInt(1, idSender), rs -> {
            User target = new User(
                    rs.getInt("id_user"),
                    rs.getString("name"),
                    rs.getString("email"),
                    rs.getBoolean("is_connected"),
                    rs.getString("last_access")
            );
            return new FriendRequest(rs.getInt("id_friendship"), null, target,
                    RequestStatus.valueOf(rs.getString("status")));
        });
    }

    /*
        Verifica si dos usuarios son amigos (APPROVED). Bidireccional.
     */
    public boolean areFriends(int idUser1, int idUser2) {
        String sql
                = "SELECT COUNT(*) FROM friendships "
                + "WHERE ((id_sender = ? AND id_receiver = ?) "
                + "    OR (id_sender = ? AND id_receiver = ?)) "
                + "  AND status = 'APPROVED'";
        return Sql.exists("FriendshipDAO", sql, ps -> {
            ps.setInt(1, idUser1);
            ps.setInt(2, idUser2);
            ps.setInt(3, idUser2);
            ps.setInt(4, idUser1);
        });
    }

    /*
        Verifica si ya existe una solicitud entre dos usuarios en cualquier
        estado (ambas direcciones).
     */
    public boolean requestAlreadyExists(int idSender, int idReceiver) {
        String sql
                = "SELECT COUNT(*) FROM friendships "
                + "WHERE (id_sender = ? AND id_receiver = ?) "
                + "   OR (id_sender = ? AND id_receiver = ?)";
        return Sql.exists("FriendshipDAO", sql, ps -> {
            ps.setInt(1, idSender);
            ps.setInt(2, idReceiver);
            ps.setInt(3, idReceiver);
            ps.setInt(4, idSender);
        });
    }

    /*
        Devuelve los dos ids de usuario implicados en una solicitud, o null.
        Útil para notificar a ambos al aceptar/rechazar.
     */
    public int[] getUsersOfRequest(int idFriendship) {
        String sql = "SELECT id_sender, id_receiver FROM friendships WHERE id_friendship = ?";
        return Sql.query("FriendshipDAO", sql, ps -> ps.setInt(1, idFriendship),
                rs -> rs.next() ? new int[]{rs.getInt("id_sender"), rs.getInt("id_receiver")} : null, null);
    }

    // Actualizar ---------------------------------------------------------
    public void acceptRequest(int idFriendship) {
        updateStatus(idFriendship, "APPROVED");
        System.out.println("[FriendshipDAO] Solicitud " + idFriendship + " aceptada.");
    }

    public void denyRequest(int idFriendship) {
        updateStatus(idFriendship, "DENIED");
        System.out.println("[FriendshipDAO] Solicitud " + idFriendship + " denegada.");
    }

    private void updateStatus(int idFriendship, String newStatus) {
        String sql = "UPDATE friendships SET status = ? WHERE id_friendship = ?";
        Sql.update("FriendshipDAO", sql, ps -> {
            ps.setString(1, newStatus);
            ps.setInt(2, idFriendship);
        });
    }

    // Eliminar -----------------------------------------------------------
    public void deleteFriendship(int idFriendship) {
        String sql = "DELETE FROM friendships WHERE id_friendship = ?";
        int rows = Sql.update("FriendshipDAO", sql, ps -> ps.setInt(1, idFriendship));
        if (rows >= 0) {
            System.out.println("[FriendshipDAO] Amistad " + idFriendship
                    + " eliminada (" + rows + " fila/s).");
        }
    }
}
