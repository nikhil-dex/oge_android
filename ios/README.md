# Oge for iPhone

Phase 0 supports existing Oge users with a linked email and password. It opens Profile and supports device sign-out. An unfinished workspace shows desktop setup instructions. This prototype keeps its session in memory. Closing the process requires a fresh sign-in.

## Run on your iPhone

1. On a Mac, open `ios/Oge.xcodeproj` in Xcode. Choose the **Oge** scheme.
2. Add your Apple Account under **Xcode → Settings → Accounts**, then select your team under **Oge → Signing & Capabilities**. If Xcode reports the bundle identifier is unavailable, enter a unique local identifier.
3. Connect and trust your iPhone, select it as the run destination, and enable Developer Mode if prompted. Press **⌘R**. The minimum deployment target is iOS 16. Use an Xcode version compatible with your phone.
4. Sign in with your existing Oge email and linked Oge password. Confirm your profile, sign out, and check that the login screen returns. Also try an incorrect password and a disconnected network.

## Phases

Follow the [shared feature sequence](../ROADMAP.md). Phase 1 adds Google/GitHub sign-in and the desktop setup return flow. Phase 2 adds Home and Settings. Phase 3 adds Notes. Calendar, Files, Quick Notes, AirNotes, News and Dictionary follow individually.
