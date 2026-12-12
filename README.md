# PureGuard Android starter (MVP)

PureGuard is an Android Kotlin/Jetpack Compose project intended to be built from a phone using GitHub Actions.

## Included features
- Home, Blocklist, Recovery, AI Scan, and Settings screens
- VPN protection start/stop control and status
- Personal domain blocklist with validation, add, remove, and bulk import from text/hosts files
- Local recovery checklist and urge-support dialog
- Local-only preferences for custom domains, dated recovery check-ins, and reminder settings
- User-triggered, on-device image classification using a five-class NSFW model
- Optional real-time screenshot analysis for apps selected by the user, using Android Accessibility screenshot capture
- Automatic full-screen warning overlay when the local model flags potentially explicit visible content

## Important: how the AI model is supplied
The source ZIP does not include the large model binary. The GitHub Actions workflow downloads the `nsfw.tflite` asset from the `getknit/knit` repository using Git LFS, checks that it is a real model file, places it in `app/src/main/assets/moderation/`, and then builds the APK. The workflow also checks that the model is present inside the finished APK. If the download or verification fails, the workflow fails rather than silently producing an APK without the model.

The model is documented by its source as GantMan `nsfw_model` MobileNetV2 (140/224): input `[1,224,224,3]` float32 RGB normalized to `[0,1]`; output `[1,5]` in `drawings, hentai, neutral, porn, sexy` order. The app flags when `hentai + porn + sexy >= 0.70`. This threshold is an initial heuristic, not a validated safety boundary.

## Model attribution
The upstream model documentation identifies the NSFW model as MIT-licensed and attributes it to the `nsfw_model` developers. Retain the MIT notice when redistributing the model:
- Source project: https://github.com/GantMan/nsfw_model
- Model asset source used by the workflow: https://github.com/getknit/knit/tree/main/app/src/main/assets/moderation
- Copyright notice: Copyright (c) 2020 The nsfw_model Developers

The upstream asset repository's README describes the model format, input/output shape, class order, size, and MIT attribution. See https://github.com/getknit/knit/blob/main/app/src/main/assets/moderation/README.md.

## AI detection limitations
The manual AI Scan page still checks an image selected by the user. The optional live feature is separate: after the user enables the Accessibility Service, turns on live AI protection, and selects apps to monitor, PureGuard requests Android screen captures in response to accessibility events and analyses them locally. Captures are processed in memory and are not uploaded or saved by this feature. The service throttles capture requests to reduce battery use.

Live detection is experimental. It may miss content, flag safe content, react after content has briefly appeared, or fail when Android or an app prevents screen capture. It analyses captured screen frames, not the underlying video stream, so it is not guaranteed to inspect every video frame. Android may also limit accessibility behavior in the background or on protected screens. The overlay is a warning/blocking layer, not a tamper-proof system. Do not rely on it as the only protection.

## DNS filtering limitations
This is an early test build, not a finished or guaranteed pornography blocker. The built-in domain list is intentionally small and is not a complete adult-domain database. Importing a blocklist is a manual user action; use a trusted source and check its license. DNS filtering can be bypassed by apps using their own encrypted DNS, another VPN, a proxy, or hard-coded IP addresses. The DNS packet implementation is a prototype and must be tested on multiple Android devices and networks. It currently handles IPv4 DNS over UDP only; IPv6, DNS-over-HTTPS/TLS, other VPNs, proxies, and hard-coded IP access can bypass or limit filtering. Do not rely on it as your only protection.

## Build using only an Android phone
1. Extract this ZIP and upload the **contents** of the `PureGuard-main` folder into the root of your GitHub repository (do not upload the ZIP as a single file).
2. Commit the files to the `main` branch.
3. Open the repository on GitHub in your phone browser. Tap **Actions**.
4. Select **Build PureGuard APK**, tap **Run workflow**, and wait for the workflow to finish successfully. The workflow downloads and verifies the model before building.
5. Open the completed workflow run and download the `PureGuard-debug-apk` artifact. GitHub downloads it as a ZIP; extract `app-debug.apk` on your phone.
6. Install the APK and open PureGuard. Select **AI Scan**, choose an image, and check the result.

