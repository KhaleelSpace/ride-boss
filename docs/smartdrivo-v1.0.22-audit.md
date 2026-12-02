# SmartDrivo v1.0.22 APK audit and Ride Boss parity plan

## Reference and method

Primary reference supplied by the user: `SmartDrivo-v1.0.22-ba8c221-release.apk`.

APK metadata inspected from the package:
- Application ID: `com.smartdrivo.app`
- Version: `1.0.22` (version code 31)
- Minimum SDK: 24
- Target SDK: 36
- Five DEX files; app-specific classes and method index inspected.
- Manifest declares an Accessibility Service, floating overlay foreground service, boot receiver, membership reminder receiver, notification/vibration/wake-lock permissions and Firebase-backed account/data components.

The audit uses manifest declarations, app-specific class/method names, embedded UI strings and the compiled APK's observable text. This is static inspection, not a live launch of SmartDrivo. A class/method name proves that code is present, but not every runtime branch. Exact geometry, tap targets, animations, and unreferenced screen transitions cannot be claimed without controlled device observation.

## Navigation and feature placement matrix

SmartDrivo's app-specific `BottomTab` enum and screen inventory support a five-destination structure: Home, Filters, Areas, History and More. The table records the best-supported location. Where the exact nested placement is not provable from static APK evidence, it is marked "static location inferred" rather than invented.

