package dao;

import database.Sql;
import java.util.List;
import model.Group;

/**
 * DAO para la tabla chat_groups.
 *
 * Estructura (ver schema.sql): id_group (PK), title, id_owner (FK users),
 * created_at. La membresía "aceptada" se modela con group_invitations en
 * estado APPROVED; el creador (id_owner) siempre cuenta como miembro.
 *
 * @author adotal
 */
public class GroupDAO {

    /** Crea un grupo y devuelve su id único (RQNF52/54). El owner es admin (RQNF53). */
    public int createGroup(String title, int idOwner) {
        String sql = "INSERT INTO chat_groups (title, id_owner) VALUES (?, ?)";
        return Sql.insert("GroupDAO", sql, ps -> {
            ps.setString(1, title);
            ps.setInt(2, idOwner);
        });
    }

    /** Devuelve un grupo (id, title) o null. */
    public Group getGroup(int idGroup) {
        String sql = "SELECT id_group, title FROM chat_groups WHERE id_group = ?";
        return Sql.query("GroupDAO", sql, ps -> ps.setInt(1, idGroup),
                rs -> rs.next() ? new Group(rs.getInt("id_group"), rs.getString("title")) : null, null);
    }

    /** Devuelve el id del creador/admin del grupo, o -1. */
    public int getOwnerId(int idGroup) {
        String sql = "SELECT id_owner FROM chat_groups WHERE id_group = ?";
        return Sql.queryInt("GroupDAO", sql, ps -> ps.setInt(1, idGroup), -1);
    }

    /** Verifica si un usuario es el creador del grupo (RQNF73). */
    public boolean isOwner(int idGroup, int idUser) {
        return getOwnerId(idGroup) == idUser;
    }

    /**
     * Grupos de los que un usuario forma parte: los que creó o donde tiene una
     * invitación APPROVED (RQF33).
     */
    public List<Group> getGroupsByUser(int idUser) {
        String sql
                = "SELECT id_group, title FROM chat_groups WHERE id_owner = ? "
                + "UNION "
                + "SELECT g.id_group, g.title FROM chat_groups g "
                + "JOIN group_invitations gi ON g.id_group = gi.id_group "
                + "WHERE gi.id_invited = ? AND gi.status = 'APPROVED'";
        return Sql.queryList("GroupDAO", sql, ps -> {
            ps.setInt(1, idUser);
            ps.setInt(2, idUser);
        }, rs -> new Group(rs.getInt("id_group"), rs.getString("title")));
    }

    /**
     * Cuenta los miembros aceptados del grupo: invitaciones APPROVED + el
     * creador. Base de la regla de permanencia (≥3, RQNF71).
     */
    public int countApprovedMembers(int idGroup) {
        String sql = "SELECT COUNT(*) FROM group_invitations WHERE id_group = ? AND status = 'APPROVED'";
        return Sql.query("GroupDAO", sql, ps -> ps.setInt(1, idGroup),
                rs -> rs.next() ? rs.getInt(1) + 1 : 0, 0); // +1 por el creador
    }

    /** Devuelve true si el grupo existe. */
    public boolean exists(int idGroup) {
        return getOwnerId(idGroup) != -1;
    }

    /**
     * Elimina el grupo. Gracias a ON DELETE CASCADE del esquema, esto borra en
     * cascada sus invitaciones, su conversación, miembros y mensajes
     * (RQNF74/75/78).
     */
    public void deleteGroup(int idGroup) {
        String sql = "DELETE FROM chat_groups WHERE id_group = ?";
        int rows = Sql.update("GroupDAO", sql, ps -> ps.setInt(1, idGroup));
        if (rows >= 0) {
            System.out.println("[GroupDAO] Grupo " + idGroup + " eliminado (" + rows + " fila/s).");
        }
    }
}