## Requirements
- Android phone running Android 8.0 (API 26) or newer
- GitHub account and repository with GitHub Actions enabled
- Phone browser and file manager
- Internet access during the GitHub Actions build so the workflow can retrieve the model

## Build configuration
- Package: `com.pureguard.app`
- Kotlin / Jetpack Compose
- compile/target SDK 35
- min SDK 26
- AGP 8.7.3 / Kotlin 1.9.25 / Gradle 8.9

## Troubleshooting
- If the workflow fails at **Download the NSFW model from Git LFS**, share that step's log.
- If the model packaging verification fails, do not install that APK; share the log.
- If the APK fails to install, extract it first and allow installs from the app used to open it.
- If protection does not start, check VPN permission and disable any other VPN. Android usually allows only one active VPN at a time.
- This debug APK is for testing, not public release. A production release needs a persistent signing key, privacy disclosures, robust filtering, testing, and security review.


## v0.5.0 — Advanced web protection

- Adds an in-app HTTPS updater for The Block List Project adult-domain list (`https://blocklistproject.github.io/Lists/porn.txt`).
- Validates downloaded list size and parsed domain count before replacing the saved feed; failed updates keep the previous feed.
- Stores the downloaded feed separately from personal domains.
- Counts blocked DNS requests while the VPN service is running.
- Keeps AI image scanning user-triggered and on-device.

The external list is community-maintained, may contain false positives, and is not exhaustive. Attribution: The Block List Project; see its repository for the GPL-3.0 license and source terms. DNS filtering is domain-level only and does not block every app, encrypted DNS, IPv6, direct-IP access, or content hosted on shared domains without collateral risk. SafeSearch is not forcibly enforced by this release; enable it separately in each supported search engine.

## v0.6.0 — App-level protection (early test)

- Adds an optional Android Accessibility Service that detects foreground app changes.
- Lets the user select installed launchable apps to restrict from the Settings screen.
- Displays a full-screen PureGuard pause screen when a selected app is opened.
- The service does not retrieve window content and does not read messages, passwords, typed text, or screen contents.
- The user must enable **PureGuard app protection** manually in Android Accessibility settings. The user can disable it there at any time.
- Selected package names are stored locally in SharedPreferences.

### Important limitations

This feature restricts opening selected apps; it does not inspect explicit content inside an app, scan videos, or guarantee that every route into an app is blocked. Android or device-manufacturer behavior may affect accessibility overlays. It can be bypassed by disabling the Accessibility Service or changing the selected-app list. This is an early test feature, not tamper-proof parental control.

## v0.7.0 — Recovery and accountability

- Replaces the single recovery checkbox with date-based daily check-ins.
- Shows a consecutive-day streak and total completed check-in days.
- Migrates the previous v0.6.0 `today_done` checkbox into today's dated history when appropriate.
- Adds optional daily recovery notifications using Android WorkManager.
- On Android 13 and newer, the user must grant notification permission for reminders to appear.
- Reminders are periodic (approximately every 24 hours); Android/WorkManager controls the actual delivery time and may delay notifications to preserve battery.
- Check-ins and reminder preferences remain on-device; no account or cloud sync is added.

### Recovery feature limitations

The streak is a self-reported check-in, not a clinical measure or proof of abstinence. Users can change their device date or app data, and reminders can be disabled through Android settings. This release does not make PureGuard tamper-proof or prevent uninstalling the app. The existing Android Accessibility and VPN protections remain user-controlled.


## v0.8.0 — Experimental real-time on-device detection

- Adds Android Accessibility screenshot capture capability (Android 11/API 30 and newer).
- Lets the user enable live AI protection separately and select which installed apps to monitor.
- Analyses captured screen images locally with the existing five-class TensorFlow Lite model.
- Covers a screen with a PureGuard warning overlay when the model score crosses its existing 70% combined threshold.
- Keeps the existing manual image scan, DNS filtering, and recovery features.
- Selected apps are monitored, not automatically blocked merely for being opened.

This is an experimental first implementation. Capture is event-driven and rate-limited; it is not continuous video surveillance and does not inspect every frame. Some apps/screens may disallow capture. Detection latency, false positives, missed detections, battery use, and compatibility must be tested on real devices before treating this as dependable protection. On Android 10 and older, live screenshot analysis is unavailable; the manual scanner remains available.
