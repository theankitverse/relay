# Relay 1.1 for Android 8+

Experimental personal test build. It scans standard UPI payment QRs on device and offers optional English `*99#` menu assistance. In version 0.7 on Android 16 with HyperOS 3, the live menu-only test selected Send Money and UPI ID, reached the recipient prompt and returned to Relay. No recipient, amount or PIN was submitted. Later steps and real payments are unverified. The app cannot authenticate the payee, verify signed QRs, transfer merchant order references or confirm the outcome. Avoid merchant checkout flows that require order matching.

## If `*99#` also rejects a manually typed UPI ID

A rejection reproduced outside Relay cannot be resolved by changing how Relay fills the field. Check the recipient address directly with the recipient and ask the bank about the `*99#` lookup. Do not change the spelling or strip punctuation. No request is retried automatically.

The new **Pay by mobile number** option uses the separate Mobile No. entry under Send Money. It is an independent transfer. Only use a number the recipient has confirmed is registered for this service. It can point to a different account from their QR. No number is inferred from the UPI ID. No amount or order reference is carried over. For a QR-only merchant or order requiring reconciliation, stop and ask the merchant for a supported payment method.

* For a menu-only check, tap **Pay by mobile number → Test mobile menu only → Test menus**. Choose the linked SIM. Leave all input fields empty. Relay calls `*99#` and selects at most two menu numbers. It stops at the mobile number prompt and attempts to cancel. Cancel any remaining dialog. This cannot verify number lookup.
* For a local simulation, enter the recipient’s 10 digits without +91 or spaces, tap **Review number**, enter the amount and choose **More options → Rehearse without calling**.
* For a real transfer, the Pay button on the review screen starts a USSD session. Verify the number first, and cancel if the bank does not show the expected recipient and amount. Enter a PIN only in the official phone prompt. Check the bank before any retry.

The updated accessibility disclosure covers both routes and is shown again on upgrade. No new Android permissions are required. The mobile route was tested with synthetic prompts and Robolectric. It has not been tested on a carrier or with a real payment.

## Try without calling

Scan the [sample QR](checks/Relay-test-QR.png) or open it using Scan from image. The review shows demo@example and ₹42.50. Select Rehearse without calling to exercise the reply logic against example prompts. The sample address disables both call buttons. Rehearsal never requires Phone permission or Accessibility and cannot check device compatibility.

## Menu-only device test

After setup, open **Scanner and test tools**, tap **Test `*99#` menus only** and confirm **Test menus**. This calls the real network and sends at most two single-digit selections, Send Money and UPI ID. A test carries no recipient or amount. It stops before providing any payment details and tries to cancel the UPI ID dialog. Choose your linked SIM if prompted. Do not enter a PIN or type any replies. Close any remaining dialog with Cancel. The test shows progress inside Relay. It cannot verify a full transfer.

## Check a specific ID without submitting it

On the payment screen, choose More options → Check ID without sending → Check field. This calls `*99#` and selects Send Money and UPI ID on supported menus. The app fills the phone field, waits half a second, compares the actual characters and attempts to cancel. It does not press Send for the ID. Never tap Send yourself during this check. Cancel any remaining dialog. The check requires an active registered SIM and the same permissions as the assistant. A match confirms local field contents only. The service may still reject the ID. Do not remove a hyphen or try a different spelling.

## Setup

1. Select Set up `*99#` assistant. Read the disclosure. If you agree, enable Relay • `*99#` assistant in Android Accessibility and return to Relay.
2. Choose Allow `*99#` calling to grant Phone permission. If Android restricts Accessibility or the service does not connect, use More options on the review screen for manual dialling.
3. Scan a standard upi://pay code, verify the ID and specify a positive INR amount. A positive amount in the QR is fixed. Check the amount and ID again before tapping the Pay button. This single tap confirms the displayed address and amount. This starts a real USSD session. Choose your bank-linked SIM if asked. Mobile network coverage, bank registration and operator support are required.
4. The assistant recognises certain numbered English menu items, submits the reviewed ID and amount, and skips remarks only when explicitly offered. Unsupported steps require manual action. If in doubt, cancel in the phone dialog. Stopping the assistant alone only stops automatic replies.
5. Verify the bank-provided name and amount. Cancel if either is missing or wrong. Only enter your UPI PIN yourself in the official phone prompt. Check the bank result before retrying. Relay never confirms a transfer or saves a beneficiary.

## Permissions and implementation

Android Accessibility is powerful. The service requests window content access and restricts events to com.android.phone. It listens during a confirmed session, expects standard Android or HyperOS message, reply, Send and Cancel controls, and does not request gestures, screenshots or text-change events. It checks the non-editable prompt before looking up a reply field. Password and sensitive fields, unexpected prompts and validation failures stop automatic replies. A session expires within 60 seconds, with a 20-second response limit for each step. Incompatible layouts, hidden fields, different menu wording, language or dual-SIM selection can require manual interaction. Disable the service from Accessibility whenever desired.

The only automatic call target is `*99#`. CALL_PHONE is needed for Android Telecom. The app has no Internet permission. The mobile network receives the USSD replies. Relay stores consent locally and keeps no payment history. Copy UPI ID writes the address to the system clipboard. Rotation or process recreation can reset review and stop assistance.

## Build and verify

Open in Android Studio using SDK 35 and JDK 17 or 21. Dependency setup requires network access. The non-debuggable pilot variant uses a local debug certificate for testing. The signing key is excluded from this repository. A rebuild signed by a different key cannot update an existing install. This build has no production or store approval.

    ./gradlew assemblePilot lintPilot testPilotUnitTest
    mkdir -p build/checks
    javac -cp 'libs/*' -d build/checks checks/*.java src/main/java/in/relay/scan/{Qr,Payment,MenuFlow,Rehearsal}.java
    java -cp 'build/checks:libs/*' in.relay.scan.Check
    java -cp 'build/checks:libs/*' in.relay.scan.AssistCheck

The verification commands use Bash or Zsh. The standalone tests cover synthetic camera frames, image decoding, parser validation and menu decisions. Robolectric simulates the app, phone call, permission setup and service lifecycle. The automated local tests do not exercise real USSD dialogs, camera hardware or money movement. The separate handset run verified menu navigation only.

Uses ZXing Core 3.5.3, AndroidX CameraX 1.4.2 and Activity 1.9.3 under Apache License 2.0. See LICENSE-ZXing.txt.

## Recipient checks in 1.0

Literal ASCII hyphens and percent-encoded hyphens (%2D or %2d) are preserved. Lookalike dashes and nested escapes require verification and manual entry. After filling a recipient, Relay waits 350 ms and checks the current phone dialog and the exact contents of its reply field before sending. If a recognised invalid-address response follows, Relay stops before submitting an amount. The app does not try alternate spellings.

Synthetic QR, menu, field comparison and simulated Android clipboard tests passed. Live bank acceptance and phone field behaviour after recipient entry remain unverified.
