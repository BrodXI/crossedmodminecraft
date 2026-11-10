# Named Crew Crossed pursuit: final safety and release assessment (2026-11-08)

## Decision: preserve approved R4c; no experimental production promotion

This is an explicit **NO-RELEASE** determination for the frozen experimental
upper-bridge candidate, **not** a declaration that its original goal of very
difficult-to-escape natural pursuit has been proven. It would be incorrect to
equate a fully green controlled test matrix with meaningful natural pursuit
superiority or acceptable 64-Named server throughput.

### Frozen production and test provenance

- Approved production Prism `crossed` has exactly one Crossed mod JAR,
  SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`.
- The separate manual `crossed-upperbridge-playtest-20261108` Prism instance
  retains its separate remapped experimental JAR,
  SHA256 `C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D`.
- Exact approved R4c reference Goal source:
  `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`.
  Frozen experimental Goal source:
  `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7`.
  The extensively dirty main-tree Goal remains unchanged,
  `E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119`.
- The fully integrated **experimental-source test matrix** is
  **438/438 real Minecraft required GameTests** plus **623/623 complete JUnit**
  (61 suites), **31/31 genuinely new independently registered physical safety
  cases**, the preserved **30/30 original autonomous pursuit scenes**, and
  **693/693 independently audited ordered trajectory observations**. One
  bounded `CLIFF_SWITCHBACK` tick-40 support sampling warning is retained.
  These are *not* claimed as a fresh 438-case run on installed R4c.
- Exact complete evidence:
  `build/pursuit31-observed-aba-final-438-manifest.json`, SHA256
  `12D7301FDEB7A0AE532C7EDFA35F70F75D1138811C1C0A496FAD9D28784A9C2B`.
  Novel safety audit SHA256
  `FBFBCAC7A7B4FC75D924D4C037BE48BA39BE8ED5AA58CF17DDE786E2CA4A458D`;
  trajectory audit SHA256
  `48EDACE527A971F642065967DDB5FA2DB3EF088C90BAA8C5D4EC31DA824EB857`.

### Natural-world causal and comparative evidence

| Required terrain | Verified comparable runs | Does experimental mechanism actually activate? |
|---|---|---|
| Dark forest `-90855147`, real 50-second moving runner | Valid A3: exact R4c near-six **14/243**, upper candidate **24/243**. Candidate A1/A2 varied drastically (**163/243** and **0/239**). | **No**, all three valid frozen-upper dark A1/A2/A3 trials logged zero `UPPER_SAFE_COMPLETE_STEP`. |
| Mountain forest `424242`, real 50-second elevated runner | Exact R4c **210/245**, frozen upper **216/242** near-six in valid A2 trials. | **No**, zero upper-route events. |
| Birch canopy gap `7451921`, real 45-second runner with strict V4 `-ChallengeGap` | Exact R4c **286/397** versus frozen upper **282/400**. Both independently verified **seven authentic unsupported-air crossings**, with byte-identical V4 harness. | **No**, zero upper-route events. |

The small natural A3/mountain differences **do not demonstrate causation**, since
the experimental branch never activated. The valid birch comparison favored
approved R4c. Invalid earlier birch V2/V3 and interrupted/stationary runners
were excluded, never converted into successful performance comparisons.

The frozen upper candidate's real dark A2 first incorrect *pursuit* decision
was at tick **598**: after actual `PLACE_STEP` continuation,
physical powered takeoff at 592, and supported Y66 landing at 596, the Goal
adopted a first-descending, non-reaching vanilla partial (terminal Y66, not
Y67). It physically descended starting at tick 604 and landed at Y65 at 608.
World-backed offline read-only geometric reinspection of the saved world showed
**zero** solid support cells among the eight immediate +1Y neighbors and
**zero** within radius two of the early Y66 stands; at the later Y66 stand,
some blocks existed at larger radii, but **none** was a clear, target-closer
supported upward route. Independent diagnostic terrain-plan scouting instead
selected construction sources **below** the gained stand. The frozen
upper-bridge mechanism therefore has no qualified upward route to execute in
the observed problematic dark scene. This does not authorize an invented
support, a forged `FAILED` path, a broad downhill-route veto, or a permission
bypass. Recheck artifact:
`build/pursuit31-dark-support-recheck-20261108.txt`.

### Fresh 64-Named stress with actual global-budget instrumentation

An **isolated, non-installed exact-R4c-derived diagnostic fork** was compiled:
`build/pursuit31-budget-diag-exact-r4c-20261108`, Goal SHA256
`305B6876D4213625ED6A58CF155B5961FA9AD2F09AE3C52457DD28C43624A9D8`.
The only Goal edits were read-only aggregated diagnostic logs at the actual
existing `tryAcquirePlannerSlot` and shared `TraversalProbeBudget.acquire`
call sites. Planner/probe policy, caps, path outcomes, movement and permission
semantics were left unchanged. This diagnostic is **not a release candidate**
and is not an exact byte-identical throughput A/B source.

After correcting two *diagnostic-clone fixture setup* issues in preserved
separate attempts (initial missing accepted local `eula.txt`, followed by
missing local Carpet and companion test mod), the third run passed the
preexisting fixed elevated-cliff physical acceptance:

- **64 actual Named** alive and at safe Y, with **60/64 OnGround** in the final
  physical snapshot; moving Survival fake-player displacement **49.332 blocks**.
- **181 actual game ticks** and **5.984 observed TPS**, average MSPT
  **162.0 ms**, P95 **359.9 ms**, P99 **468.3 ms**. This is significantly
  below the 20 TPS release target.
- Across **eight contiguous complete 20-tick windows (160 actual ticks)
  entirely within the measured 64-chase trace**, exact global planner slot
  outcomes were **395 admitted / 451 requested**, with **56 genuine
  planner-hard-cap denials** (12.42% of planner requests). The cap is
  four admissions per shared server tick.
- The actual probe-budget acquisition site reported **2,389 admissions /
  3,394 requests**, **1,005 rejections** (29.61%) and **2,411 probe units**
  admitted across the same 160 ticks. The capacity is 32 units per shared
  tick. **Probe acquisition rejection is not synonymous with exceeding
  capacity**: FIFO reservations, retry windows and duplicate per-tick
  acquisition can also return false.
- Mean admitted planner work was **2.469 of at most 4 slots/tick** and probe
  units **15.069 of at most 32 units/tick** across the sampled windows.
  There is provable burst contention, but the global caps are **not
  saturated on average**. Simply raising them is not a justified
  lag fix, and logging of debug actions cannot be substituted for these
  actual admissions.
- Reproducible independent audit:
  `build/pursuit31-actual-budget-64-audit-20261108.ps1`,
  `build/pursuit31-actual-budget-64-audit-20261108.json`,
  SHA256 `9D492D37FB94B6EB8821CCFD0AE7789520FCBA8F4DF1AEFAC97082613AD2D474`.
  Both unsuccessful harness attempts and their logs were preserved. The
  isolated `run/server.properties` was restored byte-exact to
  `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`.

Earlier completed genuine 64-Named reversed-order R4c/experimental stress
pairs are preserved in `build/pursuit31-cliffclear-fixed64-audit.json`; both
sources were severely slow with large noisy order effects. This single new
diagnostic does **not** imply a statistically replicated performance
improvement, nor does it identify the fraction of MSPT attributable to Goal
code versus collision, terrain scanning or other AI.

The diagnostic Goal `compileJava` passed. An optional diagnostic-clone
fresh `test` run did **not** compile because the cloned existing
`CrossedPostStepUpperRouteChoiceTest` references
`isRecentLowerFirstPartialAfterBuiltStep`, a method introduced only in a
different upper-route experimental source, not in exact R4c. Do not falsely
record this as `623/623` on the diagnostic clone and do not change the
R4c production API merely to satisfy an incompatible upper-only unit test.
The independently completed **623/623** receipt above is from the verified
frozen-upper physical-safety test source.

### Closure and future promotion criteria

The user-authorized manual upper-bridge test instance remains available and
separate. The original production `crossed`, its worlds/backups and the
unrelated dedicated server on port `25565` must not be modified to make a
benchmark look better. Do not install the diagnostic instrumentation, do not
replace the approved R4c, and do not merge the frozen upper code into the
extensively dirty main tree.

If a **future, physically demonstrated** opportunity for a safe supported
upward continuation can be found, prototype an exact-R4c-derived owner-level
fix in a fresh isolated clone. Demand real RED-to-GREEN, fresh same-tick
`FAILED` evidence for any mutation, exact lease/task/player/permission
negatives, complete-safe vanilla/V3/parkour priority, full JUnit and real
Minecraft suite, and replicated valid dark/mountain/birch natural
comparisons. Separately profile the 64-Named server thread and use targeted
measurements before adjusting global budgets. Release only after materially
better pursuit **and** acceptable 64-Named tail latency are objectively
demonstrated. No such new source has yet qualified.
