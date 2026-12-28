# Contributing

Bug reports, ideas and pull requests are all welcome.

## Report a note it got wrong

This is the most useful thing you can send. Open an issue with:

- the exact sentence you said or typed
- what the app did
- what you expected
- iPhone or Android
- the day of the week, if a date was wrong

Issues are public, so change any names or private details first.

## Make a change

1. Fork the repo and follow the setup in the [README](README.md).
2. Run `Tests/run.sh`. It checks the rules on your Mac in a few seconds, without a phone. GitHub runs it on every pull request too.
3. If you change how sentences are understood, add the sentence to `Tests/main.swift`. Include ones that should *not* match: "I need to finish the report" must never tick off the report.
4. For Android, run `./gradlew testDebugUnitTest` in `android` and add sentences to `RulesTest.kt` or `SplitterTest.kt`. If you change a rule that both apps have, change it in both or say so in the pull request.
5. Try it on a real phone if you touched recording, the lock screen card, widgets or notifications. The tests don't cover those.

Choosing your team in Xcode changes `Someday.xcodeproj/project.pbxproj`. Leave that change out of your pull request. To avoid it, add `DEVELOPMENT_TEAM = YOURTEAMID` to `Config/Local.xcconfig` instead, which git ignores.

## Ground rules for the code

- **Nothing leaves the phone.** No servers, analytics or accounts.
- **Never lose a note.** Save the person's words first, then do anything clever.
- **The language model suggests, the code decides.** Dates, and anything that finishes, moves or removes a task, go through plain rules with tests.
- **When it isn't clear, ask.** Don't guess which task someone meant.
- No outside packages so far. Please open an issue before adding one.
