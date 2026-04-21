# Fast Mac Share — Android App

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

Send files from your Phone to a specific folder on your Mac in one tap.

## How it works

1. A **Settings screen** (regular launcher icon) lets you configure the Mac URL, auth token, and destination folders.
2. When you share any file via the Android Share Sheet and tap **Fast Mac Share**, a bottom-sheet appears showing your configured folders.  
3. Tap a folder → the sheet **dismisses instantly** → WorkManager uploads the file in the background using OkHttp streaming (supports multi-GB videos without loading into memory).
4. A silent notification confirms success or failure.

## Screenshots

Coming soon! (Settings screen, Share sheet, upload notifications)

## Project structure

```
app/src/main/java/com/amirsh71/fastshare/
├── MainActivity.kt          — Settings screen
├── ShareActivity.kt         — Share-sheet bottom-sheet
├── storage/
│   └── PreferencesManager.kt  — SharedPreferences wrapper
├── ui/
│   ├── FolderAdapter.kt       — Settings folder list
│   └── ShareFolderAdapter.kt  — Share-sheet folder buttons
└── upload/
    ├── UploadWorker.kt        — WorkManager CoroutineWorker
    └── StreamingRequestBody.kt — Zero-copy OkHttp body
```

## Opening in Android Studio

1. Open Android Studio → **File → Open** → select this folder.
2. Android Studio will sync Gradle and download all dependencies automatically.
3. Plug in your phone (enable **USB Debugging** in Developer Options).
4. Press ▶ Run or `Shift+F10`.

## Key library versions

| Library       | Version |
|---------------|---------|
| AGP           | 8.7.3   |
| Kotlin        | 2.0.21  |
| Gradle        | 8.10.2  |
| WorkManager   | 2.9.1   |
| OkHttp        | 4.12.0  |
| compileSdk    | 35      |

## Related Projects

- **[fastshare-server](https://github.com/amirsh71/fastshare-server)** — Mac daemon for receiving files from this app

## Mac server contract

The app posts a `multipart/form-data` request to `{macUrl}/upload` with:
- `Authorization: Bearer <token>` header
- `folder` field (the folder ID you configured)
- `file` field (the file stream)

See `android-app-implementation.md` for the full spec.