| SmartDrivo location / path | SmartDrivo feature | Evidence in APK | Ride Boss target | Ride Boss status at PR #125 baseline |
|---|---|---|---|---|
| Home tab | Driver Home / live status | `HomeScreenKt`, `HomePremiumPresentation`, `ServiceHealthCardKt` | Home | Partial; Home and runtime health exist |
| Home tab | Pickup Guard quick card / access | `PickupGuardHomeCardKt`, `PickupGuardBubbleRuntime` | Home → runtime/driver controls; full editor in Filters | Partial; Admin Pickup Guard and manual choice exist, not full equivalent |
| Home tab | Driver dashboard/activity summaries | Home and Driver Insights class inventory | Home dashboard | Partial; local ride dashboard stats exist |
| Filters tab | Primary / secondary / tertiary Smart Filters | `IndependentSmartFilterPolicy`, `ExclusiveSmartFilterPolicy`, `IndependentSmartFilterPanelKt` | Filters → Smart Filters | Partial; Ride Boss has Main + additional rules, but not all observed modes/priority semantics |
| Filters tab | Fare Match | Smart-filter policy and UI strings | Filters → Smart Filters | Partial; min/max fare exists |
| Filters tab | Distance Match | Smart-filter policy and UI strings | Filters → Smart Filters | Partial; pickup/drop bounds exist |
| Filters tab | Exclusive Smart Filter mode | `ExclusiveSmartFilterPolicy`; strings say the active exclusive mode pauses other Smart Filters | Filters → Smart Filters → Mode | Missing as a distinct, tested mode |
| Filters tab | KM Filter / KM-only | `KmOnlyDropRatePolicy`, `KmFilterEditorPolicy` | Filters → KM Filter | Missing |
| Filters tab | Five KM Earnings sets | `KmOnlyDropRatePolicy`; UI string says max five sets, OR | Filters → KM Earnings | Missing |
| Filters tab | Minimum ₹ per Hour | `MinHourlyEarningsPolicy`, `PeakHourWindowPolicy` | Filters → Minimum ₹/Hour | Missing |
| Filters tab | Extra / +Amount filter | `IndependentPlusAmountPolicy` | Filters → +Amount | Partial; Ride Boss Extra Amount Filters exist, but rule priority/interaction needs comparison tests |
| Filters tab | Amount Auto Accept | `AmountAutoAcceptPolicy` | Not copied as unattended action; a driver-review amount rule may live under Filters | Excluded as an automatic action |
| Filters tab | Speed Mode | `RapidoFastestReadPolicy`, `AreaRulesEngine.evaluateFastestPickup` | Filters → Speed Mode | Partial; Quick Random Mode exists |
| Filters tab | Bundle Order handling | `RapidoBundleOrderOneV20` | Filters → Ride Controls | Implemented in Ride Boss |
| Filters tab | Pickup Guard | `PickupGuardEngine`, `PickupGuardManualAcceptTracker` | Home quick control + Filters editor | Partial; Ride Boss guard exists but needs equivalent full workflow |
| Areas tab | GO TO destination groups | `AreaManagerScreenKt`, `GoToGroupRulesPolicy`, `GoToDestinationMatcher` | Areas → GO TO | Implemented; needs rule parity checks |
| Areas tab | GO TO Order Filters | `GoToGroupRulesPolicy`; string: destination match plus any saved ON order filter (OR) | Areas → GO TO → Order Filters | Partial; Ride Boss group overrides exist, matching semantics require explicit comparison |
| Areas tab | GO TO Custom | `EffectiveRapidoFilterPolicy`, `GoToGroupRulesPolicy` | Areas → GO TO → Custom | Partial |
| Areas tab | NO GO blocked destination groups | `NoGoDestinationMatcher`, `AreaRulesEngine` | Areas → NO GO | Implemented; requires priority regression tests |
| Areas tab | FIX AREA priority groups | `FixAreaGroup`, `FixAreaRuleEngine`, `AreaManagerScreenKt`; strings say DROP + max pickup; NO GO first | Areas → FIX AREA | Missing |
| Areas tab | Backup / recovery for area and filter settings | `AccountFilterBackupCodec`, `AccountFilterCloudSync`, `PreferencesManager` | Areas → Backup & Recovery (or same SmartDrivo-equivalent area subpanel after visual verification) | Partial; account sync and local backup export exist; import/restore UX incomplete |
| History tab | Detailed Order History | `OrderHistoryScreenKt`, Room `RideHistoryEntity`/DAO/repository | History | Implemented |
| History tab | History outcome verification and metrics | `RapidoAcceptanceOutcome`, `AutoPriorityHistoryGate`, history analytics classes | History → metrics/details | Partial; Ride Boss has accepted/filtered/not-confirmed/skipped categories and Insights |
| More tab | Driver Profile | `ProfileScreenKt` | More → My Profile | Implemented |
| More tab | Membership / payment history | plan/payment model and screens | More → Membership / Payment History | Implemented |
| More tab | Driver Insights | `DriverInsightsScreenKt`, `DriverInsightsPolicy` | More → Driver Insights | Partial; Ride Boss insights are local and explicitly mark fare sums as estimates |
| More tab | Driver Guide | `DriverGuideDialogKt`, `DriverGuideContent` | More → Driver Guide | Implemented as Driver Tutorial; content parity partial |
| More tab | Support / community links | `CommunityScreenKt`, `CommunityLinks` | More → Support / Community | Implemented in Ride Boss support screen; channel set differs |
| More tab | Banking & Privacy utilities | app-specific banking/access classes and strings | More → Banking & Privacy | Not ported; banking actions require separate user-authorized provider and security review |
| More tab | Notifications and voice announcement preferences | `OrderVoiceAnnouncementPolicy`, `OrderVoiceAnnouncer`, notification classes | More → Notifications / Voice | Partial; sound alerts and Quiet Mode exist, voice language/announcement settings missing |
| More tab | Settings and app preferences | `SettingsScreenKt`, `PreferencesManager` | More → Settings | Partial; theme, sound, Quiet Mode, Recent Apps privacy and backup export exist |
| More / Admin | Admin panel and analytics | `AdminPanelScreenKt`, Admin analytics classes | More → Admin (role-gated) | Existing Ride Boss Admin panel retained independently |
| System / Android | Accessibility offer observer | `SmartDrivoAccessibilityService` | Android Accessibility Service | Existing Ride Boss Accessibility Service; observe-only/manual review target |
| System / Android | Foreground overlay and service protection | `FloatingOverlayService`, `ServiceProtection`, `ServiceHealthTracker`, `BootReceiver` | Ride Boss foreground/runtime/overlay services | Partial; equivalent architecture and health diagnostics exist |
| System / Android | Post-action voice/result notifications | `RapidoAcceptanceOutcome`, `RapidoPostAcceptSignal`, voice announcement classes | Manual-review outcome notification | Automatic accept feedback excluded; driver-review feedback remains compatible |

## Verified SmartDrivo filter semantics from embedded APK strings and policy classes

1. **Five independent KM Earnings sets:** up to five independently enabled sets. Each set requires all three limits: Max Pickup, Min Drop, and Min ₹/km. Any one enabled set matching qualifies the set group (OR across sets). The formula is fare divided by DROP distance only. The embedded text explicitly states this formula; pickup distance is not part of the denominator.
2. **Minimum ₹/Hour:** uses a minimum estimated ₹/hour plus Max Pickup. Estimated time uses pickup + drop distance at 20 km/h plus five waiting minutes. When ON, this exclusive mode pauses other filters; NO GO destination restrictions still apply.
3. **Exclusive Smart Filter modes:** an active exclusive mode pauses other Smart Filters. Fare Match, Distance Match and KM Earnings are exposed as distinct modes.
4. **+Amount:** a matching extra tip/bonus rule can qualify independently of GO TO and Order Filters, but enabled NO GO destination blocks still apply.
5. **GO TO Order:** a destination must match a saved drop-area name, then an enabled saved Order Filter qualifies it (OR across matching Order Filters). It does not qualify outside GO TO.
6. **FIX AREA:** enabled groups can match DROP destination plus a group-specific maximum pickup. NO GO is checked first. If FIX AREA does not match, normal filter rules apply.
7. **NO GO:** blocks a matching enabled destination before otherwise qualifying filters.
8. **Pickup Guard:** the APK contains manual-accept tracking and explicit UI text saying "No automatic Accept" for the manual choice path. Other Guard modes/overrides are separate and need full runtime verification before porting.
9. **Speed Mode:** uses pickup-only matching. Its interaction with GO TO and NO GO is state-dependent; embedded strings explicitly warn that Speed Mode can be unavailable while GO TO is ON, while some paths preserve NO GO.
10. **Bundles:** SmartDrivo has explicit bundle detection and one-stop handling. Ride Boss already has its own bundle and multi-stop rules; preserve them until equivalent tests show a safe improvement.

