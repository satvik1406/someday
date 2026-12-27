# Someday

Say what's on your mind. It becomes separate tasks with deadlines, sorted by Apple's language model on the phone. Things with no date wait quietly and nudge you now and then.

## Put it on your iPhone

Needs an iPhone on iOS 26 or later and Xcode 26 or later. Splitting notes into tasks needs Apple Intelligence turned on (iPhone 15 Pro or newer).

1. Install Xcode from the App Store. Open it once and let it download iOS support.
2. Open `Someday.xcodeproj`.
3. In Xcode > Settings > Accounts, add your Apple ID.
4. Click the blue Someday project, then Signing & Capabilities. Choose your team for **both** Someday and SomedayWidget. If Xcode says the bundle identifier is taken, change `app.somedaybox.ios` in both, keeping `.widget` on the end of the second.
5. Connect the iPhone, pick it at the top of the window, and press Run.
6. On the iPhone, turn on Settings > Privacy & Security > Developer Mode. With a free Apple ID, also trust yourself in Settings > General > VPN & Device Management.
7. Press Run again. The app shows how to add the lock screen button.

With a free Apple ID, the app stops opening after 7 days. Press Run again to renew it. Don't delete the app first, or your list goes with it.

## Test first

Lock the phone and tap the mic. If you get "Couldn't start listening", Settings (the ... menu) shows the exact reason. Use the **Open and record** button in the meantime.

## Where things are

- `Someday/Core`: the rules (spoken dates, checks on the language model, lists, reminders).
- `Someday/Brain.swift`: the language model and its instructions. `Someday/Speech.swift`: speech to text. `Tests/run.sh` checks the rules on the Mac.
- `Someday/Recorder.swift`: the microphone and lock screen card.
- `Someday/Screens`: what you see in the app.
- `SomedayWidget`: lock screen buttons and the recording card.
- `Shared`: used by both the app and the widget.
