# Phase 4 results

Gate: READY_FOR_USER_CHECK; actual BLE gate is pending two phones. User authorized continuing through Phase 5 before phone checks.

| ID | Setup | Expected | Observed | Status | Evidence |
|---|---|---|---|---|---|
| P4-A01 | JVM | Default-MTU/max-size frames; malformed/version/order/timeout bounds | Transport tests pass | PASS | docs/evidence/phase-04-unit-results |
| P4-A02 | JVM/RSA | Two-way challenge, replay/stale/tamper denial, deterministic identity/session | Matched | PASS | Same reports |
| P4-A03 | Android compile/lint | Real adapters compile; zero lint errors | Matched | PASS | docs/evidence/phase-04-build.txt |
| P4-U01 | Two phones/DEBUG | Confirmed offline encrypted transfer/commit | | NOT RUN | |
| P4-U02 | Two phones | Bluetooth off/on, duplicate-link recovery | | NOT RUN | |

No real-radio PASS is inferred from protocol fixtures or compilation. Detailed device inventory remains to be supplied.
