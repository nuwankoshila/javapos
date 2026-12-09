# SmartPOS – Installation Guide

## Prerequisites

| Component | Version | Location |
|-----------|---------|----------|
| Zulu JDK 21 | 21.0.11 | `C:\zulu21.50.19-ca-jdk21.0.11-win_x64` |
| Apache NetBeans IDE | 25 | — |
| PostgreSQL | 14+ | localhost or LAN server |
| Maven | 3.9+ | bundled with NetBeans |

---

## 1. PostgreSQL Setup

### Install PostgreSQL (Windows)
1. Download from https://www.postgresql.org/download/windows/
2. Install with default settings
3. Set a strong `postgres` superuser password

### Create the SmartPOS database
```sql
-- Connect as postgres superuser
CREATE USER smartpos_user WITH PASSWORD 'your_secure_password';
CREATE DATABASE smartpos OWNER smartpos_user;
GRANT ALL PRIVILEGES ON DATABASE smartpos TO smartpos_user;

-- Connect to smartpos database and run:
\c smartpos
\i database/schema.sql
\i database/indexes.sql
```

### Run the schema
```bash
psql -U smartpos_user -d smartpos -f database/schema.sql
```

---

## 2. Configure the Application

Edit `config/application.properties`:

```properties
# PostgreSQL connection
db.postgres.host=localhost          # or IP of your server PC on the LAN
db.postgres.port=5432
db.postgres.name=smartpos
db.postgres.username=smartpos_user
db.postgres.password=your_secure_password

# Shop details
app.shop.name=My Shop Name
app.shop.phone=+1 234 567 8900

# Terminal ID (unique per workstation)
app.terminal.id=TERMINAL-01         # Change to TERMINAL-02, 03 etc. on other PCs

# Currency
pos.currency.symbol=Rs.
pos.currency.code=LKR
```

---

## 3. Build with NetBeans

1. Open NetBeans IDE 25
2. **File → Open Project** → select the `SmartPOS` folder
3. NetBeans will detect the Maven project
4. Set JDK: **Tools → Java Platforms → Add Platform** → point to `C:\zulu21.50.19-ca-jdk21.0.11-win_x64`
5. Right-click project → **Properties → Libraries** → Java Platform → select Zulu JDK 21
6. Right-click project → **Clean and Build**
7. Right-click project → **Run**

### Maven command line build
```bash
set JAVA_HOME=C:\zulu21.50.19-ca-jdk21.0.11-win_x64
mvn clean package -DskipTests
java -jar target/SmartPOS-1.0.0.jar
```

---

## 4. First Login

Default credentials:
- **Username:** `admin`
- **Password:** `admin123`

**Change this immediately** after first login via Users → Edit → Reset Password.

---

## 5. Multi-Workstation Setup

### Server PC (Central)
- Install PostgreSQL here
- Set `db.postgres.host=localhost`
- Ensure Windows Firewall allows port 5432 from LAN

### Cashier PCs (Clients)
- Install SmartPOS application
- Set `db.postgres.host=192.168.1.X` (IP of server PC)
- Set unique `app.terminal.id=TERMINAL-02` etc.
- No PostgreSQL needed on client PCs

### Test LAN connectivity
```bash
# From client PC:
telnet 192.168.1.X 5432
```

---

## 6. Google Sheets Integration (Optional)

### Create Google Cloud Project
1. Go to https://console.cloud.google.com
2. Create a new project: "SmartPOS"
3. Enable **Google Sheets API**
4. Create a Service Account: IAM → Service Accounts → Create
5. Download JSON credentials → save as `config/google-credentials.json`

### Create the Spreadsheet
1. Create a new Google Sheet
2. Share it with the service account email (Editor access)
3. Copy the Spreadsheet ID from the URL:
   `https://docs.google.com/spreadsheets/d/SPREADSHEET_ID_HERE/edit`

### Configure
```properties
google.sheets.enabled=true
google.sheets.spreadsheet.id=YOUR_SPREADSHEET_ID
google.credentials.path=config/google-credentials.json
```

---

## 7. Mobile Dashboard (Google Apps Script)

1. Open your Google Spreadsheet
2. **Extensions → Apps Script**
3. Create these files and paste the contents from `apps-script/`:
   - `Code.gs`
   - `Dashboard.html`
   - `Styles.html`
   - `Scripts.html`
4. Set Script Properties: **Project Settings → Script Properties**
   - `SHOP_NAME` = `My Shop Name`
5. **Deploy → New Deployment → Web App**
   - Execute as: Me
   - Who has access: Anyone with Google account (or specific users)
6. Copy the Web App URL and bookmark on your phone

---

## 8. Offline Operation

SmartPOS is designed to work without internet:

| Condition | Behaviour |
|-----------|-----------|
| Internet down | All POS operations continue normally |
| PostgreSQL server down | Switches to local SQLite automatically |
| Both down | SQLite stores all sales locally |
| Reconnected | Automatically syncs pending records |

The status indicator in the top-right shows current connectivity:
- 🟢 Green = Online & synced
- 🟠 Orange = Online, sync pending
- 🔵 Blue = Syncing in progress
- ⚫ Red/Black = Offline

---

## 9. Database Backup

### Automated backup (Windows Task Scheduler)
Create `backup.bat`:
```bat
set PGPASSWORD=your_password
pg_dump -h localhost -U smartpos_user -d smartpos -f "C:\Backups\smartpos_%date:~-4,4%%date:~-7,2%%date:~-10,2%.sql"
```

Schedule to run daily at midnight.

### Manual backup
Go to **Settings → Backup Database** in the application.

---

## 10. Troubleshooting

| Problem | Solution |
|---------|----------|
| Cannot connect to PostgreSQL | Check host/port in `application.properties`; verify firewall |
| Offline mode activated unexpectedly | Check LAN cable/WiFi; verify server PC is running |
| Sync not working | Check Google credentials; verify spreadsheet ID |
| Login fails | Check database connection; try with SQLite offline |
| Application won't start | Verify JAVA_HOME points to Zulu JDK 21 |

For logs, check: `logs/smartpos.log`
