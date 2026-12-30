# Sharing Gamma Program with a friend

Everyone shares **the app** and keeps **their own data**: each friend signs in with Google and the app makes a
sheet, "Gamma Program Data", in *their* Google Drive. Nothing about one person's training is visible to another.

| Piece | Shared or per person |
|---|---|
| The app and its updates | Shared: same download, the in-app Update button reads this repo's releases |
| Google Sheet | Per person: made by the app in their Drive on first sign-in, with a starter program |
| AI coaching | Per person: their own Claude with the Google Drive connector, set up by `docs/FRIEND_SETUP.md` |
| Strava | Not yet for friends (needs the Apps Script); kept in the app for later |

**To share:** send the friend `docs/FRIEND_SETUP.md` (or its GitHub link). They give it to their Claude and say
"Set me up"; it walks them through installing, signing in, the setup interview and their first program.

## One-time Google Cloud setup (app owner, about 10 minutes)

Sign in with Google only works once the app is registered with Google. Do this once, in a browser:

1. Go to **console.cloud.google.com**, create a project (e.g. "Gamma Program").
2. **APIs & Services → Library**: enable **Google Sheets API** and **Google Drive API**.
3. **Google Auth Platform → Branding** (the OAuth consent screen): app name "Gamma Program", your support
   email, developer contact email. **Audience**: External, then **Publish app** (to "In production").
   The app only asks for `drive.file` (files it made itself), which Google treats as non-sensitive, so no
   review is needed. In "Testing" mode only listed test users can sign in and access expires every 7 days.
4. **Data access**: add the scope `.../auth/drive.file`.
5. **Clients → Create client → Android**: package name `trainer.app`, SHA-1 certificate fingerprint of the
   signing key. For `app/signing.keystore`:
   `2D:7A:16:39:7C:E6:DC:DC:EB:A3:38:21:EB:A8:D9:CB:DC:8C:2D:81`
   (if the signing key changes, add the new SHA-1 here, or sign-in stops working).

Nothing from this goes into the app or the repo: Google recognises the app by its package name and signature.

## How the two connection modes differ

- **Sign in with Google** (friends): the app talks to the Sheets and Drive APIs directly with the person's own
  access. Same rules as the script: upserts and deletes by key (`core/SheetPlan.kt`), dates as `yyyy-mm-dd`,
  photos into a "Gamma Program Photos" folder. No Strava.
- **Apps Script** (the original setup, Settings → "Use an Apps Script sheet instead"): `apps-script/Code.gs`
  bound to the sheet, with Strava sync. See `apps-script/SETUP.md`.

## Safety

The repo is public and holds code only. The signing key is in the repo, so anyone could build an APK that
installs as an update over this one; people should only install from this repo's releases page or the
in-app Update button. A private signing key (kept as a GitHub Actions secret) closes this; switching needs
everyone to reinstall once.
