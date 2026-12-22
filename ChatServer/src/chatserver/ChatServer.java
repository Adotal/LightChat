package chatserver;

import javax.swing.SwingUtilities;
import server.JavaServer;
import view.AdminView;

/**
 *
 * @author adotal
 *
 */
public class ChatServer {

    /**
     * @param args the command line arguments
     */
    public static void main(String[] args) {

        // Start server
        JavaServer server;
        server = new JavaServer();

        // Panel de administración: se suscribe a los eventos antes de iniciar
        // para no perder ninguno (RQF42, RQNF91-94).
        SwingUtilities.invokeLater(() -> new AdminView(server).setVisible(true));

        server.beginServer();
        server.logEvent("SERVER_START", "Servidor iniciado.");

    }

}