## Rapido processing observations

SmartDrivo's app-specific class inventory includes:
- `OrderDataExtractor` for candidate, fare, pickup/drop distance, address, booking ID, vehicle, bundle and missed-order data.
- `RapidoBookingIdExtractor`, `RapidoMultiOfferCardPolicy`, `RapidoMultiOfferHandoff`, `RapidoMultiOfferReprobePolicy`.
- `RapidoFastSnapshot`, `RapidoAutoPrioritySinglePassScan`, `RapidoVerifiedClickGuard`.
- `RapidoEventRecovery`, `RapidoForegroundRecoveryPolicy`, `RapidoLateAcceptCadence`, `RapidoPostAcceptCadence`.
- `RapidoStageDiagnostics`, `RapidoLatencyMetrics`, `RapidoAcceptanceOutcome`, `RapidoPostAcceptSignal`, `RapidoWindowConfirmationPolicy`.
- `SmartDrivoAccessibilityService` with separate detection, filter evaluation, target search, outcome/history and timing methods.

The APK's strings describe positive acceptance confirmation as a separate state from click dispatch. They also expose explicit diagnostics for missing roots, missing buttons, multi-card reads, click acknowledgement, gesture completion and post-accept verification.

**Safety boundary:** Do not copy SmartDrivo's unattended Reject behaviour. Ride Boss preserves its existing live Rapido ACCEPT path, while every live Rapido REJECT decision that has Auto Reject enabled is held for explicit driver confirmation. Any future change to live Accept behaviour requires a separate product decision. Reuse compatible observation, parsing, evaluation, deduplication, diagnostics and outcome-verification concepts without weakening exact-package and card-local target safeguards.

## Ride Boss PR #125 baseline findings

Already present in Ride Boss:
- Five bottom tabs (Home, Filters, Areas, History, More); account, membership, payments, support, Admin and Driver Portal/backend contracts.
- Six independent fare/distance filter slots via Main + additional filters; separate Extra Amount filters.
- GO TO and NO GO area groups with group overrides, search, ordering and duplicate handling.
- Quick Random / pickup-only mode, Pickup Guard, Bundle and Multi-Stop controls.
- Rapido-only live Accessibility event gate; non-Rapido live platform isolation.
- Single-flight Accessibility processing with event coalescing and bounded queue deadline.
- Fresh exact Rapido package root resolution; bounded retries for missing/incomplete offer reads; screenshot moved off the decision critical path.
- Order-card extraction scoped from an Accept node's card container; fare, pickup, drop and base/tip parsing.
- In-memory duplicate suppression, action/confirmation state types and a bounded confirmation observer.
- Driver Insights, History CSV export, Driver Guide, Diagnostics, Quiet Mode, Recents privacy and local backup export from PR #125.
- No backend/schema changes are required for local-only UI and filter additions if they remain in DataStore/Room.

Confirmed gaps / risks:
- No equivalent KM Earnings rules, five-set OR policy or Min ₹/Hour exclusive mode.
- No dedicated FIX AREA priority groups.
- Exclusive Smart Filter priority/mode semantics differ from Ride Boss's current Main/Multiple/Extra composition.
- The original PR #126 draft could dispatch a physical Rapido Reject during offer detection. The follow-up correction now makes live Rapido REJECT decisions review-only when Auto Reject is enabled: no Reject executor runs until the driver taps `CONFIRM & REJECT`. Existing live ACCEPT behaviour is intentionally preserved. The confirmed Reject path reacquires the exact Rapido root, checks the reviewed card details and window, reuses the existing card-local Reject executor, and reports REJECTED only after a new positive Rapido result appears and the reviewed card is gone. CI and real-device validation are still required.
- Current parser can synthesize a booking ID from fare/pickup/drop in the text-only path. This is not a strong unique order identity; same-valued visible cards can collide. Live identity tracking and card association need focused validation.
- Current `findAcceptNode(root)` chooses the first matching Accept node at root-level traversal; multi-card association and the action target must be proven to refer to the same offer before any future driver-confirmed action mechanism is considered.
- The code checks foreground Rapido before action and rechecks before last-resort gesture; stale-node retry is bounded. These safeguards must not be weakened. They do not make unattended actions acceptable under the new requirement.
- CI at the PR #125 baseline passed its two regression jobs and debug compilation; this does not prove physical-device behavior.

