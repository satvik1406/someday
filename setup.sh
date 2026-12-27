#!/bin/sh
# Gives your copy of the app its own ID. Apple needs every app ID to be unique.
#   ./setup.sh                     makes one up
#   ./setup.sh com.yourname.someday   uses yours
cd "$(dirname "$0")" || exit 1
file=Config/Local.xcconfig
if [ -f "$file" ]; then
    echo "Already set up: $(grep '^APP_ID' "$file"). Delete $file to start again."
    exit 0
fi
id=${1:-com.someday.u$(uuidgen | tr -d - | tr 'A-Z' 'a-z' | cut -c1-10)}
if ! echo "$id" | grep -Eq '^[A-Za-z][A-Za-z0-9-]*(\.[A-Za-z0-9-]+)+$'; then
    echo "\"$id\" won't work as an app ID. Use letters, numbers, dashes and dots, like com.yourname.someday."
    exit 1
fi
printf '// Yours only. Git ignores this file.\nAPP_ID = %s\n' "$id" > "$file"
echo "Your app ID is $id. Next: open Someday.xcodeproj and choose your team."
