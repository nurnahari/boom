# BOOM Architecture, Deployment, Configuration & Testing Guide

## 1. Privacy & Data Separation Architecture
- **Firebase Authentication ONLY**: Used strictly for phone number verification (SMS OTP), session ID tokens, logout, and account deletion (`PhoneAuthRepository`). **No Firebase Firestore, Realtime Database, or Firebase Storage is used.**
- **Local Encrypted Vault (Android Device)**: All profiles, contacts, conversations, messages, groups, call history, and media references live in Room Database encrypted with **SQLCipher AES-256**, whose random 32-byte key is wrapped via **Android Keystore (`AES/GCM/NoPadding`)**. Media files stay inside `context.filesDir/boom_media/`. Android Auto Backup is disabled (`allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`).
- **Offline Message Delivery Strategy (No Persistent Cloud Storage)**:
  - All messages are encrypted on-device before leaving (`ECDH P-256 + HKDF-SHA256 + AES-256-GCM`).
  - If the recipient is offline, `companion-server/server.js` holds the opaque encrypted envelope **temporarily in memory** with a configurable TTL (`EPHEMERAL_QUEUE_TTL_MS`) and sends a data-only FCM wake-up signal (`{ wakeType: "wake_message" }` with zero message text).
  - As soon as the recipient device receives and stores the message locally, it emits `{ type: "ack", messageId }` and the server **immediately deletes** the envelope.
- **Zero-Knowledge Backups (Google Drive `appDataFolder`, WorkManager Auto-Backup, `.boombak` Export/Restore)**:
  - Uses Google OAuth (`https://www.googleapis.com/auth/drive.appdata`) + user-created Backup Password + 192-bit Recovery Key, plus optional portable `.boombak` file export/import via Android Storage Access Framework (zero storage permissions).
  - Both password and Recovery Key independently wrap a 256-bit random DEK using `PBKDF2-HMAC-SHA256` (310,000 iterations) + `AES-256-GCM`.
  - Scheduled daily Wi-Fi auto-backup (`BoomAutoBackupWorker`) wraps only the DEK inside Android Keystore—the user's Backup Password is never persisted to disk.
  - If both the backup password and Recovery Key are lost, there is **no hidden bypass**—the backup cannot be decrypted.

---

## 2. External Configuration Checklist

