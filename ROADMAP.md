# Oge for Android

The phone app is for everyday study. A student opens Oge, sees their next deadline and enabled modules, and can go straight back to their notes. Initial workspace setup stays on the computer.

## Phase 0 · Working prototype

The working prototype already has linked-password sign-in, profile and device sign-out. Keep it as the baseline. Make the next usable release **Sign in → Home → Notes**, with Settings reachable from Home. Ship the other modules individually once this path works on the Galaxy S23 running Android 15.

## Phase 1 · Sign-in and desktop setup

Use the familiar Oge sign-in layout with Google, GitHub and linked email/password. Reuse the website's account and provider logic. Open provider sign-in in the system browser and use one standard, verified return flow to bring the user back into the native app. Use a short-lived one-use code bound to the app request (PKCE). Once the user is signed in, opening a module should never require a second login while that session is valid.

Use the server's workspace status to choose the next screen:

| After sign-in | What the user sees |
| --- | --- |
| Existing, configured account, including on a new phone | Home with their saved module choices. |
| New Google account or another account that still needs initial setup | “Open oge.noyau.in on your computer. Sign in with the same account and finish setup. Then come back here.” Show the signed-in email, **Check setup**, and **Switch account**. Recheck once on return. |
| Oge cannot check the workspace | A connection message with **Try again**. Keep the session. |
| Existing workspace with a temporarily unavailable module | Home remains usable. Show the error in the affected module. |

Test each provider with an eligible existing account, cancel a provider login, and finish desktop setup with a new Google account. Until Home is ready, use the existing Profile screen as the signed-in destination.

## Phase 2 · Home and Settings

Use the website's dashboard names and card order. Tap a card to open its module. Android Back returns to Home. Put Profile and Sign out in Settings. When Calendar is enabled and has an upcoming event, show the existing slim reminder strip above the cards.

In Settings, show one switch per available module. Start with the user's web preferences and save changes to the same account. Change only the selected preference, preserving desktop-only choices. Hide modules until their Android implementation ships. If the user turns everything off, Home shows **Choose modules**, which opens Settings.

Verify that a user can reach Settings from an empty Home, view Profile, sign out and return with Android Back. Verify the first real module switch when Notes ships.

## Phase 3 · Notes and the first daily-use release

Let the user choose a subject, open a note, edit it and save. Keep the text until Oge confirms the write. Enable the Notes card and its Settings switch together.

**Release check:** On the S23, sign in, edit a note, reopen it on the website and confirm the edit appears once. Interrupt a save and verify the text remains available and the status is accurate. Turn Notes off, reopen the app and use **Choose modules** to restore it. Ship this release before starting Calendar.

## Later phases · One module per release

| Phase | Deliverable | Ready when |
| --- | --- | --- |
| 4 · Calendar | Study activity, upcoming events, deadline creation and the slim Home reminder strip | A deadline created on Android appears on the web. Disabling Calendar hides the strip after reopening Home. |
| 5 · Files | Browse workspace files and open a document or image | A PDF and an image already in the user's workspace both open, and Back returns to the file list. |
| 6 · Quick Notes | Read captures saved by OgeFloat | A fresh extension capture appears under the same account on Android after refresh. |
| 7 · AirNotes | Create, read and edit a short note | An edit appears on the web and the reader's Close control remains reachable after scrolling. |
| 8 · News | Read the feed using existing interests | The feed uses the account's saved interests and disabling News removes its Home card. |
| 9 · Dictionary | Look up a word | A known word returns a meaning, an unknown word shows a clear result, and a failed connection offers retry. |

Use the existing Oge APIs, permissions and storage rules. Add a small server endpoint only where the mobile screen needs information Oge currently exposes only through a server-rendered page. Start each module with the task above. Consider offline editing, push notifications or widgets later if there is a specific need.

## When a release is ready

- Upgrade the installed APK on the S23. Launch it, background it, reopen it and use Back from each new screen.
- For the sign-in release, verify all three sign-in options with eligible accounts, provider cancellation and the return from completed desktop setup.
- For each module, toggle it off and on, reopen the app and confirm the preference survives. For a write, verify it on the website. Interrupt one save and check that the app preserves the draft and reports the outcome accurately.
