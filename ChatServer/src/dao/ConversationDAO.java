package dao;

/**
 *
 * @author GLENNCAMILOGOITIASAN
 */
import database.Sql;
import java.sql.PreparedStatement;
import java.util.List;

public class ConversationDAO {

    // Creacion ----------------------------------------------------------
    // Crea conversación directa TEMP o FRIEND, devuelve el id generado.
    public int createDirectConversation(String type) {
        String sql = "INSERT INTO conversations (id_group, type, last_seen) VALUES (NULL, ?, NOW())";
        return Sql.insert("ConversationDAO", sql, ps -> ps.setString(1, type));
    }

    // Crea conversación de grupo (tipo GROUP) ligada a un id_group.
    public int createGroupConversation(int idGroup) {
        String sql = "INSERT INTO conversations (id_group, type, last_seen) VALUES (?, 'GROUP', NOW())";
        return Sql.insert("ConversationDAO", sql, ps -> ps.setInt(1, idGroup));
    }

    // Lectura -----------------------------------------------------------
    // Busca la conversación directa (no GROUP) entre dos usuarios; -1 si no existe.
    public int getConversationIdByUsers(int idUser1, int idUser2) {
        String sql
                = "SELECT c.id_conversation "
                + "FROM conversations c "
                + "JOIN conversation_members mc ON c.id_conversation = mc.id_conversation "
                + "WHERE mc.id_user IN (?, ?) "
                + "AND c.type != 'GROUP' "
                + "GROUP BY c.id_conversation "
                + "HAVING COUNT(DISTINCT mc.id_user) = 2";
        return Sql.queryInt("ConversationDAO", sql, ps -> {
            ps.setInt(1, idUser1);
            ps.setInt(2, idUser2);
        }, -1);
    }

    // Busca la conversación directa de un tipo concreto (TEMP/FRIEND) entre dos
    // usuarios; -1 si no existe. Permite coexistir una TEMP (Todos) y una FRIEND
    // (Amigos) para el mismo par.
    public int getConversationIdByUsersAndType(int idUser1, int idUser2, String type) {
        String sql
                = "SELECT c.id_conversation "
                + "FROM conversations c "
                + "JOIN conversation_members mc ON c.id_conversation = mc.id_conversation "
                + "WHERE mc.id_user IN (?, ?) "
                + "AND c.type = ? "
                + "GROUP BY c.id_conversation "
                + "HAVING COUNT(DISTINCT mc.id_user) = 2";
        return Sql.queryInt("ConversationDAO", sql, ps -> {
            ps.setInt(1, idUser1);
            ps.setInt(2, idUser2);
            ps.setString(3, type);
        }, -1);
    }

    // Devuelve el tipo (TEMP, FRIEND, GROUP) de una conversación.
    public String getConversationType(int idConversation) {
        String sql = "SELECT type FROM conversations WHERE id_conversation = ?";
        return Sql.query("ConversationDAO", sql, ps -> ps.setInt(1, idConversation),
                rs -> rs.next() ? rs.getString("type") : null, null);
    }

    // Devuelve el id de la conversación de un grupo; -1 si no existe.
    public int getConversationIdByGroup(int idGroup) {
        String sql = "SELECT id_conversation FROM conversations WHERE id_group = ? AND type = 'GROUP'";
        return Sql.queryInt("ConversationDAO", sql, ps -> ps.setInt(1, idGroup), -1);
    }

    /*
        Devuelve los ids de conversaciones directas (TEMP/FRIEND) de las que
        un usuario es miembro, filtradas por tipo. Útil para borrar las TEMP
        del usuario al cerrar sesión (chats efímeros con no-amigos).
     */
    public List<Integer> getDirectConversationsByUserAndType(int idUser, String type) {
        String sql
                = "SELECT c.id_conversation "
                + "FROM conversations c "
                + "JOIN conversation_members mc ON c.id_conversation = mc.id_conversation "
                + "WHERE mc.id_user = ? AND c.type = ?";
        return Sql.queryList("ConversationDAO", sql, ps -> {
            ps.setInt(1, idUser);
            ps.setString(2, type);
        }, rs -> rs.getInt("id_conversation"));
    }

    // Actualiza last_seen al momento actual (ordena chats por recencia).
    public void updateLastSeen(int idConversation) {
        String sql = "UPDATE conversations SET last_seen = NOW() WHERE id_conversation = ?";
        Sql.update("ConversationDAO", sql, ps -> ps.setInt(1, idConversation));
    }

    // Convierte una conversación TEMP en FRIEND (al aceptarse la amistad),
    // conservando el historial.
    public void promoteToFriend(int idConversation) {
        String sql = "UPDATE conversations SET type = 'FRIEND' WHERE id_conversation = ? AND type = 'TEMP'";
        Sql.update("ConversationDAO", sql, ps -> ps.setInt(1, idConversation));
    }

    // Eliminar ----------------------------------------------------------
    // Elimina mensajes, miembros y la conversación de forma atómica.
    public void deleteConversation(int idConversation) {
        String deleteMsgs = "DELETE FROM messages WHERE id_conversation = ?";
        String deleteMembers = "DELETE FROM conversation_members WHERE id_conversation = ?";
        String deleteConv = "DELETE FROM conversations WHERE id_conversation = ?";

        boolean deleted = Sql.transaction("ConversationDAO", con -> {
            try (PreparedStatement s1 = con.prepareStatement(deleteMsgs);
                    PreparedStatement s2 = con.prepareStatement(deleteMembers);
                    PreparedStatement s3 = con.prepareStatement(deleteConv)) {
                s1.setInt(1, idConversation);
                s1.executeUpdate();
                s2.setInt(1, idConversation);
                s2.executeUpdate();
                s3.setInt(1, idConversation);
                s3.executeUpdate();
                return true;
            }
        }, false);
        if (deleted) {
            System.out.println("[ConversationDAO] Conversación " + idConversation + " eliminada completamente.");
        }
    }
}
