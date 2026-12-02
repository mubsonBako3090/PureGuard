# PureGuard Android starter (MVP)

PureGuard is an Android Kotlin/Jetpack Compose project intended to be built from a phone using GitHub Actions.

## Updated in this project
- Four-section interface: Home, Blocklist, Recovery, and Settings
- VPN protection start/stop control and status
- Personal domain blocklist with validation, add, remove, and bulk import from text/hosts files
- Local recovery checklist and urge-support dialog
- Local-only preferences for custom domains and the recovery checkbox
- DNS forwarding retries two public resolvers and returns SERVFAIL if both are unavailable (rather than falsely returning NXDOMAIN for all sites)\n- GitHub Actions workflow to build and upload a debug APK

## Important limitations
This is an early test build, not a finished or guaranteed pornography blocker. The built-in domain list is intentionally small and is not a complete adult-domain database. Importing a blocklist is a manual user action; use a trusted source and check its license. DNS filtering can be bypassed by apps using their own encrypted DNS, another VPN, a proxy, or hard-coded IP addresses. The DNS packet implementation is a prototype and must be tested on multiple Android devices and networks. It currently handles IPv4 DNS over UDP only; IPv6, DNS-over-HTTPS/TLS, other VPNs, proxies, and hard-coded IP access can bypass or limit filtering. This version does not inspect webpage images, screenshots, or videos; AI content detection, app blocking, uninstall protection, accountability features, automatic feed updates, and a production-grade allowlist are not implemented. Do not rely on it as your only protection.

## Build using only an Android phone
1. Create a GitHub repository named `PureGuard`.
2. Extract this ZIP and upload the **contents** of the `PureGuard-main` folder into the repository root (do not upload the ZIP as a single file).
3. Commit the files to the `main` branch.
4. Open the repository on GitHub in your phone browser. Tap **Actions**.
5. Select **Build PureGuard APK**, tap **Run workflow**, and wait for the workflow to finish successfully.
6. Open the completed workflow run and download the `PureGuard-debug-apk` artifact. GitHub downloads it as a ZIP; extract `app-debug.apk` on your phone.
7. Allow installation from the browser or file manager when prompted, then install the APK.
8. Open PureGuard and tap **Turn protection on**. Approve Android's VPN permission prompt. Android's VPN key icon should appear while the service is active.

## Requirements
- Android phone running Android 8.0 (API 26) or newer
- GitHub account and repository
- GitHub Actions enabled
- Phone browser and file manager

No laptop or Android Studio installation is required. GitHub Actions builds the APK in the cloud. Upload the extracted project contents to your repository root, not the ZIP file itself.

## Build configuration
- Package: `com.pureguard.app`
- Kotlin / Jetpack Compose
- compile/target SDK 35
- min SDK 26
- AGP 8.7.3 / Kotlin 1.9.25 / Gradle 8.9

## Troubleshooting
- If the workflow fails, open its log and share the error.
- If the APK fails to install, extract it first and allow installs from the app used to open it.
- If protection does not start, check VPN permission and disable any other VPN. Android usually allows only one active VPN at a time.
- This debug APK is for testing, not public release. A production release needs a signing key, privacy disclosures, robust filtering, testing, and security review.


## v0.4.0 — AI image scan prototype

- Adds a user-triggered AI image scan screen.
- Scans only the image selected through Android's system picker.
- Inference runs on-device; the selected image is not uploaded for classification.
- Uses a five-class MobileNetV2 NSFW model (`drawings`, `hentai`, `neutral`, `porn`, `sexy`).
- GitHub Actions downloads the model asset before building the APK. The model is not included in this source ZIP; build through the included Actions workflow to package it.
- The scan flags when `hentai + porn + sexy >= 0.70`. This is a starter threshold and may need testing/tuning.

### Model attribution and license

The model is based on GantMan's `nsfw_model` MobileNetV2. The model redistribution notice in the upstream Knit project identifies the model as MIT-licensed; check the model's current upstream license and attribution before distributing PureGuard publicly or commercially. Model details: https://github.com/GantMan/nsfw_model and https://github.com/getknit/knit/blob/main/app/src/main/assets/moderation/README.md

### AI scan limitations

The scan is manual and image-only. It does not monitor other apps, scan videos, or block content system-wide. It can miss explicit content and can flag safe images. It is an additional warning layer, not a guarantee.
