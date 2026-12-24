# FarmCrop – User guide

How to use FarmCrop every day. To install the app, see the [README](../README.md). Buttons are named
as in English; **Filipino** switches the language.

## First setup (owner, once)

1. On the website, log in as Owner and open **Settings**. Check the work hours, half day, overtime and
   photo checks. Set the **caretaker PIN**.
2. **Workers → Add worker**: name, job, pay type, rate and face photo. Do this before the first time-in:
   a worker without a pay rate blocks saving the payroll.
3. Walk to each place and save it on a phone: **Farm spots → Save this spot**. Stand in the middle, under
   the open sky. Only a phone signed in as Owner can do this. Without any saved spot, no time-in is
   flagged as "Not at a farm spot".
4. Set up the farm phone (README, "Setting up a phone") and run **Test alarm in 2 minutes** with the
   screen off. If workers are clocked in, the test counts as a real photo check for them.

## Every day on the farm phone (workers)

- **Time in or out**: tap your photo, look at the camera, tap **TIME IN** or **TIME OUT**. The app knows
  which one is next. It then saves the GPS position, which can take up to 30 seconds. You can leave the
  screen meanwhile: the record is saved with the position found so far.
- **Photo check** 🔔: when the phone rings, everyone who is clocked in taps their name and takes a photo
  before the time is up.
- **Tasks**: choose the task and your name. Take the **before photo** at the spot. When done, open it
  again, write the amount and take the **after photo**.
- **Cash advance**: choose your name, the amount and the reason. The owner decides.

All of this works without internet. **"N waiting to upload"** means the records are safe on the phone
and will be sent later. Don't clear the app's data or uninstall it before it says **Everything is uploaded**.

## Caretaker

**Manual log** is for a broken camera, no GPS, or a forgotten time-in or time-out. It needs the caretaker
PIN, and the owner must approve it. Choose the **day** and the time: a time-out forgotten yesterday can
be logged today.

## Owner

| Section | What it is for |
|---|---|
| Daily report | Who is present, late or absent, their hours, spots, flags and photos |
| Approvals | Manual logs, flagged time-ins, finished work and cash advances; also alerts and photo checks |
| Workers | Add, edit, archive. An archived worker keeps their history |
| Tasks | Create tasks, assign workers, see photos and progress |
| Cash advances | All requests, and other deductions such as loans and meals |
| Payroll & payslips | See the pay for a period, save it, print or share payslips |
| History & Excel | Attendance and pay for any dates, as an Excel file |
| Farm spots | The places where time-ins are expected |
| Settings | Work hours, overtime, photo checks, caretaker PIN |

### What the flags mean

| Flag | Meaning |
|---|---|
| No GPS signal | No position was found. Common indoors, or Location is off |
| Weak GPS | The position can be more than 40 m off |
| Fake GPS | An app on the phone was faking the position |
| Not at a farm spot | Outside every saved spot, even allowing for the GPS error |
| Before / After photo not at the task's spot | The task photo was taken somewhere else |
| Entered on the website, no photos | Task progress typed on a PC |

Flagged records don't count for pay until you approve them.

### Running a payroll

1. Decide everything in **Approvals** for that period. Saving is refused while something is waiting.
2. Open **Payroll & payslips** and choose the dates.
3. Read the notes. **"N days without time-out, not paid"** means a time-out is missing: have the caretaker
   log it, approve it, and look again.
4. Check the amounts, then **Save payroll**. The payslips are made and the advances marked as deducted.
5. Print or share the payslips.

Good to know:

- Pay the periods **in order**. After a newer period is saved, an older one can't be added.
- Saving is refused while someone in the period is still clocked in, because that day would be locked as unpaid.
- Found a mistake? **Undo this payroll** works for the latest one. Correct the records and save again.
- Check the first payroll by hand. The rules are in the README under "How pay is counted".

## When something goes wrong

| Problem | What to do |
|---|---|
| "Not accepted online" on a phone | The database refused a record; the reason is shown. The record stays on the phone and the others still upload |
| The photo check doesn't ring | Allow notifications, set the battery use to **Unrestricted**, then use the test alarm |
| "The camera cannot be opened" | Allow the camera in the phone's settings. Until then, use the manual log |
| The farm phone asks to sign in again | This happens after its password was changed. Waiting records are kept and sent after signing in |
| Owner PIN forgotten | Wait for "Everything is uploaded", clear the app's data in Android's settings, sign in again |
| Caretaker PIN forgotten | The owner sets a new one in **Settings** |

## Known limits

- There are **no rest days**: a worker who doesn't come on a Sunday or holiday is shown as absent, with an
  alert. This doesn't change anyone's pay.
- **Monthly pay** covers the whole period, also when the worker started in the middle of it. Absences are
  not taken off. Use a deduction to correct it.
- A normal time-in that wasn't flagged **can't be rejected or changed** in the app. If someone forgot to time
  out for lunch, the next tap counts as the time-out.
- The website's location is only approximate, and its time-ins count right away. They're labelled
  "Website – location approximate" in the report.
- Alerts reach the owner's phone about every 15 minutes, or later when Android saves battery.
- The free database holds about 1 GB of photos: by estimate, about 200 days with 20 workers. There is no
  automatic clean-up online yet.
- Deciding a record after its period was paid doesn't change that payslip. Undo the payroll and save it again.
