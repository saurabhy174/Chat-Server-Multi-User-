import java.net.*;
import java.io.*;
import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.text.*;
import java.text.SimpleDateFormat;
import java.util.Date;

public class ChatClientUI {
    private JFrame loginFrame, chatFrame;
    private JTextField usernameField;
    private JPasswordField passwordField;
    private JButton loginBtn, sendBtn, logoutBtn;
    private JTextPane chatPane;
    private DefaultListModel<String> userListModel;
    private JList<String> userList;
    private JTextField messageField;
    private JCheckBox darkModeToggle;
    private Socket socket;
    private DataInputStream din;
    private DataOutputStream dout;
    private String username;
    private SimpleDateFormat sdf = new SimpleDateFormat("HH:mm");

    private Color bgColor = Color.WHITE;
    private Color fgColor = Color.BLACK;
    private Color privateMsgColor = Color.BLUE;
    private Color systemMsgColor = Color.GRAY;

    public ChatClientUI() {
        buildLoginUI();
        buildChatUI();
        loginFrame.setVisible(true);
    }

    private void buildLoginUI() {
        loginFrame = new JFrame("Login");
        loginFrame.setSize(300, 200);
        loginFrame.setLayout(null);
        loginFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JLabel userLabel = new JLabel("Username:");
        userLabel.setBounds(20, 20, 80, 25);
        loginFrame.add(userLabel);

        usernameField = new JTextField();
        usernameField.setBounds(100, 20, 160, 25);
        loginFrame.add(usernameField);

        JLabel passLabel = new JLabel("Password:");
        passLabel.setBounds(20, 60, 80, 25);
        loginFrame.add(passLabel);

        passwordField = new JPasswordField();
        passwordField.setBounds(100, 60, 160, 25);
        loginFrame.add(passwordField);

        loginBtn = new JButton("Login");
        loginBtn.setBounds(100, 110, 160, 25);
        loginFrame.add(loginBtn);
        loginBtn.addActionListener(e -> doLogin());
    }

    private void buildChatUI() {
        chatFrame = new JFrame("Chat");
        chatFrame.setSize(750, 500);
        chatFrame.setLayout(null);
        chatFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JLabel usersLabel = new JLabel("Online Users:");
        usersLabel.setBounds(580, 10, 150, 25);
        chatFrame.add(usersLabel);

        userListModel = new DefaultListModel<>();
        userList = new JList<>(userListModel);
        JScrollPane userScroll = new JScrollPane(userList);
        userScroll.setBounds(580, 40, 150, 350);
        chatFrame.add(userScroll);

        chatPane = new JTextPane();
        chatPane.setEditable(false);
        JScrollPane chatScroll = new JScrollPane(chatPane);
        chatScroll.setBounds(20, 20, 540, 350);
        chatFrame.add(chatScroll);

        messageField = new JTextField();
        messageField.setBounds(20, 390, 450, 30);
        chatFrame.add(messageField);

        sendBtn = new JButton("Send");
        sendBtn.setBounds(480, 390, 80, 30);
        chatFrame.add(sendBtn);

        logoutBtn = new JButton("Logout");
        logoutBtn.setBounds(580, 400, 150, 30);
        chatFrame.add(logoutBtn);

        darkModeToggle = new JCheckBox("Dark Mode");
        darkModeToggle.setBounds(580, 370, 150, 25);
        chatFrame.add(darkModeToggle);

        sendBtn.addActionListener(e -> sendMessage());
        messageField.addActionListener(e -> sendMessage());
        logoutBtn.addActionListener(e -> doLogout());
        darkModeToggle.addActionListener(e -> toggleDarkMode(darkModeToggle.isSelected()));
    }

    private void doLogin() {
        String uname = usernameField.getText().trim();
        String pwd = new String(passwordField.getPassword()).trim();
        if (uname.isEmpty() || pwd.isEmpty()) {
            JOptionPane.showMessageDialog(loginFrame, "Enter username and password");
            return;
        }

        try {
            socket = new Socket("localhost", 5000);
            din = new DataInputStream(socket.getInputStream());
            dout = new DataOutputStream(socket.getOutputStream());

            new Thread(new IncomingReader()).start();
            dout.writeUTF("LOGIN::" + uname + "::" + pwd);
            dout.flush();
            username = uname;
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(loginFrame, "Unable to connect to server");
        }
    }

