#!/bin/bash
# Runs the UI tests on an iPhone simulator. Screenshots end up in iosApp/build/shots.
# The check-in tests need real minutes to pass, so the whole run takes about ten.
set -uo pipefail
cd "$(dirname "$0")"
APP=com.emreaydindev.itudiary
export TEST_RUNNER_SHOTS="$PWD/build/shots"
mkdir -p "$TEST_RUNNER_SHOTS"
failed=0

xcodebuild build-for-testing -quiet -project iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath build CODE_SIGN_IDENTITY=- || exit 1

phone=$(xcrun simctl create "Diary test" "iPhone 17") || exit 1
trap 'xcrun simctl delete "$phone"' EXIT
xcrun simctl bootstatus "$phone" -b > /dev/null
xcrun simctl install "$phone" "build/Build/Products/Debug-iphonesimulator/ITU Diary Keeper.app"

run() {
  xcodebuild test-without-building -project iosApp.xcodeproj -scheme iosApp -configuration Debug \
    -destination "id=$phone" -derivedDataPath build -collect-test-diagnostics never -only-testing:"iosAppUITests/DiaryUITests/$1" 2>&1 |
    grep -vE '^    t = ' || failed=1
}

data() { echo "$(xcrun simctl get_app_container "$phone" $APP data)/Library/Application Support/data/state.json"; }

# Replaces the app's data with one class today whose middle is $4 minutes from now, on Istanbul's clock.
seed() {
  xcrun simctl terminate "$phone" $APP 2> /dev/null
  python3 - "$(data)" "$@" << 'PY'
import datetime, json, os, sys
path, name, code, building, wait = sys.argv[1:]
now = datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(hours=3)
middle = now.hour * 60 + now.minute + int(wait)
os.makedirs(os.path.dirname(path), exist_ok=True)
json.dump({
    "courses": [{"id": "test", "code": code, "name": name, "source": "CATALOG", "sessions": [
        {"day": now.isoweekday(), "start": middle - 60, "end": middle + 60, "building": building, "room": "101"}]}],
    "settings": {"locationCheckIn": True},
}, open(path, "w"))
PY
}

# Yes must have recorded the class as attended.
recorded() {
  python3 - "$(data)" "$1" << 'PY' || failed=1
import json, sys
records = json.load(open(sys.argv[1])).get("attendance", [])
print(sys.argv[2], "recorded:", records)
sys.exit(not (len(records) == 1 and records[0]["status"] == "ATTENDED" and records[0].get("viaLocation")))
PY
}

# What made the app crash, if anything did.
crashes() {
  sleep 20 # Reports are written a little later.
for report in ~/Library/Logs/DiagnosticReports/ITU*.ips; do
  [ -f "$report" ] || continue
  failed=1
  python3 - "$report" << 'PY'
import json, sys
text = open(sys.argv[1]).read()
body = json.loads(text[text.index("\n"):])
print("CRASH", sys.argv[1].split("/")[-1], body.get("exception"), body.get("asi"))
print("CRASH launched", body.get("procLaunch"), "crashed", body.get("captureTime"))
print("CRASH main thread:", [f.get("symbol") for f in body["threads"][0]["frames"][:25]])
thread = body["threads"][body.get("faultingThread", 0)]
for frame in (body.get("lastExceptionBacktrace") or thread["frames"])[:30]:
    print("CRASH   ", body["usedImages"][frame["imageIndex"]].get("name"), frame.get("symbol"))
PY
done
}

# A crash at launch can be rare, so start the app many times. Nothing below works if this fails.
for i in $(seq 40); do
  xcrun simctl launch --terminate-running-process "$phone" $APP > /dev/null || { echo "launch $i failed"; failed=1; }
  sleep 2
  xcrun simctl spawn "$phone" launchctl list | grep "$APP" > /dev/null || { echo "launch $i: the app is gone"; failed=1; }
done
echo "40 launches done"
if [ $failed = 1 ]; then crashes; exit 1; fi

run testFirstUse
run testLocationPermission

xcrun simctl privacy "$phone" grant location-always $APP
xcrun simctl location "$phone" set 41.1048,29.0237
seed "Data Structures" "BLG 223E" BBB 4
run testCheckInAtMidpoint
recorded midpoint

xcrun simctl location "$phone" set 41.0370,28.9850
seed "Physics II" "FIZ 102E" MED -5
run testCheckInOnLateArrival
recorded arrival

run testTurkish

crashes
exit $failed
