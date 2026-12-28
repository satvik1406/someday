# Someday

A to-do list for iPhone and Android that you talk to. Tap the mic on your lock screen, say what's on your mind, and it becomes separate tasks with dates.

**[Get it on Android](#android)** (download and tap, 2 minutes) · **[Get it on iPhone](#iphone)** (needs a Mac, about 20 minutes)

![Talking to the lock screen card, the tasks it makes, and finishing tasks by voice](docs/demo.gif)

| Your list | One sentence, sorted | Something that fits your time |
|---|---|---|
| ![The list, grouped into Today and Coming up](docs/list.png) | ![Three tasks made from one recording](docs/sorted.png) | ![A task picked for the next 30 minutes](docs/what-now.png) |

*The animation recreates the lock screen card. The three screens below it are the real iPhone app with sample tasks.*

## What it does

- **Records from the lock screen**, without unlocking or typing.
- **Splits one ramble into tasks.** "Email the landlord by Wednesday, no wait, Tuesday, and get wrapping paper" is two tasks, and the first is due Tuesday.
- **Finishes, moves and removes tasks by voice.** Say "I called the dentist", "move the gym to Friday" or "forget about the desk". If two tasks could match, it asks which one.
- **Reminds you** before deadlines, nudges you now and then about things with no date, and asks in the evening how the day went.
- **Shows what's next** in a home screen widget where you can tick things off.
- **Undoes anything**, and keeps deleted tasks for 30 days unless you delete them forever.

## Private by design

There's no server, account or tracking. Audio is never saved, and your list stays on your phone unless you share a backup of it.

- **iPhone:** speech and sorting both run on the phone, using Apple's own models.
- **Android:** the app has no internet access, and sorting runs on the phone. Speech uses the phone's own service. On Android 13 or later it stays on the phone once English is downloaded, which the app offers to do. Otherwise the phone's speech service, usually Google's, may send the sound to its maker. **Settings > Privacy** in the app says which one you have.

## Android

![Recording on the lock screen, the list, and the home screen widget on Android](docs/android.png)

You need a phone with **Android 8** or later. No computer or account.

**1. Download it.** On your phone, open this link: **[Someday.apk](https://github.com/satvik1406/someday/releases/latest/download/Someday.apk)** (2 MB). If the browser warns about this type of file, choose **Download anyway**.

**2. Install it.** Open the downloaded file. The first time, Android says your browser can't install apps: tap **Settings**, turn on **Allow from this source**, go back and tap **Install**. If Play Protect says it doesn't know the app, that's because it isn't from the Play Store. Tap **More details > Install anyway**.

**3. Open Someday** and tap **Allow access**, then allow the microphone and notifications. If it offers to download English speech, say yes.

**4. Turn on "Keep a mic on the lock screen"** and tap **Start**.

Now lock your phone, tap **What's on your mind?** and talk. On Android 11 and older, tap it twice.

To update, download the file again and install it over the old one. Your list stays. Uninstalling the app deletes your list, so save a backup first in **⋮ > Settings > Backup**.

### If something goes wrong on Android

| What you see | What to do |
|---|---|
| The mic isn't on the lock screen | Turn it on in **⋮ > Settings** in the app. Then check that the phone's own settings show notifications on the lock screen. |
| Reminders come late or not at all | Some phones, such as Samsung and Xiaomi, stop apps in the background. In the phone's settings, set Someday's battery use to **Unrestricted**. |
| "Your phone's speech service isn't answering" | Update the **Google** app in the Play Store. |
| "App not installed" | If you built Someday yourself before, save a backup, uninstall that copy and try again. |

### What's different from iPhone

Android has no built-in language model that apps can count on, so plain rules split your notes. They handle everyday sentences well, but long, tangled ones less well than on an iPhone with Apple Intelligence. There's also no button to break a task into small steps; you add steps yourself.

### Build the Android app yourself

Open the `android` folder in Android Studio and press **Run**. Or, with JDK 17 or later and the Android SDK installed:

```sh
cd android
./gradlew installDebug        # onto a connected phone
./gradlew testDebugUnitTest   # checks the rules, no phone needed
```

## iPhone

### What you need

- An iPhone with **iOS 26** or later
- A Mac with **Xcode 26** or later, free from the Mac App Store (it's a big download)
- An Apple ID. A free one works.
- For splitting notes into tasks: an iPhone that supports **Apple Intelligence** (iPhone 15 Pro or newer), with it turned on. On other iPhones each note stays one task, and only its date is picked out.

It isn't on the App Store, so you install it from your Mac. Allow about 20 minutes once Xcode is installed.

### Set it up

**1. Get the code.** In Terminal:

```sh
git clone https://github.com/satvik1406/someday.git
cd someday
./setup.sh
open Someday.xcodeproj
```

`setup.sh` gives your copy its own app ID, because Apple doesn't let two people use the same one.

**2. Add your Apple ID.** In Xcode, go to **Settings > Accounts**, click **+** and sign in.

**3. Choose your team.** Click the blue **Someday** icon at the top of the left sidebar, then **Signing & Capabilities**. Under Targets, choose your name as the **Team** for both **Someday** and **SomedayWidget**.

**4. Connect your iPhone** with a cable, unlock it and tap **Trust**. Then turn on **Settings > Privacy & Security > Developer Mode** on the iPhone. It restarts. If you don't see Developer Mode, do step 5 once and look again.

**5. Run it.** Pick your iPhone at the top of the Xcode window and press the **▶** button. The first build takes a few minutes.

**6. Trust yourself.** If the iPhone says "Untrusted Developer", go to **Settings > General > VPN & Device Management**, tap your Apple ID and choose **Trust**. Then open Someday.

**7. Put the mic on your lock screen.** Touch and hold the lock screen and tap **Customize**. Remove the flashlight or camera button, tap **+**, search for Someday and pick **Record a thought**.

> [!IMPORTANT]
> With a free Apple ID, the app stops opening after 7 days. Connect your iPhone and press **▶** again to renew it. Your list stays. Don't delete the app to fix it, because that deletes your list too.

### If something goes wrong on iPhone

| What you see | What to do |
|---|---|
| "Failed to register bundle identifier" | Delete `Config/Local.xcconfig`, then run `./setup.sh com.yourname.someday` with a name nobody else would use. |
| "Signing requires a development team" | Repeat step 3 for **both** targets. |
| Xcode asks to download iOS support | Let it, then press ▶ again. |
| Notes aren't split into tasks | Turn on Apple Intelligence in the iPhone's Settings. The first download can take a while. |
| "Couldn't start listening" from the lock screen | Open the app, then **••• > Settings** to see the reason. Use the **Open and record** lock screen button in the meantime. |
| The widget looks out of date | Remove it and add it again. |

## How it works

Your exact words are saved first. On iPhone, Apple's on-device language model then suggests tasks. Plain Swift rules work out the dates and drop anything you didn't say. Finishing, moving and removing tasks by voice uses rules only, so the model can't tick off the wrong thing.

| Where | What |
|---|---|
| `Someday/Core` | The rules: dates, voice commands, checks on the model, lists, reminders |
| `Someday/Brain.swift` | The language model and its instructions |
| `Someday/Speech.swift`, `Recorder.swift` | Speech to text, the microphone and the lock screen card |
| `Someday/Screens` | What you see in the app |
| `SomedayWidget`, `Shared` | Widgets, lock screen buttons, and code used by both |
| `Tests` | Checks for the iPhone rules. Run `Tests/run.sh`; no phone needed |
| `android/app/src/main/java/app/somedaybox/core` | The same rules in Kotlin, plus the splitter that replaces the language model |
| `android/app/src/test` | Checks for the Android rules |

It's in English only for now, and it's a personal project, so expect a few rough edges.

## Contributing

Sentences it gets wrong are the most helpful thing to send. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[MIT](LICENSE). Use it, change it and share it. The Android app includes the [Nunito font](android/NUNITO-LICENSE.txt) (SIL Open Font License) and Google's Material icons (Apache 2.0).
