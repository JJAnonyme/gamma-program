# Sharing Gamma Program with a friend (plan)

Everyone gets **their own copy of everything that holds data**, and **shares only the app**.
Nothing about one person's training is ever visible to another.

| Piece | Shared or per person | How |
|---|---|---|
| The app (APK) | Shared | Same download, same automatic updates |
| Google Sheet + its Apps Script | Per person | Each friend makes a copy of a blank template sheet |
| Program, schedule, gyms, injuries | Per person | Lives in their own sheet |
| AI coaching | Per person | Their own Claude, with their own Google Sheets connector |
| Strava (later) | Per person | Each signs in to their own Strava account |

## 1. Getting the app and its updates

The repository holds code only (no workout data), so the simplest route is to **make it public**.
Then anyone can download the APK from the releases page and the in-app updater needs no GitHub token.
If it stays private, each friend would need you to add them as a collaborator and create their own token,
which is clumsy.

The signing key is in the repo on purpose (so updates install over each other). With a public repo anyone
could sign an APK with it, but the app only ever updates itself from this repository's releases, so
that doesn't reach your phone or a friend's.

## 2. Their own sheet, in about 3 minutes

1. A **blank template** sheet: same tabs and headers as yours, no data, a starter program and a
   sample schedule, with `Code.gs` already bound to it. A Google Sheets copy includes its bound
   script, so a friend gets the backend just by copying the sheet.
2. Friend: **File → Make a copy**, then **Extensions → Apps Script → Run `setup`** (approves access once),
   then **Deploy → Web app** (Execute as: Me, Access: Anyone).
3. Planned improvement: `setup` builds a **connection link**
   (`gammaprogram://connect?url=…&token=…`) and shows it as a link and a QR code. Opening it on the phone
   fills in Settings automatically, with nothing to copy and paste.

## 3. App changes needed before sharing

- **First-run screen:** "Connect your sheet", with a link to the template and the steps above, instead of an empty Today screen.
- **Units:** a lb/kg setting (now lb everywhere).
- **Starter program:** a sensible default A/B/C in the template, which they or their Claude then change.
- **No personal defaults:** check nothing of yours (gyms, exercises, notes) is built into the app; it all comes from the sheet.
- **Setup guide** written for a non-technical friend, with screenshots.

## 4. Open decisions (yours)

- Make the repository public? (Recommended; it makes updates work for everyone with no tokens.)
- Should friends be able to see each other's workouts (a shared leaderboard sheet)? Default: no.
