# FarnCrop – Build Phases

Android app, written in Kotlin. No Google services, no Play Store.
Built and released by GitHub (Actions + Releases). Location uses the phone's own GPS
and **saved farm spots** (no satellite map).

## How each phase is tested

Each phase is finished only when all three checks pass:

1. **Automated tests**: the rules and calculations (unit tests) and the on-phone
   database (Robolectric tests) run on every push.
2. **GitHub build**: GitHub Actions builds the APK without errors.
3. **Phone test**: you install that phase's APK and go through its checklist.
   The next phase starts only after you confirm.

Status: ⬜ not started · 🟨 in progress · ✅ done

---

## Phase 0 – Foundation and release pipeline 🟨

**Build**
- Kotlin Android project (Jetpack Compose screens, Room database).
- GitHub Actions: build and test on every push.
- GitHub Actions: pushing a tag such as `v0.1.0` builds a **signed** APK and attaches it to a GitHub Release.
- Instructions for creating the signing key and saving it in GitHub Secrets.

**Automated tests**: the project builds, and a sample test runs.

**Phone test**
- [ ] Download the APK from the GitHub Release page.
- [ ] It installs and opens.

---

## Phase 1 – Phone setup and worker list ⬜

**Build**
- First launch: choose **Farm phone** or **Owner phone**, then set the **owner PIN**.
- Owner area protected by the PIN (on the farm phone).
- Worker list: add, edit, archive. Fields: name, job, pay type (daily / per piece / monthly),
  rate, piece unit, face photo.

**Automated tests**: PIN check (right/wrong PIN), saving and archiving workers in the database.

**Phone test**
- [ ] Set up as Farm phone with a PIN.
- [ ] Add 3 workers with photos. Edit one. Archive one.
- [ ] Wrong PIN is refused. Close and reopen the app: data is still there.

---

## Phase 2 – Saved farm spots and the GPS engine ⬜

**Build**
- GPS engine: takes several readings over 5–10 s and keeps the best (waits up to 30 s);
  records accuracy, altitude, satellite count and a fake-GPS flag.
- "Save this spot": name, size (radius), GPS position (averaged readings).
- Spot matching that allows for the accuracy circle: a worker is flagged only when
  they are outside a spot even after the accuracy is taken into account.
- Signal quality labels: 🟢 good (±15 m or better), 🟡 fair (±15–40 m), 🔴 weak (worse than ±40 m).

**Automated tests**: distance and direction math, spot matching (inside / outside /
uncertain), choosing the best reading, signal quality labels.

**Phone test**
- [ ] Save "Farmhouse" and 2 other spots.
- [ ] Standing at a spot shows "At <spot>". Walking 100 m away shows "Not at any farm spot, N m from …".
- [ ] Under trees, the accuracy number gets bigger and the label changes.

---

## Phase 3 – Time in/out with live photo ⬜

**Build**
- Farm home: big face-photo tiles of the workers.
- Tap a worker: live camera (no gallery), GPS starts immediately.
- Saves time, photo, GPS details and the matched spot. Works with no internet.
- Records the phone clock **and** time since boot, to catch clock tampering later.
- Flags: no GPS, weak GPS, fake GPS, not at a farm spot → "needs review".
- Success screen: "Juan – TIME IN – 7:02 AM ✅".

**Automated tests**: IN/OUT alternation, flag rules, photo shrinking.

**Phone test**
- [ ] Time in and out for 2 workers, with flight mode ON.
- [ ] A time-in away from the farm spots is flagged.

---

## Phase 4 – Manual log (caretaker) ⬜

**Build**
- Caretaker PIN. The caretaker logs a worker in or out with a reason
  (camera broken / no GPS / forgot). Marked **MANUAL** and **needs review**.

**Automated tests**: manual records are always marked for review and never count in pay until approved.

**Phone test**
- [ ] Make a manual log. It shows the MANUAL label.

---

## Phase 5 – Daily report (on the farm phone, owner PIN) ⬜

**Build**
- Work start time and grace minutes in Settings.
- For each worker: present / late / absent / still clocked in, time in and out, hours,
  spot, flags, and photos.

**Automated tests**: late/absent/present rules, hours worked, edge cases (no time-out, overnight).

**Phone test**
- [ ] The report matches what happened that day.

---

## Phase 6 – Cloud sync, backup and restore ⬜

**Build**
- Cloud database and photo storage (Supabase, free tier; needs your free account).
  *We confirm this choice before starting this phase.*
- Outbox: records upload automatically when there is internet; shows "N waiting to upload".
- Owner phone downloads everything. Restore on a new phone by logging in.

**Automated tests**: outbox retry, no duplicates, conflict rules.

**Phone test**
- [ ] Records made offline on the farm phone appear on the owner phone after reconnecting.
- [ ] Reinstalling the app and logging in restores the records.

---

## Phase 7 – Approvals and alerts ⬜

**Build**
- Approvals inbox: manual logs, flagged records (later also work and cash advances).
- Alerts on the owner phone: absent by a set hour, flagged records, items waiting for approval.

**Automated tests**: approve/reject changes what counts; alert rules.

**Phone test**
- [ ] Approve one and reject one. The report updates.

---

## Phase 8 – Tasks and progress ⬜

**Build**
- Owner creates tasks: title, spot, unit, target, assigned workers.
- Worker: before photo, after photo, amount done. GPS must match the task's spot.
- Optional "guide me" arrow: "Go 120 m ↗ to Upper Terrace".
- Unmet target goes to alerts. Work goes to approvals.

**Automated tests**: target checks, spot check on before/after photos, direction math.

**Phone test**
- [ ] Do a task with before/after photos at the right spot and at a wrong spot.

---

## Phase 9 – Random photo check ⬜

**Build**
- 1–2 random times a day within work hours; rings like an alarm even with the screen off.
- Everyone clocked in must take a live photo within a time limit, or it is marked **missed**.

**Automated tests**: random times stay inside work hours and are spaced apart; missed-check rules.

**Phone test**
- [ ] Use a "test alarm in 2 minutes" button. It rings with the screen off; a missed check is recorded.

---

## Phase 10 – Cash advances and deductions ⬜

**Build**
- Request an advance (worker, date, amount, reason) and send it for approval.
- Owner adds other deductions (loan, meals, etc.).

**Automated tests**: only approved advances are deducted, and each only once.

**Phone test**
- [ ] Request, approve, and see it waiting for the next payroll.

---

## Phase 11 – Payroll and payslip PDF ⬜

**Build**
- Pay period (weekly / every 15 days / custom).
- Gross = days × daily rate, or output × piece rate, or the monthly share; plus overtime.
- Net = gross − approved advances − deductions. Any amount that doesn't fit is carried over.
- PDF payslip with signature lines; print or share.

**Automated tests**: every pay type, overtime, half days, carry-over, rounding to centavos.

**Phone test**
- [ ] Payroll for one week matches your manual calculation. The PDF opens and prints.

---

## Phase 12 – History and Excel export ⬜

**Build**
- Per-worker history of attendance and pay. Export a date range to `.xlsx`.

**Automated tests**: the exported file has the right rows and totals.

**Phone test**
- [ ] The export opens in Excel / Google Sheets / WPS.

---

## Phase 13 – Language and polish ⬜

**Build**
- English / Filipino switch. "Update available" check against GitHub Releases.
- Big-button and bright-sunlight review of all screens.

**Phone test**
- [ ] A worker who has never used the app can time in without help.
