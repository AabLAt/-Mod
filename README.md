# -Mod
用 AI 做的 mod
name: Build Mod

on:
  push:
    branches: [ main, master ]
    tags: [ 'v*' ]
  pull_request:
    branches: [ main, master ]
  workflow_dispatch:          # 支持网页手动点按钮构建

permissions:
  contents: write             # tag 触发时上传 Release 需要

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 40

    steps:
      - name: Checkout
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'

      - name: Setup Gradle (with cache)
        uses: gradle/actions/setup-gradle@v4

      - name: Make gradlew executable
        run: chmod +x gradlew

      - name: Build
        run: ./gradlew build --no-daemon --stacktrace

      - name: List outputs
        run: ls -lh build/libs

      - name: Upload JAR as artifact
        uses: actions/upload-artifact@v4
        with:
          name: rpgpower-jar
          path: |
            build/libs/*.jar
            !build/libs/*-sources.jar
            !build/libs/*-slim.jar
            !build/libs/*-dev.jar
          if-no-files-found: error
          retention-days: 30

      # 可选：打 tag（v1.0.0）时自动发 Release
      - name: Attach JAR to Release
        if: startsWith(github.ref, 'refs/tags/')
        uses: softprops/action-gh-release@v2
        with:
          files: build/libs/rpgpower-*.jar
          generate_release_notes: true
