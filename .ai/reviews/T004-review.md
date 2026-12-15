# T004 Review

Verdict: accepted

- Codex hit its weekly usage limit right after implementing, before writing the handoff. No T004 handoff exists;
  this review is the record. Claude ran `assembleDebug testDebugUnitTest lintDebug` (all pass) and read
  DashboardActivity, ViewerPolicy and the RefreshService lock change.
- Device test 2026-12-15 on USB power: viewer is the launcher, full screen, FLAG_KEEP_SCREEN_ON set while plugged,
  device stayed Awake. The 18:27 alarm downloaded the new image and the open viewer redrew it with no touch.
  FileObserver reload confirmed with a manual rename (about 3 s).
- Open question: at 18:26:44 MainActivity opened on its own over the viewer (START from the app's uid, so the
  long-press path). Likely a stray or human touch; watch for it.
