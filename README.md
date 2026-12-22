# Real-Time Java Chat Application

A beginner-friendly desktop chat project built with Java 17, Swing, TCP sockets, multithreading, JDBC, MySQL and Log4j2.

## Features
- User registration and login
- Real-time multi-user group chat
- Swing desktop interface
- One server thread per connected client
- MySQL persistence using JDBC and prepared statements
- PBKDF2 password hashing (passwords are not stored as plain text)
- Log4j2 application logs
- DAO and Singleton design patterns

## Requirements
- JDK 17+
- Maven
- MySQL Server 8+
- IntelliJ IDEA / Eclipse / VS Code (Java extensions)

## 1. Create the database
Open MySQL Workbench or a MySQL terminal and run `database/schema.sql`.

## 2. Configure the database
Set environment variables before starting the server:

**Windows PowerShell**
```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/java_chat_app"
$env:DB_USER="root"
$env:DB_PASSWORD="your_mysql_password"
```

**macOS / Linux**
```bash
export DB_URL="jdbc:mysql://localhost:3306/java_chat_app"
export DB_USER="root"
export DB_PASSWORD="your_mysql_password"
```

If the variables are not set, the application uses `jdbc:mysql://localhost:3306/java_chat_app`, username `root`, and an empty password. Change these defaults in `Database.java` if required.

## 3. Build the project
From the project folder:
```bash
mvn clean compile
```

## 4. Start the server
Open terminal 1:
```bash
mvn exec:java -Dexec.mainClass="com.gokul.chat.server.ChatServer"
```

Expected message: `Chat server started on port 5000`.

## 5. Start clients
Open terminal 2 (and additional terminals for more users):
```bash
mvn exec:java -Dexec.mainClass="com.gokul.chat.client.ChatClient"
```
Login or register. Use `localhost` and port `5000` when prompted.

## How it works
1. The Swing client connects to the server using a TCP socket.
2. Registration/login details are sent to the server.
3. The server validates credentials through the UserDAO and MySQL.
4. After login, the client can send messages.
5. The server broadcasts each message to all logged-in clients.
6. Each client is handled on a separate server thread.

## Project structure
```text
src/main/java/com/gokul/chat/
  client/ChatClient.java
  client/ChatWindow.java
  server/ChatServer.java
  server/ClientHandler.java
  dao/UserDAO.java
  model/User.java
  util/Database.java
  util/PasswordUtil.java
  util/Protocol.java
  util/Log.java
src/main/resources/log4j2.xml
database/schema.sql
```

## Protocol
The client and server use simple UTF-8 text lines. User-provided fields are Base64 encoded to keep delimiters/newlines from breaking the protocol.
- `REGISTER|base64(username)|base64(password)`
- `LOGIN|base64(username)|base64(password)`
- Server replies `OK|...` or `ERR|...`
- `MSG|base64(message)` sends a chat message after login.
- `QUIT` closes the session.

## Notes
- This is an educational local-network project, not a production-ready messenger.
- For real deployment, use TLS, rate limiting, secure session management, stronger account policies and privacy controls.
- Keep your database password private. Do not upload it to GitHub.
