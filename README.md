# FarmCrop

Farm attendance, tasks and payroll: an Android app plus a website.
No Google services. Built and released by GitHub.

- **Farm phone** (shared): time in/out with live photo and GPS, manual logs,
  random photo checks, tasks, cash advance requests. Works offline.
- **Owner phone**: workers, daily report, alerts, approvals, payroll, payslips, history,
  Excel export. Reports, approvals and payroll need internet.
- **Website** (any PC browser): the **Admin** and **Farm** pages, using the same records.
  Published free on GitHub Pages: `https://midori-404.github.io/FarmCrop/`

The build plan and the test checklist for each phase are in [docs/PHASES.md](docs/PHASES.md).

## Install on a phone

1. Open the repository's **Releases** page on the phone.
2. Download `FarmCrop-vX.Y.Z.apk`.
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
   keytool -genkeypair -keystore farmcrop.jks -alias farmcrop -keyalg RSA -keysize 2048 -validity 10000
   ```

   Choose a strong password and remember it.

2. Turn it into text:

   ```bash
   base64 -w 0 farmcrop.jks > farmcrop.jks.txt
   ```

3. In GitHub, go to the repository, then **Settings → Secrets and variables → Actions →
   New repository secret**, and add:

   | Name | Value |
   |---|---|
   | `FARMCROP_KEYSTORE_BASE64` | contents of `farmcrop.jks.txt` |
   | `FARMCROP_KEYSTORE_PASSWORD` | the password |
   | `FARMCROP_KEY_ALIAS` | `farmcrop` |
   | `FARMCROP_KEY_PASSWORD` | the password |

4. **Back up `farmcrop.jks` and the password** somewhere safe, such as a USB drive and a
   password manager. If the key is lost, phones can't install updates and the app must
   be reinstalled from scratch. Never commit the key to the repository.

## Online database (Supabase)

The tables and security rules are the SQL files in `supabase/migrations/`. Run each new file
once, in order, in the Supabase dashboard under **SQL Editor**.

There are two logins, **Owner** and **Farm**. To create them:

1. In the Supabase dashboard, go to **Authentication → Users → Add user → Create new user**.
   Add one user for the owner and one for the farm, with **Auto Confirm User** ticked.
2. In **SQL Editor**, give each one its role (use the emails you chose):

   ```sql
   update auth.users set raw_app_meta_data = raw_app_meta_data || '{"role":"owner"}' where email = 'OWNER EMAIL';
   update auth.users set raw_app_meta_data = raw_app_meta_data || '{"role":"farm"}' where email = 'FARM EMAIL';
   ```

3. In **Authentication → Sign In / Providers**, turn off **Allow new users to sign up**.
   A login without a role can't see any records, but nobody else needs to make one.

A role change takes effect the next time that person logs in.

## Setting up a phone

1. Install the app and sign in once.
   - **Farm login**: the phone becomes a farm phone. It never receives pay rates.
   - **Owner login**: choose farm phone or owner phone. An owner-login farm phone also has the
     owner's screens behind the PIN; use the farm login if you don't want pay rates on that phone.
2. On a farm phone, choose the owner PIN. Forgot it? Wait until everything is uploaded, then clear the
   app's data in Android's settings and sign in again.
3. Allow camera, location and notifications.
4. Photo checks ring only if Android lets the app run: in the phone's settings, set FarmCrop's battery
   use to **Unrestricted**. Try it with **Owner area → Test alarm in 2 minutes**.

## How pay is counted

The rules are in `payroll_preview` in `supabase/migrations/`, tested in `web/src/test/rules.test.ts`.

- **Per day**: up to 5 hours worked = half a day, more = a full day. A day with no time-out is not paid
  until the caretaker logs it and the owner approves.
- **Per piece**: approved task output, only in the worker's own unit (kg, sack, row).
- **Per month**: the period's share of the calendar month. Absences are **not** taken off.
- **Overtime** (per day and per month): minutes after the end of work, and only beyond 8 hours worked, at 125%.
  The hourly rate is the day's rate ÷ 8, or the month's ÷ 26 ÷ 8.
- Approved advances and deductions are taken off once. What doesn't fit goes to the next payslip.
- A payroll can't be saved while records of that period wait for approval, or for days already paid.
  Did a record arrive late? Undo the latest payroll and save it again.

Work hours, half day, overtime and photo checks can be changed in **Settings**.

## Translations

`i18n/fil.json` holds the Filipino texts for both the app and the website. A test fails when one is missing.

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
  (LocationManager) · kotlinx.serialization · WorkManager · Robolectric tests · GitHub Actions + Releases.
- Website: React · TypeScript · Vite · Vitest · GitHub Pages.
- Online database: Supabase. Its security rules are tested in the website tests, on PGlite.
