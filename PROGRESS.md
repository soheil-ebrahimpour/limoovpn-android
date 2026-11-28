# Limoo Connect Android — progress

## Scope

One Android app with account sign-in before the VPN controls appear. After login it fetches the user's allowed protocol endpoints and current usage from `portal.limoovpn.com`. IKEv2 uses Android's system IPsec client; OpenConnect uses this app's bundled OpenConnect engine.

## Tasks

- [x] 1. Inspect the OpenConnect Android base, licensing, and native engine build path.
- [x] 2. Add a Persian sign-in gate and in-memory portal API session with logout.
- [x] 3. Fetch per-protocol server lists/account status and build the phone dashboard.
- [x] 4. Connect IKEv2 through Android's native VPN APIs and OpenConnect through the in-app engine.
- [x] 5. Add the VPN traffic disclosure, remove unrelated telemetry/update checks, and protect access behind login.
- [x] 6. Build a release-signed APK, inspect its package metadata, and publish it on GitHub Releases.

## Findings

- Base: OConnect v1.17, GPL-2.0, with an Android `VpnService` and native OpenConnect engine. Its source submodules are now initialized.
- The repo's NDK build script is Linux-oriented; for a fast debug build, matching native libraries were extracted from the project's own v1.17.0 debug release APK. The full source and corresponding GPL license remain present in this checkout.
- The portal API now returns `serversByProtocol` from `/api/portal/me`; the server-side change is in the `ikev2-manager` checkout. The app reads portal username/password only into process memory, uses the authenticated session, and will not save the VPN password in OpenConnect profile preferences.
- Implemented the Persian login/dashboard, separate IKEv2 and OpenConnect server selectors, account usage refresh, native IKEv2 provisioning, and an in-memory one-shot OpenConnect auth path. Android's system VPN consent remains required.
- Removed the original crash-report upload setup, automatic update check on launch, quick-settings bypass path, boot auto-connect receiver, and Xposed VPN-confirmation bypass from the user-facing build.
- Built `app/build/outputs/apk/debug/app-debug.apk` successfully with Gradle (`assembleDebug`, 38 tasks). APK package is `com.limoovpn.connect`, min SDK 30, target SDK 36, size about 29 MiB.
- Built release-signed APK (`app/build/outputs/apk/release/app-release.apk`) for distribution via GitHub Releases. VPN login/connection flow should be verified on a device before publishing.
- Follow-up: the first installed build showed no connect cards on older portal API deployments that omit `serversByProtocol`. Added a client fallback that builds protocol endpoints from `domain` and `alternateDomain`; app version incremented for release update testing.
