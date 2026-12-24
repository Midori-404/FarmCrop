# Changelog

## v0.3.0 – 2026-12-24

Passed all automatic tests, but not tried on a real phone yet. Until it is, do not use it for real pay.

Phases 2 to 13 of [the plan](docs/PHASES.md). How to use it: [docs/GUIDE.md](docs/GUIDE.md).

**New**
- Farm phone and owner phone, owner PIN, workers with pay rates and photos.
- Farm spots, GPS with signal quality, time in/out with live photo, manual log with caretaker PIN.
- Daily report, approvals, alerts, tasks with before/after photos, random photo checks.
- Cash advances, deductions, payroll, payslips, history and Excel file.
- English and Filipino, and a notice when a new version is available.
- The same on the website, on the Admin and Farm pages.

**Found and fixed in the review before release**

*Pay*
- An older period could be paid after a newer one. The amount still owed was then deducted twice.
- Payroll could be saved while workers were clocked in, which locked that day as unpaid.
- An advance approved at the very moment of saving could be marked as deducted without being deducted.
- History and Excel stopped at 1,000 rows, so long periods had wrong totals.
- After changing the dates, the old amounts stayed on the screen until the new ones arrived.

*Records*
- Leaving the screen, or the screen going dark, while the GPS was still searching lost the time-in.
- A forgotten time-out could only be logged on the same day.
- A photo check answered just before the end could still be recorded as missed.
- The GPS stopped a few seconds after opening a screen, so task photos could be flagged at the wrong spot.

*Phone*
- The photo-check alarm went silent as soon as its screen opened, so it didn't really ring with the screen off.
- Without notification permission, photo checks failed silently. The owner area now says so.
- A new alert replaced older ones that were not read yet.
- Tapping Back twice quickly left an empty screen; tapping the camera button twice took two photos.
- A lost face photo stopped the others from being downloaded.
- PINs are asked on a page instead of a pop-up, because the pop-up never settled in the tests.

## v0.2.0

Online database, security rules, and sign-in on the phone and the website (Phase 1).

## v0.1.0

First app and website, built and released by GitHub (Phase 0).
