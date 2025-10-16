import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class ChatServer {
    public static final int PORT = 5000; // use 5000 to avoid privileged port requirements
    private ServerSocket serverSocket;
    // username -> ClientHandler
    private ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();

    public ChatServer() throws IOException {
        serverSocket = new ServerSocket(PORT);
        System.out.println("ChatServer started on port " + PORT);
        acceptLoop();
    }

    private void acceptLoop() {
        while (true) {
            try {
                Socket socket = serverSocket.accept();
                System.out.println("New connection from " + socket.getInetAddress());
                // Each connection gets its own handler thread
                ClientHandler handler = new ClientHandler(socket, this);
                new Thread(handler).start();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    // Register client after successful login. Returns false if username already exists.
    public boolean registerClient(String username, ClientHandler handler) {
        if (username == null || username.trim().isEmpty()) return false;
        // putIfAbsent returns previous value; if null means we succeeded
        return clients.putIfAbsent(username, handler) == null;
    }

    public void unregisterClient(String username) {
        if (username != null) {
            clients.remove(username);
            broadcastSystem(username + " left the chat.");
            broadcastUserList();
            System.out.println("Unregistered " + username);
        }
    }

    // Broadcast a system message (notifications)
    public void broadcastSystem(String message) {
        String payload = "SYSTEM::" + message;
        broadcastRaw(payload);
    }

    // Broadcast user list to everyone
    public void broadcastUserList() {
        StringBuilder sb = new StringBuilder();
        for (String u : clients.keySet()) {
            if (sb.length() > 0) sb.append(",");
            sb.append(u);
        }
        String payload = "USER_LIST::" + sb.toString();
        broadcastRaw(payload);
    }

    // Broadcast group message
    public void broadcastMessage(String sender, String message) {
        String payload = "MSG::" + sender + "::" + message;
        broadcastRaw(payload);
    }

    // Send private message (to recipient only)
    public boolean sendPrivateMessage(String sender, String recipient, String message) {
        ClientHandler target = clients.get(recipient);
        if (target != null) {
            String payload = "PM::" + sender + "::" + message;
            target.send(payload);
            return true;
        }
        return false;
    }

    // Broadcast raw payload to all clients
    private void broadcastRaw(String payload) {
        for (ClientHandler ch : clients.values()) {
            ch.send(payload);
        }
    }

    public static void main(String[] args) {
        try {
            new ChatServer();
        } catch (IOException e) {
            System.err.println("Failed to start server:");
            e.printStackTrace();
        }
    }
}

class ClientHandler implements Runnable {
    private Socket socket;
    private ChatServer server;
    private DataInputStream din;
    private DataOutputStream dout;
    private String username;

    public ClientHandler(Socket socket, ChatServer server) throws IOException {
        this.socket = socket;
        this.server = server;
        din = new DataInputStream(socket.getInputStream());
        dout = new DataOutputStream(socket.getOutputStream());
    }

    @Override
    public void run() {
        try {
            // Expect first message to be LOGIN::username
            while (!socket.isClosed()) {
                String msg = null;
                try {
                    msg = din.readUTF();
                } catch (EOFException eof) {
                    // Client closed connection
                    break;
                }
                if (msg == null) break;

                if (msg.startsWith("LOGIN::")) {
                    String requested = msg.substring("LOGIN::".length()).trim();
                    boolean ok = server.registerClient(requested, this);
                    if (ok) {
                        username = requested;
                        send("LOGIN_SUCCESS");
                        server.broadcastSystem(username + " joined the chat.");
                        server.broadcastUserList();
                        System.out.println(username + " logged in.");
                    } else {
                        send("LOGIN_FAILURE::Username already taken");
                        // optionally close connection if you want:
                        // closeConnection();
                    }
                } else if (msg.startsWith("MSG::")) {
                    String message = msg.substring("MSG::".length());
                    if (username != null) {
                        server.broadcastMessage(username, message);
                        System.out.println("GROUP from " + username + ": " + message);
                    } else {
                        send("SYSTEM::You must login first.");
                    }
                } else if (msg.startsWith("PM::")) {
                    // PM::recipient::message
                    String body = msg.substring("PM::".length());
                    String[] parts = body.split("::", 2);
                    if (parts.length == 2) {
                        String recipient = parts[0];
                        String message = parts[1];
                        boolean sent = server.sendPrivateMessage(username, recipient, message);
                        if (!sent) {
                            send("SYSTEM::User '" + recipient + "' not found/online.");
                        } else {
                            // optionally echo to sender
                            send("PM::" + username + "::" + message);
                        }
                        System.out.println("PM from " + username + " to " + recipient + ": " + message);
                    } else {
                        send("SYSTEM::Invalid PM format.");
                    }
                } else if (msg.startsWith("LOGOUT::")) {
                    String leaving = msg.substring("LOGOUT::".length()).trim();
                    // Remove and close
                    server.unregisterClient(username);
                    closeConnection();
                    break;
                } else {
                    send("SYSTEM::Unknown command.");
                }
            }
        } catch (IOException e) {
            // Connection broke unexpectedly; unregister user
            // e.printStackTrace();
        } finally {
            // cleanup
            if (username != null) server.unregisterClient(username);
            closeConnection();
        }
    }

    public synchronized void send(String message) {
        try {
            dout.writeUTF(message);
            dout.flush();
        } catch (IOException e) {
            // If send fails, close connection & unregister
            closeConnection();
        }
    }

    private void closeConnection() {
        try { if (din != null) din.close(); } catch (Exception ex) {}
        try { if (dout != null) dout.close(); } catch (Exception ex) {}
        try { if (socket != null && !socket.isClosed()) socket.close(); } catch (Exception ex) {}
    }
}
