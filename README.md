# Rotation – Android app

Rotation as a proper app on your phone: its own gold vinyl icon in your app list (works with any launcher, including Fogtone), full screen, no browser bar.

- Opens the Rotation web app (your Netlify site), so updates to the site show up in the app automatically.
- **YouTube songs and mixes open in Brave** (ad-free with Shields; background play with Brave's background audio setting).
- **Music on your phone** (Collection → Offline → Add music files) plays inside the app, keeps going with the screen locked or when you switch apps, and has **previous / play-pause / next** in the notification shade and on the lock screen.
- The phone's back button steps back through screens and asks before closing.

## Getting the APK
1. Open the **Actions** tab. The **Build APK** workflow runs on every push (or press *Run workflow*).
2. When it finishes (about 3–5 min), open the run and download **Rotation-apk** under *Artifacts*. Unzip it to get `app-release.apk`.
3. Copy it to your phone and tap it. Allow "Install unknown apps" when asked.

Every build is signed with the same key (`app/rotation.keystore`), so new versions install over the old one and keep your data.

## Moving your library in
The app keeps its own storage, separate from Brave. In Brave: Rotation → Settings → **Back up** → Copy. In the app: Settings → **Restore** → paste. Your YouTube key also needs adding once (Settings → YouTube key).

## Changing the site address
Edit `HOME` in `app/src/main/java/com/rotation/app/MainActivity.kt`.
