package dao;

import database.Sql;
import java.util.List;
import model.Message;

/**
 *
 * @author Kosey
 */
public class MessageDAO {

    // Insert message
    public boolean insertMessage(Message message) {
        String sql = "INSERT INTO messages (id_conversation, id_sender, content) VALUES (?, ?, ?)";
        return Sql.update("MessageDAO", sql, ps -> {
            ps.setInt(1, message.getIdConversation());
            ps.setInt(2, message.getIdSender());
            ps.setString(3, message.getContent());
        }) >= 0;
    }

    // Check messages in a conversation
    public List<Message> getMessagesByConversation(int idConversation) {
        String sql = "SELECT * FROM messages WHERE id_conversation = ? ORDER BY sent_date ASC, id_message ASC";
        return Sql.queryList("MessageDAO", sql, ps -> ps.setInt(1, idConversation), rs -> new Message(
                rs.getInt("id_message"),
                rs.getInt("id_conversation"),
                rs.getInt("id_sender"),
                rs.getString("content"),
                rs.getString("sent_date")
        ));
    }
}
