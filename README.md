# FarnCrop

Farm attendance, tasks and payroll: an Android app plus a website.
No Google services. Built and released by GitHub.

- **Farm mode** (shared phone): time in/out with live photo and GPS, manual logs,
  random photo checks, tasks, cash advance requests. Works offline.
- **Owner mode** (owner's phone): workers, daily report, alerts, approvals, payroll,
  payslips, history, Excel export, backup.
- **Website** (any PC browser): the **Admin** and **Farm** pages, using the same records.
  Published free on GitHub Pages: `https://midori-404.github.io/FarnCrop/`

The build plan and the test checklist for each phase are in [docs/PHASES.md](docs/PHASES.md).

## Install on a phone

1. Open the repository's **Releases** page on the phone.
2. Download `FarnCrop-vX.Y.Z.apk`.
3. Open it. If asked, allow your browser or Files app to **install unknown apps**.
4. To update, install the newer APK the same way. Your records stay.

## Make a new release

Tag a commit and push the tag:

```bash
git tag v0.1.0
```

```bash
git push origin v0.1.0
```

GitHub Actions runs the tests, builds a signed APK and attaches it to a new release.
Every push also runs the tests and builds a test APK, which you can download from
the run's page under **Actions → Artifacts**.

## Signing key (do this once, before real use)

Android only installs an update when it is signed with the **same key** as the installed
app. Until the key is set up, releases are marked **TEST BUILD** and use a temporary key.
Each test build then needs the previous one uninstalled first, which deletes its data.

1. On any computer with Java, create the key:

   ```bash
   keytool -genkeypair -keystore farncrop.jks -alias farncrop -keyalg RSA -keysize 2048 -validity 10000
   ```

   Choose a strong password and remember it.

2. Turn it into text:

   ```bash
   base64 -w 0 farncrop.jks > farncrop.jks.txt
   ```

3. In GitHub, go to the repository, then **Settings → Secrets and variables → Actions →
   New repository secret**, and add:

   | Name | Value |
   |---|---|
   | `FARNCROP_KEYSTORE_BASE64` | contents of `farncrop.jks.txt` |
   | `FARNCROP_KEYSTORE_PASSWORD` | the password |
   | `FARNCROP_KEY_ALIAS` | `farncrop` |
   | `FARNCROP_KEY_PASSWORD` | the password |

4. **Back up `farncrop.jks` and the password** somewhere safe, such as a USB drive and a
   password manager. If the key is lost, phones can't install updates and the app must
   be reinstalled from scratch. Never commit the key to the repository.

## Website

The code is in `web/` (React + TypeScript, built with Vite).
Every push runs the website tests. Pushes to the default branch also publish it to GitHub Pages.

One-time setup (after the repository is public):
**Settings → Pages → Build and deployment → Source: GitHub Actions**.

To run it on your own computer (needs Node.js 22):

```bash
cd web && npm install && npm run dev
```

## Building the Android app on your own computer

You need JDK 17+ and the Android SDK (platform 35). Then run:

```bash
./gradlew testDebugUnitTest assembleDebug
```

## Tech

- Android: Kotlin · Jetpack Compose · Room (SQLite) · CameraX · Android's own GPS
  (LocationManager) · Robolectric tests · GitHub Actions + Releases.
- Website: React · TypeScript · Vite · Vitest · GitHub Pages.
- Online database (from Phase 1): Supabase.
