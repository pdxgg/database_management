My DB App Portable
==================

This package contains My DB App and its Java runtime. Java, Node.js, Maven,
and Nginx do not need to be installed on the target computer.

The application only listens on 127.0.0.1:9006.

Directories:
- app/       Application JAR, Vue frontend, and runtime libraries
- runtime/   Java runtime for this operating system and CPU architecture
- config/    Portable runtime configuration
- data/      Encrypted database connection profiles and local secret key
- logs/      Application logs

macOS:
1. Double-click start.command, or run ./start.sh in Terminal.
2. Open http://127.0.0.1:9006 if the browser does not open automatically.
3. Double-click stop.command, or run ./stop.sh to stop the application.

Windows:
1. Double-click start.bat.
2. Open http://127.0.0.1:9006 if the browser does not open automatically.
3. Double-click stop.bat to stop the application.

Move or back up the complete data/ directory if saved connection profiles
need to be migrated. connections.json cannot be decrypted without secret.key.
