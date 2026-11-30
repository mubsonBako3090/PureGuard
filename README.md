# PureGuard Android starter (MVP)

PureGuard is an Android Kotlin/Jetpack Compose project intended to be built from a phone using GitHub Codespaces and GitHub Actions.

## Included
- Compose dashboard with start/stop VPN protection control
- Android `VpnService` DNS interception prototype
- Built-in demonstration domains and user-added domain list
- GitHub Actions workflow to build and upload a debug APK

## Important limitations
This is a starter MVP, not a finished commercial blocker. The included domain list is intentionally small and is not a complete adult-domain database. DNS filtering can be bypassed by apps using their own encrypted DNS, a separate VPN, proxy, or hard-coded IP. The current DNS packet implementation is a prototype and must be tested on multiple Android devices/networks before relying on it. It does not inspect page content, images, screenshots, or video and does not implement AI detection, app blocking, uninstall protection, parental controls, or a production-grade allowlist/override flow. Never treat it as guaranteed protection.

## Build in GitHub Codespaces (phone only)
1. Create a new public or private GitHub repository named `PureGuard`.
2. Upload/extract the contents of this ZIP into the repository root (do not upload the ZIP as a single file).
3. Commit the files to the `main` branch.
4. Open the repository on GitHub, tap **Code** → **Codespaces** → **Create codespace on main**. If Codespaces is not available on your account, GitHub Actions can still build the APK without Codespaces.
5. In Codespaces terminal, run:
   ```bash
   java -version
   gradle assembleDebug
   ```
   If the Android SDK is not preinstalled in the Codespace, use the GitHub Actions workflow below; it installs the SDK automatically.
6. To build using GitHub Actions, open the repository's **Actions** tab, choose **Build PureGuard APK**, tap **Run workflow**, and wait for the green check.
7. Open the completed workflow run and download the `PureGuard-debug-apk` artifact. GitHub downloads it as a ZIP; extract `app-debug.apk` on your phone.
8. On Android, allow installation from your browser or file manager when prompted, then install the APK.
9. Launch PureGuard and tap **Turn protection on**. Approve Android's VPN permission prompt. Android displays the VPN key icon while the local DNS filter is active.
10. Add test domains in the app and verify that they no longer resolve. Turn the VPN off to restore normal DNS.

## Required services / tools
- Android phone running Android 8.0 (API 26) or newer
- GitHub account
- GitHub repository
- GitHub Actions enabled (standard GitHub-hosted runner)
- Optional: GitHub Codespaces for editing files in a browser; the workflow builds without it
- Phone browser and file manager to download/extract the APK

No Android Studio installation on the phone is required. No laptop is required. GitHub Actions does the APK build in the cloud.

## Build configuration
- Package: `com.pureguard.app`
- Kotlin
- Jetpack Compose
- compile/target SDK 35
- min SDK 26
- AGP 8.7.3 / Kotlin 1.9.25 / Gradle 8.9

## Troubleshooting
- If workflow fails at SDK setup, check that GitHub Actions is enabled and rerun.
- If the APK fails to install, ensure the download is extracted and allow installs from the app used to open it.
- If protection does not start, check VPN permission and disable any other VPN. Android permits only one active VPN service for most user setups.
- Do not use the debug APK as a public release. A production release needs a signing key, privacy disclosures, robust filtering, testing, and security review.