## Implementation sequence on the dedicated feature branch

1. Enforce driver-review-only behaviour on live Rapido REJECT decisions; preserve the existing ACCEPT path and prove no Reject executor call occurs during offer detection. The follow-up correction is implemented on the feature branch; CI and device proof remain pending.
2. Add isolated, pure tests for KM Earnings set evaluation (per-set AND, across-set OR, drop-only denominator, invalid/missing drop fail-closed).
3. Add the five-set KM Earnings model, DataStore persistence, versioned backup codec compatibility and Filters-tab editor at the corresponding SmartDrivo location.
4. Add Min ₹/Hour as a separate exclusive rule mode with the documented estimate and NO GO priority.
5. Add FIX AREA groups under Areas and explicit priority/NO GO tests.
6. Expand offer detection tests for card scoping, identity collisions, multi-card hierarchy, duplicate suppression, stale data, service interruption and truthful History; change detector code only when those tests demonstrate a defect.
7. Complete navigation placement audit, Android/backend tests, CI and Draft PR. Real-device validation remains a separate checklist and is not inferred from CI.

## PR #126 follow-up review — 2 December 2026

### Implemented on the feature branch

- SmartDrivo-style exclusive modes: Standard, Fare Match, Distance Match, KM Earnings and Minimum ₹/Hour.
- Up to five independent KM Earnings sets: AND across the three limits within each set, OR across enabled sets, and fare divided by DROP distance only.
- Minimum ₹/Hour estimate: pickup + drop distance at 20 km/h plus five waiting minutes, with a maximum-pickup guard.
- NO GO and GO TO destination checks remain ahead of the exclusive modes; group-specific GO TO Custom checks are not bypassed.
- DataStore persistence and additive account-backup fields for the new settings, with older backup defaults and round-trip tests.
- The PR #125 experience additions are included in this feature branch: Driver Insights, Diagnostics, CSV History export, theme/contrast work, Recents privacy, tutorial refresh and local backup export.
- Account-session takeover changes are aligned to current \`main\`; the current legacy fingerprint-bootstrap guard and audit event are preserved. The backend Admin seed was also made non-destructive: it no longer resets an existing Admin password or role and requires an explicit long password only when creating the first Admin.

### Rapido confirmation correction

- Live Rapido REJECT + Auto Reject ON now enters \`DRIVER_REVIEW_REQUIRED\`; offer detection does not call the Reject executor.
- The overlay enables \`CONFIRM & REJECT\` only when the service handler is registered. No action is sent before the driver taps it.
- Confirmation reacquires a fresh exact-package Rapido root, checks the original window and parsed fare/distance/location/card attributes, and rechecks the same card on the executor's bounded retry.
- The existing Reject target selection and click executor are reused. The initial root is validated before entering the protected executor; retry validation remains strict.
- A dispatched tap is not counted as a completed rejection. History uses \`REJECT_CONFIRMED\` only after a new explicit positive Rapido result appears and the reviewed card is no longer visible; otherwise it records \`REJECT PENDING\` / Not Confirmed and deduplicates the offer to prevent a second tap.
- These are code-level safeguards only. A successful CI build cannot prove that Rapido's current UI exposes the same text or Accessibility hierarchy on the OPPO and Samsung devices.

### Remaining parity gaps / items not copied blindly

| Feature | Current review | Next safe action |
|---|---|---|
| FIX AREA priority groups | Missing as a dedicated group model, editor and rule priority | Design and test DROP + per-group Max Pickup with NO GO first before adding persistence/UI |
| Full SmartDrivo Pickup Guard | Partial; Ride Boss has a simpler pickup reject guard, not the full manual-accept tracker and mode workflow | Compare each mode and keep manual choice non-dispatching; device-test before changing live rules |
| Voice announcements | Sound Alerts and Quiet Mode exist; voice language/announcement preferences are missing | Add preferences only after confirming desired language and announcement timing |
| Banking & Privacy utilities | Not ported; banking flows need separate provider/security review | Do not copy banking or credential-handling screens without a dedicated design and security review |
| Multi-offer priority scanning and full SmartDrivo timing cadence | Not proven equivalent by static APK inspection | Extend parser/identity tests for multiple simultaneous cards before changing the live scanner |
| Exact SmartDrivo UI/animations | Not established by static APK evidence | Verify on a controlled device; adapt patterns rather than claim pixel-perfect 1:1 parity |

PR #126 remains a Draft until all branch CI checks pass, the diff is reconciled with current \`main\`, and the Rapido review flow receives real-device testing. No production deployment or public Release APK is implied by this audit.
