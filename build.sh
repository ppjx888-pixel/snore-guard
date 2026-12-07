#!/bin/sh
set -eu

: "${JAVA_HOME:?请先设置 JAVA_HOME 指向 JDK 17}"
: "${ANDROID_HOME:?请先设置 ANDROID_HOME 指向 Android SDK}"

./gradlew --no-daemon --console=plain assembleDebug
