package server;

import dao.ServerEventDAO;
import dao.UserDAO;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import model.User;

/**
 *
 * @author adotal
 */
public class JavaServer {

    private static final int PORT = 1235;
    private static final int EVENT_QUEUE_CAPACITY = 1000;
    private static final long BROADCAST_DEBOUNCE_MS = 50L;

    private static final DateTimeFormatter TS_FORMAT
            = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // Para que hilos se guarden con identificador incremental
    private final AtomicInteger idCount = new AtomicInteger(0);

    // Mapa de clientes
    private final Map<Integer, ClientThread> activeClients
            = new ConcurrentHashMap<>();

    // Índice email -> cliente para entregas O(1) en lugar de recorrer activeClients
    private final ConcurrentHashMap<String, ClientThread> clientsByEmail
            = new ConcurrentHashMap<>();

    // Listeners de eventos (p. ej. la vista de administrador). Thread-safe.
    private final List<Consumer<String>> eventListeners = new CopyOnWriteArrayList<>();
    private final ReentrantLock consoleLock = new ReentrantLock();
    private final ReentrantLock broadcastLock = new ReentrantLock();
    private boolean broadcastScheduled = false;
    private final ScheduledExecutorService broadcastScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "server-user-broadcast");
        t.setDaemon(true);
        return t;
    });

    // Un solo hilo con cola acotada para persistir eventos: evita crear un
    // Thread (y una conexión) por cada evento generado.
    private final ThreadPoolExecutor eventExecutor = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(EVENT_QUEUE_CAPACITY),
            r -> {
                Thread t = new Thread(r, "server-event-logger");
                t.setDaemon(true);
                return t;
            },
            (r, executor) -> System.out.println("[SERVER] Cola de eventos llena ("
                    + EVENT_QUEUE_CAPACITY + "); evento descartado.")
    );

    public JavaServer() {
    }

    /**
     * Registra un listener (vista admin) que recibe cada línea de evento
     * formateada y legible en cuanto ocurre (RQNF91/93).
     */
    public void addEventListener(Consumer<String> listener) {
        eventListeners.add(listener);
    }

    /**
     * Registra un evento generado por usuarios o por el servidor (RQNF90).
     * Notifica a los listeners de inmediato (≤1s, RQNF15/93) con marca
     * temporal legible (RQNF94) y persiste en BD de forma asíncrona para no
     * bloquear el hilo del cliente.
     */
    public void logEvent(String type, String description) {
        String timestamp = LocalDateTime.now().format(TS_FORMAT);
        String line = "[" + timestamp + "] " + type + " - " + description;

        // Consola
        System.out.println(line);

        // Notificación inmediata a la vista admin
        for (Consumer<String> listener : eventListeners) {
            try {
                listener.accept(line);
            } catch (Exception ex) {
                System.out.println("[SERVER] Error notificando listener de evento: " + ex.getMessage());
            }
        }

        // Persistencia asíncrona acotada (un hilo + cola limitada)
        eventExecutor.execute(() -> {
            try {
                new ServerEventDAO().insertEvent(type, description);
            } catch (Exception ex) {
                System.out.println("[SERVER] Error persistiendo evento: " + ex.getMessage());
            }
        });
    }

    public void beginServer() {

        Thread acceptor = new Thread(() -> {

            try (ServerSocket ss = new ServerSocket(PORT)) {
                writeConsole("Servidor iniciado en puerto " + PORT);

                while (!ss.isClosed()) {
                    try {
                        // Se mantiene aquí hasta recibir cliente
                        Socket clientSocket = ss.accept();

                        // Nuevo id incremental cliente
                        int newId = idCount.incrementAndGet();

                        // Nuevo hilo de cliente
                        ClientThread newClient = new ClientThread(clientSocket, newId, this);

                        // Registra nuevo cliente
                        activeClients.put(newId, newClient);

                        // Inicia hilo virtual (mucho más ligero que uno plataforma por cliente)
                        Thread.ofVirtual().name("client-" + newId).start(newClient);
                    } catch (Exception ex) {
                        if (ss.isClosed()) {
                            break;
                        }
                        writeConsole("Error aceptando cliente: " + ex.getMessage());
                        try {
                            Thread.sleep(100);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            } catch (Exception ex) {
                writeConsole("Error en servidor: " + ex.getMessage());
                System.getLogger(ServerSocket.class.getName()).log(System.Logger.Level.ERROR, (String) null, ex);
            }

        }, "server-acceptor");
        acceptor.start();

    }

    public void writeConsole(String s) {
        consoleLock.lock();
        try {
            System.out.println(s);
            // Reflejar también en la vista de administrador (sin persistir).
            for (Consumer<String> listener : eventListeners) {
                try {
                    listener.accept(s);
                } catch (Exception ex) {
                    System.out.println("[SERVER] Error notificando listener de consola: " + ex.getMessage());
                }
            }
        } finally {
            consoleLock.unlock();
        }
    }

    public void removeClient(int idClient) {
        ClientThread removed = activeClients.remove(idClient);
        if (removed != null && removed.getEmail() != null) {
            clientsByEmail.remove(removed.getEmail(), removed);
        }
        writeConsole("[Cliente #" + idClient + "] DISCONNECTED");

    }

    public void registerClientEmail(String email, ClientThread client) {
        if (email != null && client != null) {
            clientsByEmail.put(email, client);
        }
    }

    public void unregisterClientEmail(String email, ClientThread client) {
        if (email != null && client != null) {
            clientsByEmail.remove(email, client);
        }
    }

    // Central broadcaster method: agrupa ráfagas de logins/logouts en un solo
    // broadcast diferido ~50 ms (una consulta + un snapshot para todos).
    public void broadcastUserStatus() {
        broadcastLock.lock();
        try {
            if (broadcastScheduled) {
                return;
            }
            broadcastScheduled = true;
        } finally {
            broadcastLock.unlock();
        }
        try {
            broadcastScheduler.schedule(this::flushUserStatusBroadcast,
                    BROADCAST_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
        } catch (RuntimeException ex) {
            broadcastLock.lock();
            try {
                broadcastScheduled = false;
            } finally {
                broadcastLock.unlock();
            }
            writeConsole("[SERVER] Error programando broadcast: " + ex.getMessage());
        }
    }

    private void flushUserStatusBroadcast() {
        broadcastLock.lock();
        try {
            broadcastScheduled = false;
        } finally {
            broadcastLock.unlock();
        }
        ArrayList<User> allUsers;
        try {
            allUsers = new UserDAO().getAllUsers();
        } catch (Exception ex) {
            writeConsole("[SERVER] Error obteniendo usuarios para broadcast: " + ex.getMessage());
            return;
        }
        if (allUsers == null) {
            writeConsole("[SERVER] No se pudo obtener la lista de usuarios para el broadcast.");
            return;
        }
        for (ClientThread client : activeClients.values()) {
            if (client.getEmail() != null) {
                client.enqueueUserListUpdate(allUsers);
            }
        }
    }

    public ClientThread findClientByUserEmail(String email) {
        if (email == null) {
            return null;
        }
        return clientsByEmail.get(email);
    }

}
