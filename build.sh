#!/bin/sh
# Compile + checks in one go (Git Bash). usage: sh build.sh [version]  (version: also jar it)
set -e
JDK="/c/Program Files/Eclipse Adoptium/jdk-21.0.13.10002-hotspot/bin"
rm -rf classes && mkdir classes
MSYS_NO_PATHCONV=1 "$JDK/javac" --release 21 -proc:none -nowarn -cp "lib/mixinextras-neoforge-0.5.5.jar;$(cat compile-classpath.txt)" -d classes $(find src -name "*.java")
"$JDK/java" -cp classes test/HonedCheck.java
if [ -n "$1" ]; then "$JDK/jar" --create --file honed-$1.jar -C classes . -C res . && ls -la honed-$1.jar; fi
