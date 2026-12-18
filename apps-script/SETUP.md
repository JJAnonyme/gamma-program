# Connect the app to your sheet (about 5 minutes, once)

No Google Cloud project or API key is needed. A small script inside the sheet
acts as the app's door to it. The script runs as you, and only answers requests that carry your secret token.

1. Open **Gamma Program Data** in Google Sheets on a computer.
2. **Extensions → Apps Script**. Delete whatever is in `Code.gs`, paste the
   contents of `apps-script/Code.gs` from this project, and press **Save** (💾).
3. In the function dropdown at the top, pick **setup** and press **Run**.
   Google asks you to authorize it. Choose your account, then **Advanced → Go to project (unsafe)**.
   It says "unsafe" only because you wrote the script yourself and Google hasn't reviewed it. Then press **Allow**.
   Open **Execution log**: it shows `Your token (paste it into the app): …`. Copy that token.
4. **Deploy → New deployment**. Click the gear and choose **Web app**.
   - Execute as: **Me**
   - Who has access: **Anyone**. The token is what keeps others out.
   Press **Deploy** and copy the **Web app URL** (ends in `/exec`).
5. In the phone app: **Settings**, paste the URL and the token, then **Save and sync**.
   Your program and history appear on the Today and History screens.

If you change `Code.gs` later: **Deploy → Manage deployments → ✏️ → Version: New version → Deploy**.
The URL stays the same.

## Updating the script (photos, gyms, Strava)

When the app gets new sheet features, the script needs the new `Code.gs`:

1. **Extensions → Apps Script**, select everything in `Code.gs`, paste the new version, **Save**.
2. Run **setup** once more. It adds any missing columns and asks for the new permissions:
   Google Drive (to save workout photos in a "Gamma Program Photos" folder next to the sheet) and
   external requests (to talk to Strava). Allow them as before.
3. **Deploy → Manage deployments → ✏️ → Version: New version → Deploy**. The URL and token stay the same.

## Strava (optional, both ways)

Finished workouts can be posted to Strava (you choose per workout), and anything you record in
Strava (ultimate, runs, climbs) is copied into the Activities tab every hour.
Strava has no "ultimate" type, so give those activities a title with "ultimate" or "frisbee".
Strava doesn't let apps upload photos, so photos stay in Drive.

1. On a computer, go to **strava.com/settings/api** and create an app:
   - Application name: Gamma Program. Category: Training. Website: anything, e.g. `https://github.com`.
   - **Authorization Callback Domain: `script.google.com`**
2. Copy the **Client ID** and **Client Secret**.
3. In Apps Script: **⚙ Project Settings → Script Properties → Add script property**:
   - `STRAVA_CLIENT_ID` = the Client ID
   - `STRAVA_CLIENT_SECRET` = the Client Secret
   Save. The secret stays in your script; it never goes to the phone or GitHub.
4. In the app: **Settings → Strava → Connect Strava**. It opens a page with a "Connect with Strava"
   link; sign in and allow it. That's it: Settings shows "Connected".

Only workouts finished after connecting are posted, so your old history isn't dumped into Strava.
Deleting a workout in the app doesn't delete it from Strava; do that in Strava.
