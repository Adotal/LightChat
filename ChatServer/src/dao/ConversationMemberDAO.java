package dao;

/**
 *
 * @author GLENNCAMILOGOITIASAN
 */
import database.Sql;
import java.util.List;
import model.User;

// conversation_members: tabla pivote entre usuarios y conversaciones.
public class ConversationMemberDAO {

    // Crear -------------------------------------------------------------
    // Añade un usuario a una conversación (evita duplicados con isMember).
    public void addMember(int idUser, int idConversation) {
        if (isMember(idUser, idConversation)) {
            System.out.println("[ConversationMemberDAO] Usuario " + idUser
                    + " ya es miembro de conversación " + idConversation + ". Operación ignorada.");
            return;
        }
        String sql = "INSERT INTO conversation_members (id_user, id_conversation) VALUES (?, ?)";
        int rows = Sql.update("ConversationMemberDAO", sql, ps -> {
            ps.setInt(1, idUser);
            ps.setInt(2, idConversation);
        });
        if (rows > 0) {
            System.out.println("[ConversationMemberDAO] Usuario " + idUser
                    + " agregado a conversación " + idConversation);
        }
    }

    // Lectura -----------------------------------------------------------
    // Devuelve los usuarios miembros de una conversación.
    public List<User> getMembersByConversation(int idConversation) {
        String sql
                = "SELECT u.id_user, u.name, u.email, u.is_connected, u.last_access "
                + "FROM conversation_members mc "
                + "JOIN users u ON mc.id_user = u.id_user "
                + "WHERE mc.id_conversation = ?";
        return Sql.queryList("ConversationMemberDAO", sql, ps -> ps.setInt(1, idConversation),
                rs -> new User(
                        rs.getInt("id_user"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getBoolean("is_connected"),
                        rs.getString("last_access")
                ));
    }

    // Devuelve los ids de conversaciones en las que participa un usuario.
    public List<Integer> getConversationsByUser(int idUser) {
        String sql = "SELECT id_conversation FROM conversation_members WHERE id_user = ?";
        return Sql.queryList("ConversationMemberDAO", sql, ps -> ps.setInt(1, idUser),
                rs -> rs.getInt("id_conversation"));
    }

    // Verifica si un usuario ya es miembro de una conversación.
    public boolean isMember(int idUser, int idConversation) {
        String sql = "SELECT COUNT(*) FROM conversation_members "
                + "WHERE id_user = ? AND id_conversation = ?";
        return Sql.exists("ConversationMemberDAO", sql, ps -> {
            ps.setInt(1, idUser);
            ps.setInt(2, idConversation);
        });
    }

    // Cuenta los miembros de una conversación.
    public int getMemberCount(int idConversation) {
        String sql = "SELECT COUNT(*) FROM conversation_members WHERE id_conversation = ?";
        return Sql.queryInt("ConversationMemberDAO", sql, ps -> ps.setInt(1, idConversation), 0);
    }

    // Eliminar ----------------------------------------------------------
    // Elimina un miembro de una conversación (p. ej. al abandonar un grupo).
    public void removeMember(int idUser, int idConversation) {
        String sql = "DELETE FROM conversation_members WHERE id_user = ? AND id_conversation = ?";
        int rows = Sql.update("ConversationMemberDAO", sql, ps -> {
            ps.setInt(1, idUser);
            ps.setInt(2, idConversation);
        });
        if (rows >= 0) {
            System.out.println("[ConversationMemberDAO] Usuario " + idUser
                    + " eliminado de conversación " + idConversation + " (" + rows + " fila/s).");
        }
    }

    // Elimina todos los miembros de una conversación.
    public void removeAllMembers(int idConversation) {
        String sql = "DELETE FROM conversation_members WHERE id_conversation = ?";
        int rows = Sql.update("ConversationMemberDAO", sql, ps -> ps.setInt(1, idConversation));
        if (rows >= 0) {
            System.out.println("[ConversationMemberDAO] " + rows
                    + " miembro(s) eliminados de conversación " + idConversation);
        }
    }
}
