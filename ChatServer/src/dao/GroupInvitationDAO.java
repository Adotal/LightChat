package dao;

import database.Sql;
import java.util.List;
import model.Group;
import model.GroupInvitation;
import model.Request.RequestStatus;
import model.User;

/**
 * DAO para la tabla group_invitations.
 *
 * Estructura (ver schema.sql): id_invitation (PK), id_group (FK chat_groups),
 * id_invited (FK users), status ENUM(PENDING, APPROVED, DENIED).
 *
 * @author adotal
 */
public class GroupInvitationDAO {

    /** Crea una invitación PENDING (RQNF56). Evita duplicados. Devuelve su id o -1. */
    public int invite(int idGroup, int idInvited) {
        if (invitationExists(idGroup, idInvited)) {
            System.out.println("[GroupInvitationDAO] Ya existe invitación de grupo "
                    + idGroup + " para usuario " + idInvited);
            return -1;
        }
        String sql = "INSERT INTO group_invitations (id_group, id_invited, status) VALUES (?, ?, 'PENDING')";
        return Sql.insert("GroupInvitationDAO", sql, ps -> {
            ps.setInt(1, idGroup);
            ps.setInt(2, idInvited);
        });
    }

    public boolean invitationExists(int idGroup, int idInvited) {
        String sql = "SELECT COUNT(*) FROM group_invitations WHERE id_group = ? AND id_invited = ?";
        return Sql.exists("GroupInvitationDAO", sql, ps -> {
            ps.setInt(1, idGroup);
            ps.setInt(2, idInvited);
        });
    }

    /**
     * Invitaciones PENDIENTES recibidas por un usuario, con datos del grupo y
     * del creador para mostrar "X te invitó a Y" (RQF30, RQNF58/60).
     */
    public List<GroupInvitation> getPendingInvitationsByUser(int idInvited) {
        String sql
                = "SELECT gi.id_invitation, gi.status, "
                + "       g.id_group, g.title, "
                + "       o.id_user AS owner_id, o.name AS owner_name, o.email AS owner_email "
                + "FROM group_invitations gi "
                + "JOIN chat_groups g ON gi.id_group = g.id_group "
                + "JOIN users o ON g.id_owner = o.id_user "
                + "WHERE gi.id_invited = ? AND gi.status = 'PENDING'";
        return Sql.queryList("GroupInvitationDAO", sql, ps -> ps.setInt(1, idInvited), rs -> {
            Group g = new Group(rs.getInt("id_group"), rs.getString("title"));
            User owner = new User(rs.getInt("owner_id"), rs.getString("owner_name"),
                    rs.getString("owner_email"), false, null);
            return new GroupInvitation(
                    rs.getInt("id_invitation"), g, owner, null,
                    RequestStatus.valueOf(rs.getString("status")));
        });
    }

    /**
     * Todas las invitaciones de un grupo con el usuario invitado y su estado,
     * para que el grupo muestre a quién se invitó y en qué estado (RQF31/RQNF63).
     */
    public List<GroupInvitation> getInvitationsByGroup(int idGroup) {
        String sql
                = "SELECT gi.id_invitation, gi.status, "
                + "       u.id_user, u.name, u.email, u.is_connected, u.last_access "
                + "FROM group_invitations gi "
                + "JOIN users u ON gi.id_invited = u.id_user "
                + "WHERE gi.id_group = ?";
        return Sql.queryList("GroupInvitationDAO", sql, ps -> ps.setInt(1, idGroup), rs -> {
            User invited = new User(rs.getInt("id_user"), rs.getString("name"),
                    rs.getString("email"), rs.getBoolean("is_connected"), rs.getString("last_access"));
            return new GroupInvitation(
                    rs.getInt("id_invitation"), null, null, invited,
                    RequestStatus.valueOf(rs.getString("status")));
        });
    }

    /** Devuelve {idGroup, idInvited} de una invitación, o null. */
    public int[] getInvitationTarget(int idInvitation) {
        String sql = "SELECT id_group, id_invited FROM group_invitations WHERE id_invitation = ?";
        return Sql.query("GroupInvitationDAO", sql, ps -> ps.setInt(1, idInvitation),
                rs -> rs.next() ? new int[]{rs.getInt("id_group"), rs.getInt("id_invited")} : null, null);
    }

    public void accept(int idInvitation) {
        updateStatus(idInvitation, "APPROVED");
    }

    public void deny(int idInvitation) {
        updateStatus(idInvitation, "DENIED");
    }

    private void updateStatus(int idInvitation, String status) {
        String sql = "UPDATE group_invitations SET status = ? WHERE id_invitation = ?";
        Sql.update("GroupInvitationDAO", sql, ps -> {
            ps.setString(1, status);
            ps.setInt(2, idInvitation);
        });
    }

    /** Cuenta invitaciones PENDING del grupo (para la regla de permanencia). */
    public int countPending(int idGroup) {
        String sql = "SELECT COUNT(*) FROM group_invitations WHERE id_group = ? AND status = 'PENDING'";
        return Sql.queryInt("GroupInvitationDAO", sql, ps -> ps.setInt(1, idGroup), 0);
    }

    /** Ids de usuarios con invitación (cualquier estado) a un grupo: para notificar eliminación. */
    public List<Integer> getInvitedUserIds(int idGroup) {
        String sql = "SELECT id_invited FROM group_invitations WHERE id_group = ?";
        return Sql.queryList("GroupInvitationDAO", sql, ps -> ps.setInt(1, idGroup),
                rs -> rs.getInt("id_invited"));
    }

    /** Elimina la invitación de un usuario a un grupo (al abandonar). */
    public void removeInvitation(int idGroup, int idInvited) {
        String sql = "DELETE FROM group_invitations WHERE id_group = ? AND id_invited = ?";
        Sql.update("GroupInvitationDAO", sql, ps -> {
            ps.setInt(1, idGroup);
            ps.setInt(2, idInvited);
        });
    }

    /** Elimina todas las invitaciones de un grupo (al eliminar el grupo). */
    public void deleteByGroup(int idGroup) {
        String sql = "DELETE FROM group_invitations WHERE id_group = ?";
        Sql.update("GroupInvitationDAO", sql, ps -> ps.setInt(1, idGroup));
    }
}
