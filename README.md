# Media Index Inspector

Android 9+ 

Read-only Android app to compare physical files in a selected folder against Android MediaStore Images and Video tables.

<img width="406" height="670" alt="image" src="https://github.com/user-attachments/assets/7d5ccb6c-7410-4397-ba7b-6bef2b63676f" />


## Build
1. Open this folder in Android Studio (with Android SDK 35 and JDK 17 installed).
2. Let Gradle sync (Android Gradle Plugin 8.7.3).
3. Build > Build APK(s), then install the debug APK on your phone.
4. Pick the **DCIM/Camera** folder in local storage and grant full photo/video access.
5. Scan; use **Share report** to copy/send findings.

## Limitations
- Google Photos does not expose its private local album membership to third-party apps. This app detects **Android MediaStore** discrepancies, not Google Photos-only omissions.
- Compares immediate folder files by filename + relative path, not by content hash. A duplicate filename in the same folder cannot exist normally.
- The app recognizes common photo/video extensions and flags zero-byte files. Metadata probing runs only for suspects.
- Some file types can be valid despite Android's built-in decoder failing to recognize them.
- Android's SAF document provider and MediaStore can share underlying indexing on some devices, so this is a useful diagnostic, not a forensic raw-filesystem inventory.
- Android 14+ requires full media access, not partial selected-photo access.
- Subfolders are not scanned.
- No files are changed.

Android 9 uses MediaStore DATA absolute paths; Android 10+ uses RELATIVE_PATH.
