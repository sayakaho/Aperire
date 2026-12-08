# Privacy Policy for Aperire

<!-- LAST_UPDATED -->

**Aperire** is an open-source, local-first Android e-book reader. We respect your privacy and design the app so that your books, reading habits, and notes remain under your control.

## 1. Data We Do Not Collect

Aperire does **not** operate any backend servers, analytics pipelines, crash telemetry collectors, or advertising SDKs. The developers of Aperire never collect, transmit, sell, or share your personal information, reading library, reading progress, or bookmarks.

## 2. Local Data Storage

All application data is stored locally on your device inside Aperire's private storage:

- Imported e-book files (`EPUB`, `MOBI`, `AZW3`, `TXT`), custom fonts, and extracted book covers.
- Reading progress, bookmarks, bookshelf categories, reading history, and preferences (stored in a local Room database and DataStore).
- Optional cloud credentials and tokens (WebDAV passwords, S3 secret access keys, and Google / OneDrive OAuth tokens), encrypted at rest using Android Keystore (`AES-GCM`).

You can inspect, back up, or clear this data at any time from **Settings → Storage & Backup**, or remove all local data by uninstalling the app.

## 3. Optional Cloud Sync & Third-Party Services

Cloud sync is completely optional and disabled by default. When you explicitly enable a sync service, Aperire communicates directly from your device to the provider you choose:

### Google Drive

If you choose to sign in with Google and connect Google Drive:

- **Authentication & Profile Information**: Aperire uses standard OAuth 2.0 Authorization Code Flow with PKCE directly against Google's identity endpoints (`accounts.google.com`, `oauth2.googleapis.com`, and `openidconnect.googleapis.com`) without Google Play Services. It reads your basic Google account profile (display name, email address, and profile photo) solely to display your signed-in status inside the app.
- **Google Drive Access (Incremental Permissions)**:
  - **App-private storage (`https://www.googleapis.com/auth/drive.appdata`)**: Requested upon enabling Google Drive sync, used exclusively to store and synchronize your reading progress, bookmarks, bookshelf categories, reading history, and app settings inside Aperire's hidden AppData folder.
  - **App-managed book folder (`https://www.googleapis.com/auth/drive.file`)**: Requested incrementally only when you explicitly upload local e-books to Google Drive or browse/download books from Aperire's dedicated `Aperire` folder. This scope only grants access to files and folders created by Aperire and cannot view or modify any other files in your Google Drive.
- **Local Token Storage & Direct Communication (No Backend Servers)**: Aperire is a purely client-side Android application. Access and refresh tokens are encrypted at rest on your device using Android Keystore (`AES-GCM`). All Google API requests are made directly from your device to Google's APIs (`googleapis.com`) without any intermediate server controlled by the developers or any third party.
- **Limited Use Disclosure**: Aperire's use and transfer to any other app of information received from Google APIs will adhere to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements. We do not use Google user data for advertising, profiling, or training AI/ML models, and we never share it with third parties.
- **Revoking Access**: You can sign out in **Settings → Cloud Sync** at any time, and revoke Aperire's permissions or delete its AppData folder from your [Google Account Permissions](https://myaccount.google.com/permissions).

### OneDrive

If you choose to sign in with Microsoft and connect OneDrive:

- **Authentication & Scopes**: Aperire uses OAuth 2.0 Authorization Code Flow with PKCE directly against Microsoft identity endpoints (`login.microsoftonline.com`) and Microsoft Graph (`graph.microsoft.com`), requesting `openid`, `profile`, `User.Read`, `offline_access`, `Files.ReadWrite.AppFolder`, and `Files.ReadWrite`.
- **Usage**: Your basic profile is used solely to display your signed-in status inside the app; OneDrive AppFolder storage is used for syncing reading progress, bookmarks, categories, reading history, and settings; and general OneDrive access is used only when you explicitly browse, download, or upload e-books in folders you choose.
- **Local Token Storage & Direct Communication**: Access and refresh tokens are encrypted at rest on your device using Android Keystore (`AES-GCM`) and are sent directly to Microsoft's APIs without any intermediate server controlled by Aperire.
- **Revoking Access**: You can sign out in **Settings → Cloud Sync** at any time, and revoke Aperire's permissions from your [Microsoft Account Privacy & App Permissions](https://account.live.com/consent/Manage).

### WebDAV

If you configure a WebDAV server (including a self-hosted NAS or Alist instance):

- Aperire connects directly to the server URL you specify using your configured credentials.
- Both `HTTPS` (recommended) and `HTTP` (intended for trusted local networks / NAS) are supported based on your explicit selection.
- No intermediate server controlled by Aperire ever receives your credentials or files.

### S3-Compatible Storage

If you configure an S3-compatible object storage service (such as AWS S3, Cloudflare R2, MinIO, or similar providers):

- Aperire connects directly to the endpoint and bucket you specify using AWS Signature Version 4.
- Your Secret Access Key is encrypted at rest on your device using Android Keystore (`AES-GCM`).
- No intermediate server controlled by Aperire ever receives your credentials or files.

### Online Cover Search

Online cover search is completely optional and never runs automatically in the background. When you explicitly search for a replacement cover in the book cover customizer, Aperire sends only the search query you enter directly to the provider you choose:

- **Bangumi** (`api.bgm.tv`)
- **Google Books** (`www.googleapis.com/books/v1/volumes`)
- **Bing Images** (`www.bing.com`)

Selected cover images are downloaded directly to your device's local app storage.

### GitHub Update Check & Changelog

When you manually tap **Check for updates** or open **Changelog** in **Settings → About**, Aperire sends a standard HTTPS `GET` request to the public GitHub Releases API (`api.github.com/repos/sayakaho/Aperire/releases`) to check for newer versions or display release notes. No personal or device-identifying data is included.

## 4. Permissions

- **Storage / SAF (`ACTION_OPEN_DOCUMENT`, `ACTION_VIEW`, `ACTION_SEND`)**: Used only to read book files, custom fonts, or backup folders you explicitly select or share into Aperire.
- **Network (`INTERNET`, `ACCESS_NETWORK_STATE`)**: Used only for user-initiated cloud sync, cloud folder transfers, online cover search, and manual update/changelog checks.
- **Notifications & Foreground Services (`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`)**: Used only to display active Text-to-Speech (TTS) playback controls and cloud book transfer progress.
- **App Updates (`REQUEST_INSTALL_PACKAGES`)**: Used only when you explicitly download a new Aperire release in **Settings → About** and tap to launch Android's package installer for that APK.

## 5. Children's Privacy

Aperire does not knowingly collect personal information from anyone, including children under 13.

## 6. Changes & Contact

Updates to this Privacy Policy will be published in this document in the [Aperire GitHub repository](https://github.com/sayakaho/Aperire) and at [aperire.dollchestra.com/privacy](https://aperire.dollchestra.com/privacy). For questions or privacy inquiries, please email [contact@dollchestra.com](mailto:contact@dollchestra.com) or open an issue on [GitHub Issues](https://github.com/sayakaho/Aperire/issues).
