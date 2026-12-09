# Firebase rollout for Kilo Quest

Status: product and release plan. It does not activate a cloud service.

## Required invariants

Navigation, offline maps, the quiet children’s experience and local pairing continue without Firebase. A remote flag can narrow rollout, never grant access or replace a local opt-in. Do not put credentials in a client-readable config. No automatic uploads of routes, child content, photos, audio or health data in the diagnostic pilot.

Release signing, publishing and Play track readback remain in GitHub Actions and Google Play. App Distribution is a distinct tester channel, not a Play release.

## Build products

| Product | Decision and release gate |
| --- | --- |
| App Check | Pilot candidate. Validate the admitted private test app, SDK/provider and server rejection paths; this is not authentication. |
| Authentication | Only allowlisted adult pilot accounts initially. Keep optional adult trip sync a separate product decision. |
| Cloud Functions | Start with the one-report callable and exact payload schema; validate limits and server-side authorization before real traffic. |
| Firestore | Minimum diagnostic record and expiration in a verified clean project; prove access denial, deletion and no route data. |
| Cloud Storage | Not required for the pilot. Review separately if an adult explicitly shares media or if we need build artifacts in a restricted QA environment. |
| Realtime Database; SQL Connect | Alternatives, not additional copies of the same data. Re-evaluate only for a documented realtime or relational requirement. |
| Hosting; App Hosting | Static support pages may fit Hosting; App Hosting needs a separate dynamic web use case. Neither changes Android navigation or the Play listing by itself. |
| Phone Number Verification | Not required; no collection of phone numbers for the pilot. |
| Firebase AI Logic | Leave out of children’s and navigational flows. Reconsider only for a specific adult opt-in use with a vetted data and offline plan. |
| Extensions | Treat each extension as a separate review of permissions, data, costs and shutdown behavior. No blanket installs. |

## Run products

| Product | Decision and release gate |
| --- | --- |
| Test Lab | Start with synthetic permissionless fixture. A local manifest test is not a device run. Cloud results and cost limits must be verified before counting any check toward release. |
| App Distribution | Optional, restricted adult QA channel for a separate APK; does not publish to the Play Core Test. |
| Remote Config | Kill switch for optional experiments only. Start off, reject stale values, and never let it turn on data collection without current local permission. |
| Crashlytics | Not the single-report delivery mechanism. Consider separately for restricted adult crash QA and only after verifying exact reports, consent and absence of unexpected data. |
| Performance Monitoring | Consider for narrowly scoped opt-in adult QA after auditing auto-collected events/URLs and verifying egress; no always-on SDK in family builds. |
| Cloud Messaging | Separate future opt-in feature for adult coordination. No prompts during driving and no route, child, or health data in push payloads. |
| Google Analytics; A/B Testing; In-App Messaging | Keep off by default. Need a concrete benefit, separate consent/policy review and no targeting in the children’s experience. |

Use the [Local Emulator Suite](https://firebase.google.com/docs/emulator-suite) for synthetic integration checks before live tests. See [Firebase Build products](https://firebase.google.com/products-build), [Run products](https://firebase.google.com/products-run), and [Android Play data-disclosure guidance](https://firebase.google.com/docs/android/play-data-disclosure). Product-specific capabilities and cost limits must be checked before activation.

## Next steps

1. Keep QA manifests and CI evidence explicit (#776). Test a real permissionless fixture with a controlled project, then separately validate physical-device scenarios.
2. Finish the private diagnostic integration (#770). Verify target project isolation, offline and no-consent behavior, one synthetic report, server denial paths, retention and rollback.
3. Consider one adult-facing capability at a time; present each visible UX concept before app implementation. Any extra accounts or data flows require their own review and acceptance tests.
