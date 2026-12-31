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
   signing key:
   `A6:BA:A3:73:50:30:2E:79:9C:9B:29:FC:7B:9A:FF:32:27:19:4B:DB`
   (if the signing key ever changes, add the new SHA-1 here, or sign-in stops working).

Nothing from this goes into the app or the repo: Google recognises the app by its package name and signature.

## How the two connection modes differ

- **Sign in with Google** (friends): the app talks to the Sheets and Drive APIs directly with the person's own
  access. Same rules as the script: upserts and deletes by key (`core/SheetPlan.kt`), dates as `yyyy-mm-dd`,
  photos into a "Gamma Program Photos" folder. No Strava.
- **Apps Script** (the original setup, Settings → "Use an Apps Script sheet instead"): `apps-script/Code.gs`
  bound to the sheet, with Strava sync. See `apps-script/SETUP.md`.

## Signing key

Releases are signed with a private key. `app/signing.p12.enc` is that key, encrypted (AES-256); the build
decrypts it with the **`SIGNING_PASSWORD`** secret (GitHub → repo Settings → Secrets and variables → Actions).
The password is backed up in the owner's Google Drive ("Gamma Program signing key password"). Without it,
no new version can update an installed app, so keep that note. Never put the password in the repo or a chat.

To decrypt by hand: `openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -in app/signing.p12.enc -out signing.p12`
(alias `gamma`, same password for the store and the key).

Builds without the secret (local checks) are signed with the debug key and can't update an installed app.
The old public key (`app/signing.keystore`, removed) was used up to version 1.15; moving to the new key needed
one uninstall and reinstall.
