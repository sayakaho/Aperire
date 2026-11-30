# Privacy Policy for Aperire

*Last updated: November 30, 2026*

**Aperire** is an open-source, local-first Android e-book reader. We respect your privacy and design the app so that your books, reading habits, and notes remain under your control.

## 1. Data We Do Not Collect

Aperire does **not** operate any backend servers, analytics pipelines, crash telemetry collectors, or advertising SDKs. The developers of Aperire never collect, transmit, sell, or share your personal information, reading library, reading progress, highlights, or annotations.

## 2. Local Data Storage

All application data is stored locally on your device inside Aperire's private storage:

- Imported e-book files (`EPUB`, `MOBI`, `AZW3`, `TXT`), custom fonts, and extracted book covers.
- Reading progress, bookmarks, highlights, annotations, bookshelf categories, reading history, and preferences (stored in a local Room database and DataStore).
- Optional WebDAV credentials, encrypted at rest using Android Keystore (`AES-GCM`).

You can inspect, back up, or clear this data at any time from **Settings → Storage & Backup**, or remove all local data by uninstalling the app.

## 3. Optional Cloud Sync & Third-Party Services

Cloud sync is completely optional and disabled by default. When you explicitly enable a sync service, Aperire communicates directly from your device to the provider you choose:

### Google Drive

If you choose to sign in with Google and connect Google Drive:

- **Profile Information**: Aperire reads your basic Google account profile (display name, email address, and profile photo) solely to display your signed-in status inside the app.
- **Google Drive Access**:
  - App-private storage (`drive.appdata`) is used exclusively to sync your reading progress, bookmarks, annotations, categories, reading history, and settings.
  - Read/file access (`drive.file` / user-selected folders) is used only when you explicitly browse cloud folders to download or upload books.
- **Limited Use Disclosure**: Aperire's use and transfer of information received from Google APIs strictly adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements. We do not use Google user data for advertising, profiling, or training AI/ML models, and we never share it with third parties.
- **Revoking Access**: You can sign out in **Settings → Cloud Sync** at any time, and revoke Aperire's permissions or delete its AppData folder from your [Google Account Permissions](https://myaccount.google.com/permissions).

### WebDAV

If you configure a WebDAV server (including a self-hosted NAS or Alist instance):

- Aperire connects directly to the server URL you specify using your configured credentials.
- Both `HTTPS` (recommended) and `HTTP` (intended for trusted local networks / NAS) are supported based on your explicit selection.
- No intermediate server controlled by Aperire ever receives your credentials or files.

### GitHub Update Check

When you manually tap **Check for updates** in **Settings → About**, Aperire sends a standard HTTPS `GET` request to the public GitHub Releases API (`api.github.com/repos/sayakaho/Aperire/releases/latest`) to check whether a newer version is available. No personal or device-identifying data is included.

## 4. Permissions

- **Storage / SAF (`ACTION_OPEN_DOCUMENT`, `ACTION_VIEW`, `ACTION_SEND`)**: Used only to read book files, custom fonts, or backup folders you explicitly select or share into Aperire.
- **Network (`INTERNET`, `ACCESS_NETWORK_STATE`)**: Used only for user-initiated cloud sync, cloud folder transfers, and manual update checks.
- **Notifications & Foreground Services (`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`)**: Used only to display active Text-to-Speech (TTS) playback controls and cloud book transfer progress.

## 5. Children's Privacy

Aperire does not knowingly collect personal information from anyone, including children under 13.

## 6. Changes & Contact

Updates to this Privacy Policy will be published in this document in the [Aperire GitHub repository](https://github.com/sayakaho/Aperire). For questions or privacy inquiries, please open an issue on [GitHub Issues](https://github.com/sayakaho/Aperire/issues).
