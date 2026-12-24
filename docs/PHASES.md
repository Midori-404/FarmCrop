# FarmCrop – Build Phases

Two apps that share one online database:

- **Android app** (Kotlin, no Google services): Farm phone and Owner phone. Built and
  released by GitHub Actions and GitHub Releases.
- **Website** (React + TypeScript, hosted free on GitHub Pages): open **Admin** (owner)
  and **Farm** (user) pages from any Windows PC browser.
- **Online database: Supabase** (free tier): records, photos and logins, shared by the
  phones and the website. The phones also save everything offline and upload when online.

Location uses GPS and **saved farm spots** (no satellite map). On a Windows PC the
browser's location is only approximate, so time-ins from the website are labeled
"website – location approximate".

## How each phase is tested

Each phase is finished only when all of these pass:

1. **Automated tests**: Android (unit + Robolectric) and website (Vitest), run on every push.
2. **GitHub build**: GitHub Actions builds the APK and the website without errors.
3. **Your test**: you go through that phase's checklist on the phone and/or in the
   browser. The next phase starts only after you confirm.

On 2026-12-24 the owner asked to build Phases 2 to 13 in one go. 🟨 there means: built, automated
tests pass, **your test still open**. The code was reviewed before going live; the bugs that were found and
fixed are in the [changelog](../CHANGELOG.md).

Status: ⬜ not started · 🟨 in progress · ✅ done

---

## Phase 0 – Foundation and release pipeline 🟨

**Build**
- Kotlin Android project (Jetpack Compose screens, Room database).
- GitHub Actions: build and test on every push.
- GitHub Actions: pushing a tag such as `v0.1.0` builds a **signed** APK and attaches it to a GitHub Release.
- Instructions for creating the signing key and saving it in GitHub Secrets.

**Website**
- React + TypeScript site with a start page: **Admin** and **Farm** buttons.
- GitHub Actions publishes it to GitHub Pages on every push.

**Automated tests**: Android settings/PIN tests; website page tests.

**Your test**
- [ ] Open the website on your Windows PC and click into Admin and Farm.
- [ ] Download the APK from the GitHub Release page. It installs and opens.
- [ ] Signing key created and saved in GitHub Secrets (see README).

---

## Phase 1 – Online database and sign-in 🟨

**Build**
- Supabase project (your free account). Tables and security rules are kept as SQL files
  in this repo, so they're versioned and repeatable.
- Two kinds of login:
  - **Owner**: sees and changes everything.
  - **Farm**: records attendance, tasks and advance requests; **cannot see pay rates or payroll**.
- Security rules in the database itself (row-level security), so a public website cannot
  read anything without logging in.
- Android: sign in once per phone; an upload outbox that sends records when online
  ("N waiting to upload") and never creates duplicates.
- Website: login page; Owner goes to Admin, Farm goes to the Farm page.

**Automated tests**: security rules (farm login can't read pay; logged-out can't read
anything), outbox retry and no-duplicate rules.