### A. Firebase Console (Phone Auth & FCM)
1. Open [Firebase Console](https://console.firebase.google.com/) and select your provisioned project (`gen-lang-client-0544605191`).
2. Go to **Authentication -> Sign-in method -> Phone** and enable **Phone** sign-in.
3. Ensure your debug/release **SHA-1** and **SHA-256** signing fingerprints are registered under **Project Settings -> Your apps -> Android** (`com.aistudio.boomchat.k7m2px`) and enable **Play Integrity API** in Google Cloud Console for SMS OTP verification.
4. For push wake-ups, ensure **Firebase Cloud Messaging API (V1)** is enabled and provide service account credentials (`GOOGLE_APPLICATION_CREDENTIALS`) to `companion-server`.

### B. Google Drive Backup OAuth
1. In **Google Cloud Console -> APIs & Services**, enable the **Google Drive API**.
2. Configure the **OAuth Consent Screen** and add the restricted/app scope `https://www.googleapis.com/auth/drive.appdata`.
3. Create an **Android OAuth 2.0 Client ID** matching package `com.aistudio.boomchat.k7m2px` and your SHA-1 signing certificate.

### C. Companion Node.js Server & coturn STUN/TURN

#### Option 1: Render.com Free Web Service + External Cron Keep-Alive
1. Push this repository to GitHub and connect it on [Render](https://render.com) via **Blueprint** (auto-reads root `render.yaml`) or **New Web Service** with `Root Directory: companion-server`.
2. Add optional environment variables in Render (`FIREBASE_SERVICE_ACCOUNT_JSON` for FCM wake-up pushes, and `TURN_URL` + `TURN_USERNAME` + `TURN_CREDENTIAL` from a free TURN provider like Metered.ca Open Relay or Cloudflare Calls TURN).
3. Configure a free external cron monitor (e.g. **cron-job.org** or **UptimeRobot**) to call `GET https://<your-app>.onrender.com/ping` every **10–14 minutes** so your single Free Web Service stays awake within Render's 750 free monthly instance hours.
4. Paste `https://<your-app>.onrender.com` into BOOM's **Settings -> About BOOM & Architecture** (the app auto-fills `wss://<your-app>.onrender.com`) and tap **Test & Wake Relay Server**.

#### Option 2: Docker Compose + coturn (Self-Hosted VPS / Oracle Always Free)
1. Copy `.env.example` to `.env` and `coturn.conf.example` to a matching secret (`TURN_SHARED_SECRET` = `static-auth-secret`).
2. Deploy both `boom-relay` and `coturn` behind HTTPS/WSS TLS (Nginx/Caddy/Cloud Run):
   ```bash
   cd companion-server
   docker compose up -d --build
   ```
   Or run directly with Node 20+:
   ```bash
   cd companion-server
   npm install
   export FIREBASE_PROJECT_ID="gen-lang-client-0544605191"
   export GOOGLE_APPLICATION_CREDENTIALS="/path/to/service-account.json"
   npm start
   ```
3. Enter your deployed URLs in **AI Studio Secrets** (`BOOM_SIGNALING_WS_URL`, `BOOM_API_BASE_URL`, `BOOM_TURN_URL`, `BOOM_TURN_USERNAME`, `BOOM_TURN_CREDENTIAL`) or configure them live in **Settings -> About BOOM & Architecture**. When `BOOM_TURN_URL` is omitted on Android, BOOM automatically requests time-limited HMAC or configured TURN credentials from `GET /api/turn-credentials`.

---

## 3. Build & Automated Test Commands
```bash
# Android debug APK & JVM unit tests
gradle :app:assembleDebug
gradle :app:testDebugUnitTest --tests "com.example.BoomSecurityAndAuthUnitTest" --tests "com.example.BoomPhase2UnitTest" --tests "com.example.ExampleUnitTest"

# Companion server integration tests
cd companion-server
npm install
npm test
```

---

## 4. Verification Checklist
| Feature Area | Status | Notes / External Dependency |
|---|---|---|
| Electric Blue-Purple Light/Dark Theme + EN/BN | Implemented | Local `Space Grotesk`, `Plus Jakarta Sans`, `Noto Sans Bengali` |
| Phone Auth (+880 default, OTP, countdown, resend, logout, delete) | Implemented | Requires enabling Phone Auth in Firebase Console |
| Encrypted SQLCipher Room DB + Keystore Key Wrapping | Implemented | `allowBackup=false` + XML exclusions verified |
| 1:1 & Group Chats (E2EE, reply, forward, edit, delete, reactions, voice, media) | Implemented | Cross-device live sync requires running `companion-server` |
| 1:1 & Multi-Peer Group WebRTC Calls (up to 6 peers), CallStyle Notifications, Ringtone | Implemented | Requires `companion-server` + coturn for cross-NAT calls |
| Contacts Sync (SHA-256 hashed discovery, block/unblock, invite) | Implemented | Uses `READ_CONTACTS` runtime flow; zero address-book upload |
| App Lock (PBKDF2 PIN + BiometricPrompt) & Privacy Settings | Implemented | Tested via JVM unit tests |
| WorkManager Auto-Backup, Google Drive `appDataFolder` & `.boombak` SAF Export/Restore | Implemented | Cloud Drive requires Google Drive API + Android OAuth Client ID |
| Hardened Relay Server (`server.js`), Docker Compose & `coturn` Credentials | Implemented | `node --test test/server.test.js` covers relay, queue ACK deletion, group calls & TURN HMAC |
