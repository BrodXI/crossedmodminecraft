# 64-Named canopy crowd: bounded actor20 physical diagnostic (2026-11-11)

## Exact source and limits

- Control: `98f52698249b4d50cf0a885f0fd6702ca7edd015` + first test-only `375edd4`, focused GitHub Actions `42968185855`: 1/1 required GameTest, 64/64 real crossings of the original **wide single** unsupported gap, no sampled fall.
- Strict narrowed acceptance: test-only commit `4a96acb431657c777b8f453b5bb52068efdc123e`, focused Actions `42968614747`, Java JUnit green and physical RED at tick 44 for actor20. That run stopped at the first lack-of-foot-support frame, so it did **not** record any subsequent fall, landing, or recovery.
- **One diagnostic replay**, on exact same 64 original Named spawn positions, three-wide middle canopy, two unsupported gaps, and moving Survival target: test-only `904ca5120996d906b5a2040f79bdd1771687737c` (parent exactly `4a96acb`), focused Actions `42969299257`. No production file or test-world geometry changed. Test-only Mixin recorded real `Crossed.pushAwayFrom` before/after velocity and `Crossed.move` input/actual displacement. The diagnostic delayed only the original GameTest's stop-on-first-mismatch until tick 85, preserved the failure, and never altered mob physics or AI.
- Downloaded diagnostic Minecraft `latest.log` SHA256 `76C0D0D743AFEE6F9751664225889D9D181922016EDA1AE6518A914BD68709C6`. Cloud JUnit and registration PASS; the expected required diagnostic GameTest RED remained, so the whole workflow reports failure. No full-suite qualification or deployment.

## Actor20: actual sampled movement on the diagnostic replay

Actor20's UUID in this run was `11c962ec-ff77-4186-9385-d57e6bd620ad`. The exact neighboring UUIDs and velocities are in the GitHub artifact. All coordinates below are relative to the identical GameTest fixture. Every listed tick from 39 through 45 showed grounded flag **true**, real block collision support **true**, no horizontal collision, and feet **Y=8.000**.

| Tick | Actor20 X | Actor20 Z | Observed step (X, Z) | Supported? |
| --- | ---: | ---: | --- | --- |
| 39 | 15.6932 | 8.7538 | (+0.16205, +0.01721) | yes |
| 40 | 15.8219 | 8.7490 | (+0.12870, -0.00481) | yes |
| 41 | 15.9694 | 8.7221 | (+0.14748, -0.02692) | yes |
| 42 | 16.1221 | 8.6762 | (+0.15275, -0.04583) | yes |
| 43 | 16.3131 | 8.6011 | (+0.19096, -0.07519) | yes |
| 44 | 16.4998 | 8.5666 | (+0.18673, -0.03444) | yes |
| 45 | 16.6857 | 8.5547 | (+0.18587, -0.01188) | yes |

There **were genuine Named-to-Named pushes**. At elapsed tick 40, the real `pushAwayFrom` invocation changed actor20 velocity by **(-0.038612, 0, +0.015030)**; at elapsed tick 43 another did **(-0.035784, 0, +0.016679)**. Positive Z is toward the exposed side of the narrow leaves. Actor20 was only **0.565** blocks from the nearest original Named at observer tick 43, with overlapping body boxes. These impulses demonstrably changed velocity, rather than merely being neighboring entities with no collisions.

The same tick 43 `Crossed.move(MovementType.SELF)` recorded **requested** displacement (+0.190961, -0.075188 in X/Z), and **actual** displacement matched to the displayed precision. Its request was toward the safer crown center (negative Z). There was no terrain collision clipping, no movement injection, and no terrain action in the goal summary. These observations distinguish native push impulses from the goal/locomotion path, but cannot by themselves establish that pushing caused the prior run's actor20 edge departure.

Actor20's follow-on physical behavior was clearly safe: at tick 70, its feet Y=9.166 and it was intentionally airborne above the **second gap**; at tick 75 Y=8.797, still descending in air; at tick 80 it was **grounded with real support** at (26.724, 8.000, 6.667), and at tick 85 remained grounded/supported at (26.826, 8.000, 6.702). Minimum feet Y through tick 85 was **8.000**. Actor20 in this replay did **not** fall off the canopy. Its recorded `actor20SupportedRecoveryTick=44` is only the first sampled supported tick at or after 44, **not** evidence it was previously unsupported.

## The distinct first support mismatch in the diagnostic replay

The **first diagnostic mismatch** was a different original actor, index **24**, at tick **43**. Its center was (12.290825, 8.000, 6.626386), `onGround=true`, diagnostic `hasFootSupport=false`, `embedded=false`. Its physical 0.6-wide box extended in X from **11.990825** to **12.590825** and therefore still overlapped the real last source-leaf block at X=11 by **0.009175 blocks**. The test helper's support volume insets the body by **0.010000 blocks**, removing that real but tiny overlap. Vanilla may still legitimately consider the contact supported. This discrepancy is a concrete candidate **GameTest support-predicate false positive** rather than evidence the mob fell. Actor24's later position or minimum elevation was not captured separately, so its actual recovery/fall is **unresolved**.

In the original narrower RED, actor20 at tick44 was instead at (16.778270, 8.000, 9.318801): its Z collision-box minimum was about **9.018801**, entirely beyond the last middle leaf's Z=9 edge, while `onGround` remained true. This proves lack of instantaneous leaf support at that particular frame; it **does not establish a falling trajectory** because the original test threw immediately. The diagnostic replay did not reproduce actor20's position.

## Engineering assessment

The test exposes intermittent contact-support edge conditions in a crowded constrained canopy but does not yet prove a dangerous fall or name a safe production owner. Distinguish one tick of near-edge contact or stale `onGround` from sustained unsupported descent or failure to regain real support; keep the original 4a96acb failing fixture intact as evidence. A later acceptance revision, if authorized, should require an observed physical trajectory and hard landing/fall outcome before promoting a production safety defect. No physics or collision change is justified from the current receipts alone.
