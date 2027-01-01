#!/usr/bin/env bash
# اختبار صوتي حقيقي على المحاكي: بيصدّر ريمكس M4A من أغنيتين مولّدتين
# (فك ترميز → مزج PCM → AAC → M4A) ويتأكد إن الملف الناتج بيتفك كصوت.
# بيتنادى من android-emulator-runner، واللي بيشغّل كل سطر في `sh -c` منفصل،
# فخلّي الـworkflow بينده على الملف ده مرة واحدة بس.
set -euo pipefail

cd "$(dirname "$0")/../../android"

echo 'Running instrumented audio-export test on the emulator...'
gradle :app:connectedDebugAndroidTest --no-daemon --console=plain

echo 'Audio export test passed on device.'
ls -R app/build/outputs/androidTest-results/connected 2>/dev/null | head -20 || true
