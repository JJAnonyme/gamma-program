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
