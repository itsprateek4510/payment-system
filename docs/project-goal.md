# Project Goal

## End goal (interview live demo)

Build a **working UPI-without-internet payment application** that can be demonstrated live in an interview:

- I can show a **QR code** from the app.
- A **real other person** (on a real phone, using the internet) scans/pays.
- The payment completes **end to end** in real time, and the result is visible in the app/backend.

This is the primary success criterion. The demo must work with real people/devices, not only with a local simulator.

## Product philosophy

Every part of the application is built around this live-demo flow.

- **Real flow first:** QR -> scan/pay -> backend verifies/settles -> both sides see the result.
- **Demo-ready:** the system should be runnable and explainable in an interview setting.
- **Simple, honest building blocks:** use clear components (model, repository, service, crypto, API, UI) so each step of the payment can be shown and defended.
- **Build on this philosophy only:** future features should support the same real-person, real-payment demo path; avoid adding complexity that does not help the core flow.

## What "done" means for the demo

1. Receiver/account can be represented as a QR code.
2. Another real person can initiate the payment from their device.
3. Backend receives the payment request/packet over the internet.
4. Backend validates, prevents duplicate settlement, and settles once.
5. Sender/receiver balances or transaction status update visibly.
6. The same flow can be repeated live during an interview.
