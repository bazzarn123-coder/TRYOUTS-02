# DroidWall Studio — Version 02

This is a new test version of the reusable Android live-wallpaper editor.

## What changed in 02
- Added named design saving, listing, loading and deleting on the phone (not just one overwritten design).
- Added native Android image-background support for the Custom Media preset. The image is copied into the app's private storage.
- Added explicit notes in the editor that video upload is preview-only in this version.
- Kept Android's built-in Live Wallpaper service as the application mechanism.
- Improved lifecycle cleanup for the wallpaper renderer.

## Build
Upload the **contents** of this folder to the root of your new GitHub repository, including `.github/workflows/build-apk.yml`.
Then open **Actions** and download the `droidwall-studio-debug-apk` artifact after the workflow succeeds.

## Honest test status
This source has been checked for project structure, JavaScript syntax, JSON/Kotlin bridge consistency and obvious configuration issues. It has **not** been built with the Android SDK or tested on a physical phone in this environment. A green GitHub build confirms compilation only. Please keep Version 01 and its APK until Version 02 has been installed and tested.

## Current limitations
- Video files can be previewed in the editor but are not played by the native live wallpaper service yet.
- The native Kotlin renderer is still a separate renderer from the HTML canvas preview, so exact pixel-for-pixel matching is not claimed.
- Touch events and rotation sensors depend on the Android launcher/device supplying those events.
- Named designs are stored locally on this phone and are not cloud-synced.
- The native renderer is capped at 60 FPS to avoid advertising a 120 FPS mode it does not implement.
