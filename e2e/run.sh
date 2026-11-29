#!/usr/bin/env bash
# Runs inside the emulator job: install the release APK, serve test media, run the smoke test.
set -u
cd "$(dirname "$0")"
mkdir -p media shots
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=1280x720:rate=30 -f lavfi -i sine=frequency=440 -t 40 \
  -c:v libx264 -profile:v baseline -pix_fmt yuv420p -c:a aac -shortest media/video.mp4
ffmpeg -loglevel error -y -f lavfi -i sine=frequency=330 -t 60 -c:a libmp3lame media/music.mp3
ffmpeg -loglevel error -y -f lavfi -i "gradients=size=1920x1080:c0=0x8fc3e6:c1=0xffb58a:duration=1" -frames:v 1 media/photo.jpg \
  || ffmpeg -loglevel error -y -f lavfi -i color=c=0x8fc3e6:size=1920x1080 -frames:v 1 media/photo.jpg
python3 -m http.server 8000 --directory media >/dev/null 2>&1 </dev/null &
SERVER=$!
trap 'kill $SERVER 2>/dev/null' EXIT
adb install -r ../app/build/outputs/apk/release/app-release.apk
adb shell pm grant com.beam.tv android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb shell appops set com.beam.tv SYSTEM_ALERT_WINDOW allow 2>/dev/null || true
# Slow CI emulators often raise an ANR dialog for the launcher during boot; it steals key focus.
adb shell settings put global hide_error_dialogs 1 2>/dev/null || true
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
adb logcat -c
adb forward tcp:49152 tcp:49152
adb forward tcp:7000 tcp:7000
python3 dlna_smoke.py
STATUS=$?
kill $SERVER 2>/dev/null
exit $STATUS