**Your test**
- [ ] Log in on the website as Owner and as Farm. Each sees only its own pages.
- [ ] Log in on the phone. Turn off internet, tap **Save a test note** (it shows "1 waiting to
      upload"), turn internet on: it changes to "Everything is uploaded".

---

## Phase 2 – Phone setup and worker list 🟨

**Build**
- First launch: choose **Farm phone** or **Owner phone**, then set the **owner PIN**.
- Owner area protected by the PIN (on the farm phone).
- Worker list: add, edit, archive. Fields: name, job, pay type (daily / per piece / monthly),
  rate, piece unit, face photo.

**Website**: Admin: worker list with add, edit, archive and photo upload (same records as the phone).

**Automated tests**: PIN check (right/wrong PIN), saving and archiving workers in the database.

**Your test**
- [ ] Set up as Farm phone with a PIN.
- [ ] Add 3 workers with photos. Edit one. Archive one.
- [ ] Wrong PIN is refused. Close and reopen the app: data is still there.

---

## Phase 3 – Saved farm spots and the GPS engine 🟨

**Build**
- GPS engine: takes several readings over 5–10 s and keeps the best (waits up to 30 s);
  records accuracy, altitude, satellite count and a fake-GPS flag.
- "Save this spot": name, size (radius), GPS position (averaged readings).
- Spot matching that allows for the accuracy circle: a worker is flagged only when
  they are outside a spot even after the accuracy is taken into account.
- Signal quality labels: 🟢 good (±15 m or better), 🟡 fair (±15–40 m), 🔴 weak (worse than ±40 m).

**Website**: Admin: list of saved spots; add or adjust a spot by typing coordinates.

**Automated tests**: distance and direction math, spot matching (inside / outside /
uncertain), choosing the best reading, signal quality labels.

**Your test**
- [ ] Save "Farmhouse" and 2 other spots.
- [ ] Standing at a spot shows "At <spot>". Walking 100 m away shows "Not at any farm spot, N m from …".
- [ ] Under trees, the accuracy number gets bigger and the label changes.

---

## Phase 4 – Time in/out with live photo 🟨

**Build**
- Farm home: big face-photo tiles of the workers.
- Tap a worker: live camera (no gallery), GPS starts immediately.
- Saves time, photo, GPS details and the matched spot. Works with no internet.
- Records the phone clock **and** time since boot, to catch clock tampering later.
- Flags: no GPS, weak GPS, fake GPS, not at a farm spot → "needs review".
- Success screen: "Juan – TIME IN – 7:02 AM ✅".

**Website**: Farm page: time in/out with the PC webcam; browser location is labeled "approximate". Admin: live list of today's time-ins with photos.

**Automated tests**: IN/OUT alternation, flag rules, photo shrinking.

**Your test**
- [ ] Time in and out for 2 workers, with flight mode ON.
- [ ] A time-in away from the farm spots is flagged.

---

## Phase 5 – Manual log (caretaker) 🟨

**Build**
- Caretaker PIN. The caretaker logs a worker in or out with a reason
  (camera broken / no GPS / forgot). Marked **MANUAL** and **needs review**.

**Website**: Farm page: manual log with caretaker PIN.

**Automated tests**: manual records are always marked for review and never count in pay until approved.

**Your test**
- [ ] Make a manual log. It shows the MANUAL label.
- [ ] Log a time-out that was forgotten the day before.

---

## Phase 6 – Daily report 🟨

**Build**
- Work start time and grace minutes in Settings.
- For each worker: present / late / absent / still clocked in, time in and out, hours,
  spot, flags, and photos.

**Website**: Admin: the same daily report on the big screen, with photo viewer and print.

**Automated tests**: late/absent/present rules, hours worked, edge cases (no time-out, overnight).

**Your test**
- [ ] The report matches what happened that day.

---

## Phase 7 – Approvals and alerts 🟨

**Build**
- Approvals inbox: manual logs, flagged records (later also work and cash advances).
- Alerts on the owner phone: absent by a set hour, flagged records, items waiting for approval.

**Website**: Admin: approvals inbox and alert list.

**Automated tests**: approve/reject changes what counts; alert rules.

**Your test**
- [ ] Approve one and reject one. The report updates.

---

## Phase 8 – Tasks and progress 🟨

**Build**
- Owner creates tasks: title, spot, unit, target, assigned workers.
- Worker: before photo, after photo, amount done. GPS must match the task's spot.
- Optional "guide me" arrow: "Go 120 m ↗ to Upper Terrace".
- Unmet target goes to alerts. Work goes to approvals.

**Website**: Admin: create and assign tasks; review before/after photos. Farm page: enter progress.

**Automated tests**: target checks, spot check on before/after photos, direction math.

**Your test**
- [ ] Do a task with before/after photos at the right spot and at a wrong spot.

---

## Phase 9 – Random photo check 🟨

**Build**
- 1–2 random times a day within work hours; rings like an alarm even with the screen off.
- Everyone clocked in must take a live photo within a time limit, or it is marked **missed**.

**Website**: Admin: photo-check results (done/missed). The alarm itself is phone-only.

**Automated tests**: random times stay inside work hours and are spaced apart; missed-check rules.

**Your test**
- [ ] Use a "test alarm in 2 minutes" button. It keeps ringing with the screen off until someone opens it;
      a missed check is recorded.

---

## Phase 10 – Cash advances and deductions 🟨

**Build**
- Request an advance (worker, date, amount, reason) and send it for approval.
- Owner adds other deductions (loan, meals, etc.).

**Website**: Farm page: advance request. Admin: approve advances, add deductions.

**Automated tests**: only approved advances are deducted, and each only once.

**Your test**
- [ ] Request, approve, and see it waiting for the next payroll.

---

## Phase 11 – Payroll and payslip PDF 🟨

**Build**
- Pay period (weekly / every 15 days / custom).
- Gross = days × daily rate, or output × piece rate, or the monthly share; plus overtime.
- Net = gross − approved advances − deductions. Any amount that doesn't fit is carried over.
- PDF payslip with signature lines; print or share.

**Website**: Admin: run payroll and print payslips (the big screen is easiest for this).

**Automated tests**: every pay type, overtime, half days, carry-over, rounding to centavos.

**Your test**
- [ ] Payroll for one week matches your manual calculation. The PDF opens and prints.

---

## Phase 12 – History and Excel export 🟨

**Build**
- Per-worker history of attendance and pay. Export a date range to `.xlsx`.

**Website**: Admin: history and Excel download.

**Automated tests**: the exported file has the right rows and totals.

**Your test**
- [ ] The export opens in Excel / Google Sheets / WPS.

---

## Phase 13 – Language and updates 🟨

**Build**
- English / Filipino switch. "Update available" check against GitHub Releases.

**Website**: Website in English / Filipino too.

**Your test**
- [ ] A worker who has never used the app can time in without help.

---

## Phase 14 – Design ⬜

Done last, when every screen exists and has real records in it. Until then, screens stay plain.

**Build**
- Agree on one look first: colors, lettering, icons and layout, shown on a few real screens.
- Apply it to every Android screen, including the app icon and the start screen.
- Big-button and bright-sunlight review of all screens.
- Payslip PDF and printed daily report match the look.

**Website**: The same look on the Home, Admin and Farm pages, on PC and phone sizes.

**Automated tests**: all earlier tests still pass; text and background colors have enough contrast.

**Your test**
- [ ] Approve the look on the sample screens before it is applied everywhere.
- [ ] Use the app outdoors in bright sun: every button and label is easy to read.
- [ ] Go through every website page on your PC. Nothing is cut off or hard to read.
- [ ] Print a payslip and a daily report. Both look right on paper.
