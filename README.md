# Wake Up: music alarm for Android

An alarm clock that wakes you with any song saved on your phone.

- Pick any audio file (MP3, M4A, etc.) for each alarm
- Repeat on chosen days, or ring once
- Gentle fade-in (30 s – 2 min), adjustable snooze
- Rings with the phone locked, in battery saver, and after a restart
- Full-screen ring screen with big **Snooze** and **I'm up** buttons
- Falls back to your default alarm sound if a song is missing
- Android 8.0 and newer, no internet, no ads

## Get the APK without a computer (GitHub, from your phone)

1. Create a free account at github.com and make a new **empty repository** (e.g. `wakeup`).
2. On the repository page tap **Add file → Upload files**, and upload the contents of this folder
   (keep the folders — `app/`, `gradle/`, `.github/` — exactly as they are).
   Tip: GitHub's upload doesn't unzip, so unzip on your phone first (Files app → tap the zip → Extract),
   then select everything inside the `WakeUp` folder.
3. Open the **Actions** tab. A "Build APK" run starts on its own (or tap it → **Run workflow**).
4. When it shows a green tick (≈5 min), open the run and download **WakeUp-apk** under *Artifacts*.
5. Unzip it, tap `app-debug.apk`, and allow "Install unknown apps" when Android asks.

## Or build it on a computer

1. Install Android Studio, then **File → Open** this folder.
2. Let Gradle sync, plug in your phone (with USB debugging on) and press **Run ▶**.
   Or use **Build → Build APK(s)** and copy the APK to your phone.

## First launch

- Allow **notifications** when asked.
- If an orange banner appears, tap it and switch on the setting it names
  (full-screen alarms / alarms & reminders). The banner disappears once everything is set.
- Some phones (Tecno, Infinix, Xiaomi, Samsung…) kill apps aggressively. In
  **Settings → Apps → Wake Up → Battery**, choose **Unrestricted / No restrictions**.
- Use **Save and test it now** inside an alarm to hear it before relying on it overnight.
