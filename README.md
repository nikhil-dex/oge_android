# Oge for Android

Phase 1 supports native email sign-in with a linked Oge password. Google and GitHub sign-in use the system browser. A configured account opens Home. Choose modules opens Settings, where Profile and Sign out are available. Back returns from Profile to Settings and then Home. Notes is available on Home and can be toggled in Settings. Choose a subject to browse notes newest first. Open a note to edit its text. Edits stay on the device until the saved version is confirmed. If the website version changed, review both versions before replacing it. An account that needs initial workspace setup sees its email and instructions for finishing on a computer. The app checks again on return or when the user taps **Check setup**.

Open this repository in Android Studio with JDK 17, Gradle 8.9 and SDK 35. Build with `gradle :app:assembleDebug`. Android 8 and later are supported. The server changes in OgeV2 must be deployed to oge.noyau.in. The app-link association on that domain must list the SHA-256 fingerprint of the certificate used to sign the installed APK. Local builds signed with a different key need a matching test-domain configuration.

The mobile grant stays in process memory and expires on the server. Sign out clears the device session. The website's browser session is separate. On the confirmation screen use **Use a different account** to change it. The implementation phases and device checks are in [ROADMAP.md](ROADMAP.md).

The [iPhone prototype](ios/README.md) shares this repository and follows the same module phases.
