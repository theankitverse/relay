![Relay • Offline UPI QR scanner for Android](docs/relay.svg)

[![Android checks](https://github.com/theankitverse/relay/actions/workflows/android.yml/badge.svg)](https://github.com/theankitverse/relay/actions/workflows/android.yml)
[![Android 8+](https://img.shields.io/badge/Android-8%2B-7cffd0?labelColor=182724)](build.gradle)
[![Pilot 1.1](https://img.shields.io/badge/pilot-v1.1-f3bf74?labelColor=182724)](https://github.com/theankitverse/relay/releases/tag/v1.1)

**[Download the Android APK](https://github.com/theankitverse/relay/releases/download/v1.1/Relay-1.1.apk)** · [Release notes](https://github.com/theankitverse/relay/releases/tag/v1.1) · [Checksums](https://github.com/theankitverse/relay/releases/download/v1.1/SHA256SUMS.txt) · [User guide](docs/guide.md)

Relay reads a UPI QR code on your phone and shows the recipient and amount. You can rehearse the steps offline or use the optional assistant to navigate supported English `*99#` menus over the cellular network.

> [!IMPORTANT]
> **Experimental personal project.** A live phone test verified menu navigation through the UPI ID prompt on v0.7. Real transfers, recipient acceptance and the new mobile-number route remain unverified. Relay cannot authenticate a QR, match merchant orders or confirm payment success. It is independent of banks and NPCI.

## Try it without calling

1. Save the [sample QR](checks/Relay-test-QR.png) and choose **Scan from image** in Relay.
2. Check that the review shows `demo@example` and **₹42.50**.
3. Tap **Rehearse without calling**. The sample disables live calls and works without enabling Accessibility.

## What runs where

| Feature | Connection | What happens |
| --- | --- | --- |
| Camera or image scan | None | CameraX and ZXing decode a standard `upi://pay` code on device. |
| Rehearsal | None | Local example menus show the replies Relay would choose. |
| Menu or field check | Cellular | Relay calls `*99#` and stops before submitting a recipient. |
| Assisted transfer | Cellular | After you tap Pay, Relay submits the reviewed details through supported phone menus. You verify the bank prompt and enter your PIN yourself. |

**If an ID fails outside Relay too**, check with the recipient and your bank. The separate mobile-number route requires a number the recipient confirms. It can lead to a different account. Relay never guesses a number from the QR or retries a payment automatically.

## Install and verify

The v1.1 pilot requires Android 8 or newer. Download the APK and checksum file above into one folder and compare the digest before installing.

```sh
shasum -a 256 Relay-1.1.apk
grep 'Relay-1.1.apk' SHA256SUMS.txt
```

The pilot APK is non-debuggable and signed with the project's local Android debug certificate. The private key is excluded. An APK built with another key cannot update this install.

### Permissions and privacy

- **Camera** supports live scanning. The image picker works without it.
- **Phone** lets Relay call `*99#` after confirmation. Use a bank-linked SIM with carrier support.
- **Accessibility** lets the assistant read and act on supported phone dialogs. Review the disclosure before enabling it. You can disable the service in Android Settings.
- Relay requests no Internet permission and stores no payment history. The mobile network receives USSD replies. Copying an ID places it on the system clipboard.

Cancel in the phone dialog if the payee or amount is missing or wrong. Stopping the assistant only stops automatic replies. Check with your bank before retrying. [Read the setup and troubleshooting guide](docs/guide.md).

## Build and test

Use JDK 21 and Android SDK 35. The first build downloads dependencies.

```sh
git clone https://github.com/theankitverse/relay.git
cd relay
./checks/run.sh
./gradlew assemblePilot lintPilot testPilotUnitTest
```

The APK appears at `build/outputs/apk/pilot/Relay-pilot.apk`. The tests use synthetic QR frames, simulated menus and Robolectric. They do not contact a bank.

## Explore the project

[QR decoder](src/main/java/in/relay/scan/Qr.java) · [Payment parser](src/main/java/in/relay/scan/Payment.java) · [Menu decisions](src/main/java/in/relay/scan/MenuFlow.java) · [Android service](src/main/java/in/relay/scan/UssdService.java)

[Changelog](CHANGELOG.md) · [Contribution guide](CONTRIBUTING.md) · [Report a security issue privately](SECURITY.md) · [Third-party notices](NOTICE.md)
