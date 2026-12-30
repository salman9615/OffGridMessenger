# OffGrid Messenger

Package: `com.example.offgridmessenger`

## Open and run
1. Open this folder in Android Studio (JDK 17).
2. Allow Gradle sync and install Android SDK Platform 35 / Build Tools.
3. Run the `app` configuration on an emulator or Android device.

The project uses Java, XML layouts, ViewBinding, Material 3 Components, RecyclerView, ConstraintLayout, CoordinatorLayout and Fragment. Dependencies are declared in `app/build.gradle`. ViewBinding is enabled with `buildFeatures { viewBinding true }`.

## Features
- Material 3 theme, Android 12+ Splash Screen API, Edge-to-Edge display, and Predictive Back Gesture handling (`OnBackPressedCallback`).
- Splash, Login, Register, Forgot/Reset password (verified with PBKDF2 hashed recovery codes & attempt lockout), Home dashboard, TabLayout + Navigation Drawer, Options / Context / Popup menus.
- Offline P2P mesh chat over Google Nearby Connections: text, photos (Activity Result API / Photo Picker), voice notes, chunked reliable transport, reply, emoji reactions, copy, delete.
- WhatsApp-style UI: date separators, sent / queued ticks (`🕓`, `⌛`, `✓`), typing indicator, last-seen timestamp, real-time chat search, pinned chats, editable profile, and new recovery code generation.
- Passwords and recovery codes are stored as salted PBKDF2 hashes (600,000 iterations).
- Background execution & OEM battery optimization guide, offline crash logger queue, and analytics-free privacy policy.

## Identity and message protocol
- **Identity.** Every account has a permanent UUID (`users.userId`, created at registration). Devices announce `<uuid>|<display name>` when advertising. Peers, chats, pairing, last seen and notifications are all keyed by that ID. The name is only a label: two people may share one, and a name never selects a chat or a connection.
- **Packets.** Every message is one JSON object (`MeshPacket`):
  `{"v":1,"id","type","senderId","senderName","recipientId","ttl","timestamp","body"}`.
  Types: `text` (with optional `reply`), `image`, `audio`, `react`, `delete`, `typing`. Reactions and deletes point at a message by its `id`. Packets that fail validation are dropped.
- **Large messages** are split by a small transport framing (`CHK|id|index|total|data`) and rebuilt before the JSON is parsed. Chunk expiration resets 30s from the last received chunk to ensure large voice notes and photos complete reliably over slow links.
- **Upgrading.** Database version 6 migrates in place. Old chats are kept as read-only history under `legacy:<name>`; they are never linked to a new peer by name and their queued messages are not sent.
- Unit tests for the packet format and mesh logic are in `app/src/test` (`./gradlew testDebugUnitTest`).

## Screens
Splash, Login, Register, Recovery Code, Forgot Password, Reset Password, Home (Dashboard / Chats / Nearby Radar / Profile), Chat, Connection Request dialog, Permission Explanation dialog, Crash Log Viewer dialog, and Privacy Policy dialog.
