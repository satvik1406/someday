#!/bin/sh
# Tests the app's rules on the Mac. Doesn't need Xcode or a phone.
cd "$(dirname "$0")/.." && out=$(mktemp -d) &&
swiftc Shared/DueText.swift Someday/Core/*.swift Tests/main.swift -o "$out/t" && "$out/t"
