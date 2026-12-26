---
paths:
  - "src/test/**"
  - "src/gametest/**"
---

# Tests

- Follow `docs/TESTING.md`. JUnit proves logic; GameTests prove physical behavior.
- Register every new GameTest class in `src/gametest/resources/fabric.mod.json`, then run `python3 tools/verify_cloud_test_registration.py`.
- Never weaken, skip or delete a correct assertion to get a pass.
