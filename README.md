# Someday

A to-do list for iPhone that you talk to. Tap the mic on your lock screen, say what's on your mind, and it becomes separate tasks with dates.

![Talking to the lock screen card, the tasks it makes, and finishing tasks by voice](docs/demo.gif)

| Your list | One sentence, sorted | Something that fits your time |
|---|---|---|
| ![The list, grouped into Today and Coming up](docs/list.png) | ![Three tasks made from one recording](docs/sorted.png) | ![A task picked for the next 30 minutes](docs/what-now.png) |

*The animation recreates the lock screen card. The three screens below it are the real app with sample tasks.*

## What it does

- **Records from the lock screen**, without unlocking or typing.
- **Splits one ramble into tasks.** "Email the landlord by Wednesday, no wait, Tuesday, and get wrapping paper" is two tasks, and the first is due Tuesday.
- **Finishes, moves and removes tasks by voice.** Say "I called the dentist", "move the gym to Friday" or "forget about the desk". If two tasks could match, it asks which one.
- **Reminds you** before deadlines, nudges you now and then about things with no date, and asks in the evening how the day went.
- **Shows what's next** in a home screen widget where you can tick things off.
- **Undoes anything**, and keeps deleted tasks for 30 days unless you delete them forever.

## Private by design

Speech and sorting both run on your iPhone, using Apple's own models. There's no server, account or tracking. Audio is never saved, and your list stays on your phone unless you share a backup of it.

## What you need

- An iPhone with **iOS 26** or later
- A Mac with **Xcode 26** or later, free from the Mac App Store (it's a big download)
- An Apple ID. A free one works.
- For splitting notes into tasks: an iPhone that supports **Apple Intelligence** (iPhone 15 Pro or newer), with it turned on. On other iPhones each note stays one task, and only its date is picked out.

It isn't on the App Store, so you install it from your Mac. Allow about 20 minutes once Xcode is installed.

## Set it up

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

### If something goes wrong

| What you see | What to do |
|---|---|
| "Failed to register bundle identifier" | Delete `Config/Local.xcconfig`, then run `./setup.sh com.yourname.someday` with a name nobody else would use. |
| "Signing requires a development team" | Repeat step 3 for **both** targets. |
| Xcode asks to download iOS support | Let it, then press ▶ again. |
| Notes aren't split into tasks | Turn on Apple Intelligence in the iPhone's Settings. The first download can take a while. |
| "Couldn't start listening" from the lock screen | Open the app, then **••• > Settings** to see the reason. Use the **Open and record** lock screen button in the meantime. |
| The widget looks out of date | Remove it and add it again. |

## How it works

Speech is turned into text on the phone, and your exact words are saved first. Apple's on-device language model then suggests tasks. Plain Swift rules work out the dates and drop anything you didn't say. Finishing, moving and removing tasks by voice uses rules only, so the model can't tick off the wrong thing.

| Where | What |
|---|---|
| `Someday/Core` | The rules: dates, voice commands, checks on the model, lists, reminders |
| `Someday/Brain.swift` | The language model and its instructions |
| `Someday/Speech.swift`, `Recorder.swift` | Speech to text, the microphone and the lock screen card |
| `Someday/Screens` | What you see in the app |
| `SomedayWidget`, `Shared` | Widgets, lock screen buttons, and code used by both |
| `Tests` | Checks for the rules. Run `Tests/run.sh`; no phone needed |

It's in English only for now, and it's a personal project, so expect a few rough edges.

## Contributing

Sentences it gets wrong are the most helpful thing to send. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[MIT](LICENSE). Use it, change it and share it.
