# Testing

Written 2026-10-26 from `src/test/java/com/mrbean/backend/**`. Last full run recorded: **30 tests, all passing (2026-10-25)** — see `backend-plan.md` §8.

## How to run

```powershell
. .\scripts\env.ps1
.\mvnw.cmd test
```

- Tests start a throw-away **embedded MongoDB 7.0.14** (flapdoodle), downloaded once into `.tooling\embedmongo`. Your real database is never touched.
- They generate **fresh engine key pairs** once per run (`IntegrationTestBase` writes them to a temporary key folder), so the lab keys are not needed. `EngineFixtures` builds signed, encrypted records with them.
- They drive the server with the engine's **own** code: the delivery client (`HttpDeliveryAdapter`, `DeliveryRunner`), the grant vault (`RescuerVault`), the phone's account manager (`mrbean-client`), and the real SQLite record store for simulated phones.
- Test configuration: `src/test/resources/application.yml` (database `mrbean-test`, upload token on). Shared setup: `IntegrationTestBase` (one Spring context on a random port, reset before each test).

Run one class: `.\mvnw.cmd test -Dtest=DuplicateUploadTest`.

## What each test proves

### `auth/AuthFlowTest` — accounts and roles (8)
| Test | Proves |
|---|---|
| `registerNeedsPhoneEmailPasswordAndAlwaysCreatesSurvivor` | Required fields; email/phone normalised; role always SURVIVOR |
| `duplicateEmailOrPhoneIsRefused` | 409 on duplicate email or phone |
| `loginByEmailOrPhoneAndWrongPasswordIsRejected` | Login by either identifier; wrong password 401 |
| `anotherAccountCanUseALinkedPhoneButDoesNotTakeItOver` | A phone links once; a second survivor can sign in on it without becoming its owner; a rescuer cannot |
| `forgedDeviceFingerprintIsRejectedAndNoAccountIsLeftBehind` | Fingerprint must match the key; no half-created account |
| `rolesComeFromTheDatabaseAndTakeEffectImmediately` | Promotion/demotion applies on the same token |
| `blockedAccountCannotLogInAndItsTokenStopsWorking` | Block = no login, old token rejected |
| `adminCannotChangeOwnRole` | Self-change refused |

### `ingest/IngestContractTest` — engine upload contract (6)
| Test | Proves |
|---|---|
| `healthProofPassesOnlyWithTheRightTokenAndPinnedKey` | Probe SUCCESS only with the right token and the pinned ingest key; AUTH_REJECTED otherwise |
| `batchIsAcceptedWithVerifiableReceiptsAndRepeatUploadIsIdempotent` | Receipts verify; repeat upload returns identical receipts |
| `sameIdWithDifferentContentIsAConflictAndFirstCopyWins` | CONFLICT; the stored copy is unchanged |
| `tamperedEnvelopeIsRejectedAndNeverStored` | Bad signature → INVALID_ENVELOPE, nothing stored |
| `engineDeliveryRunnerDrainsTheQueueAndStopsWhenNothingIsPending` | The engine's runner uploads 21 records in batches and stops |
| `malformedOrOversizedBatchesAreRefusedAsAWhole` | 400 / 413 |

### `ingest/DuplicateUploadTest` — the same record from many phones (4)
| Test | Proves |
|---|---|
| `sameRecordsRelayedByThreePhonesAreStoredAndCountedOnceWithOneReceipt` | Survivor + 2 relays: one envelope, one receipt for all, correct counts |
| `manyPhonesUploadingTheSameRecordsAtTheSameMomentStillCountOnce` | 12 simultaneous uploaders: still one copy and correct `uploadCount` |
| `reprojectingAfterACrashDoesNotCountRecordsTwice` | Startup re-projection does not double-count |
| `sameSosRelayedByManyPhonesIsOneSosWithItsDeliveryCount` | One SOS, `uploads` = number of deliveries |

Two real bugs were found by this class on 2026-10-25 and fixed: lost counter updates under concurrent uploads (now atomic `$inc`/`$set`), and double-counting on re-projection (counts now recomputed). Repeated 5 times, stable.

### `rescuer/RescuerViewTest` — rescuer views (4)
| Test | Proves |
|---|---|
| `rescuerSeesDecryptedLinkedSurvivorsSosFirstAndSurvivorsSeeNothing` | Decryption, account join, SOS first, every rescuer endpoint 403 for survivors |
| `olderSosTextIsIgnoredAndRetiredClosuresAreRefused` | Pre-2026-10-25 SOS still readable (text ignored); closures refused |
| `syntheticAndForeignRecipientRecordsAreStoredButNeverShown` | SYNTHETIC and UNDECRYPTABLE handling |
| `adminCanAlsoReadRescuerViews` | ADMIN has rescuer access |

### `rescuer/GrantFlowTest` — offline grant (3)
| Test | Proves |
|---|---|
| `rescuerPhoneImportsSealedGrantAndDecryptsSurvivorRecordsOffline` | The engine's vault imports the grant and decrypts an SOS offline |
| `capturedGrantIsUselessOnAnyOtherPhone` | Sealed to one phone's origin key |
| `survivorsCannotGetGrantsAndRescuersCannotUseSomeoneElsesPhone` | 403 for survivors; 409 for another account's phone |

### `app/PhoneAccountManagerTest` — the phone's account layer against the real server (3)
| Test | Proves |
|---|---|
| `survivorSignsUpOncePhoneUploadsAutomaticallyAndRecordsAreMatchedToTheAccount` | Sign-up configures automatic upload; records matched to the person |
| `promotedRescuerGetsOfflineAccessOnRefreshReadsTheServerAndLosesAccessWhenDemoted` | Refresh downloads/imports the grant; demotion removes access |
| `loginByPhoneNumberFromANewPhoneLinksTheNewPhoneToo` | Second phone linked by phone-number login |

### `e2e/MeshToRescuerEndToEndTest` — the whole chain (1)
`survivorDataReachesTheRescuerThroughTheMeshAndTheServerAndRelayedCopiesCountOnce`: four simulated phones on the engine's real SQLite store and sync. A survivor's SOS goes A → B → G over the mesh; G uploads all records; receipts flow back; the rescuer reads it online with name and medical info; a rescuer phone meeting only B decrypts it offline; a re-upload by the rescuer leaves one SOS with `uploads` = 2.

### `MrbeanBackendApplicationTests` (1)
The Spring context starts with embedded MongoDB and test keys.

## On-phone and live checks (outside `mvn test`)

| Check | Where recorded |
|---|---|
| Live smoke with the real lab keys and the engine's `LabIngestSmoke` (probe SUCCESS, 3/3 receipts, wrong token AUTH_REJECTED) | `backend-plan.md` §8 checkpoints 5 and 9 |
| 7 instrumented tests on a Nothing Phone (3a) Lite, Android 16 | `mesh_engine/docs/checkpoints/phase-12-guide.md` |
| One-phone demo: 94 receipts, offline decrypt 91/91 | `mesh_engine/docs/evidence/phase-12-demo-summary.txt` |
| Two-phone offline hand-off then upload | **NOT RUN** |
