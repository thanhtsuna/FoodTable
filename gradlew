#!/bin/sh
set -eu
cd "$(dirname "$0")"
JAR=gradle/wrapper/gradle-wrapper.jar
if [ ! -f "$JAR" ]; then
  curl -fL https://raw.githubusercontent.com/gradle/gradle/v8.7.0/gradle/wrapper/gradle-wrapper.jar -o "$JAR.tmp"
  mv "$JAR.tmp" "$JAR"
fi
if [ -n "${JAVA_HOME:-}" ]; then JAVA="$JAVA_HOME/bin/java"; else JAVA=java; fi
exec "$JAVA" -classpath "$JAR" org.gradle.wrapper.GradleWrapperMain "$@"