    private void sendMessage() {
        String msg = messageField.getText().trim();
        if (msg.isEmpty()) return;
        String selectedUser = userList.getSelectedValue();
        try {
            if (selectedUser != null && !selectedUser.equals(username)) {
                dout.writeUTF("PM::" + selectedUser + "::" + msg);
                appendMessage("You (to " + selectedUser + "): " + msg, privateMsgColor, true);
            } else {
                dout.writeUTF("MSG::" + msg);
                appendMessage("You: " + msg, fgColor, true);
            }
            messageField.setText("");
        } catch (IOException ex) {
            appendMessage("SYSTEM: Failed to send message.", systemMsgColor, false);
        }
    }

    private void doLogout() {
        try {
            if (dout != null) {
                dout.writeUTF("LOGOUT::" + username);
                dout.flush();
            }
        } catch (IOException e) {}
        finally {
            closeConnection();
            chatFrame.setVisible(false);
            loginFrame.setVisible(true);
        }
    }

    private void toggleDarkMode(boolean dark) {
        if (dark) {
            bgColor = Color.DARK_GRAY;
            fgColor = Color.WHITE;
            privateMsgColor = Color.CYAN;
            systemMsgColor = Color.LIGHT_GRAY;
        } else {
            bgColor = Color.WHITE;
            fgColor = Color.BLACK;
            privateMsgColor = Color.BLUE;
            systemMsgColor = Color.GRAY;
        }
        chatPane.setBackground(bgColor);
        chatPane.setForeground(fgColor);
        messageField.setBackground(bgColor);
        messageField.setForeground(fgColor);
        userList.setBackground(bgColor);
        userList.setForeground(fgColor);
        chatFrame.getContentPane().setBackground(bgColor);
    }

    private void appendMessage(String msg, Color color, boolean timestamp) {
        SwingUtilities.invokeLater(() -> {
            try {
                StyledDocument doc = chatPane.getStyledDocument();
                Style style = chatPane.addStyle("Style", null);
                StyleConstants.setForeground(style, color);
                StyleConstants.setBold(style, timestamp);
                String time = timestamp ? "[" + sdf.format(new Date()) + "] " : "";
                doc.insertString(doc.getLength(), time + msg + "\n", style);
                chatPane.setCaretPosition(doc.getLength());
            } catch (BadLocationException e) {
                e.printStackTrace();
            }
        });
    }

    private void updateUserList(String csv) {
        SwingUtilities.invokeLater(() -> {
            userListModel.clear();
            if (csv == null || csv.trim().isEmpty()) return;
            String[] users = csv.split(",");
            for (String u : users) userListModel.addElement(u);
        });
    }

    private void closeConnection() {
        try { if (din != null) din.close(); } catch (Exception ex) {}
        try { if (dout != null) dout.close(); } catch (Exception ex) {}
        try { if (socket != null && !socket.isClosed()) socket.close(); } catch (Exception ex) {}
    }

    private class IncomingReader implements Runnable {
        public void run() {
            try {
                while (!socket.isClosed()) {
                    String msg = din.readUTF();
                    if (msg.equals("LOGIN_SUCCESS")) {
                        SwingUtilities.invokeLater(() -> {
                            loginFrame.setVisible(false);
                            chatFrame.setVisible(true);
                        });
                        appendMessage("Login successful as " + username, systemMsgColor, false);
                    } else if (msg.startsWith("LOGIN_FAILURE::")) {
                        String reason = msg.substring("LOGIN_FAILURE::".length());
                        JOptionPane.showMessageDialog(loginFrame, "Login failed: " + reason);
                        closeConnection();
                    } else if (msg.startsWith("USER_LIST::")) {
                        updateUserList(msg.substring("USER_LIST::".length()));
                    } else if (msg.startsWith("MSG::")) {
                        String[] parts = msg.substring(5).split("::", 2);
                        if (parts.length == 2) appendMessage(parts[0] + ": " + parts[1], fgColor, false);
                    } else if (msg.startsWith("PM::")) {
                        String[] parts = msg.substring(4).split("::", 2);
                        if (parts.length == 2) appendMessage("(private) " + parts[0] + ": " + parts[1], privateMsgColor, false);
                    } else if (msg.startsWith("SYSTEM::")) {
                        appendMessage(msg.substring(8), systemMsgColor, false);
                    }
                }
            } catch (IOException e) {
                appendMessage("Disconnected from server.", systemMsgColor, false);
            } finally {
                closeConnection();
                SwingUtilities.invokeLater(() -> {
                    chatFrame.setVisible(false);
                    loginFrame.setVisible(true);
                });
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ChatClientUI::new);
    }
}
