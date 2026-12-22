package dao;

import database.Sql;
import java.sql.ResultSet;
import java.util.List;
import model.User;

/**
 *
 * @author Kosey
 */
public class UserDAO {

    // Insert users
    public boolean insertUser(User user) {
        String sql = "INSERT INTO users (name, email, password, is_connected) VALUES (?, ?, ?, ?)";
        return Sql.update("UserDAO", sql, ps -> {
            ps.setString(1, user.getName());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPassword());
            ps.setBoolean(4, user.getIsConnected());
        }) >= 0;
    }

    // Get all users
    public List<User> getAllUsers() {
        String sql = "SELECT id_user, name, email, is_connected, last_access FROM users";
        return Sql.queryList("UserDAO", sql, Sql.NO_PARAMS, this::mapUser);
    }

    // Get all users except one with given email
    public List<User> getAllUsersNotEmail(String email) {
        String sql = "SELECT id_user, name, email, is_connected, last_access FROM users WHERE email <> ?";
        return Sql.queryList("UserDAO", sql, ps -> ps.setString(1, email), this::mapUser);
    }

    // Get user by ID
    public User getUserById(int idUser) {
        String sql = "SELECT * FROM users WHERE id_user = ?";
        return Sql.query("UserDAO", sql, ps -> ps.setInt(1, idUser), this::mapFullUser, null);
    }

    // Get user by email
    public User getUserByEmail(String email) {
        String sql = "SELECT * FROM users WHERE email = ?";
        return Sql.query("UserDAO", sql, ps -> ps.setString(1, email), this::mapFullUser, null);
    }

    // Will return false if fails or user doesnt exists
    public boolean changePassword(String email, String newPassword) {
        if (getUserByEmail(email) == null) {
            return false;
        }
        String sql = "UPDATE users SET password = ? WHERE email = ?";
        return Sql.update("UserDAO", sql, ps -> {
            ps.setString(1, newPassword);
            ps.setString(2, email);
        }) >= 0;
    }

    // Will return false if fails
    public boolean changeIsConnected(String email, boolean newStatus) {
        String sql = "UPDATE users SET is_connected = ? WHERE email = ?";
        return Sql.update("UserDAO", sql, ps -> {
            ps.setBoolean(1, newStatus);
            ps.setString(2, email);
        }) >= 0;
    }

    private User mapUser(ResultSet rs) throws java.sql.SQLException {
        return new User(
                rs.getInt("id_user"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getBoolean("is_connected"),
                rs.getString("last_access")
        );
    }

    private User mapFullUser(ResultSet rs) throws java.sql.SQLException {
        if (!rs.next()) {
            return null;
        }
        return new User(
                rs.getInt("id_user"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("password"),
                rs.getBoolean("is_connected"),
                rs.getString("last_access")
        );
    }
}
