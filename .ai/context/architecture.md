# Architecture (current)

Nothing is implemented yet. This describes the agreed target so tasks stay consistent;
update each part to "exists" as tasks are accepted.

```
Mac, launchd 06:40 KST
  launchd/run-daily.sh
    -> generator: collect (Open-Meteo + RSS) -> summarize (claude -p, JSON) -> render PNG
       writes generator/out/dashboard.png + generator/out/meta.json
    -> launchd/publish.sh: force-push out/ as a single orphan commit to gh-pages
Public URL: https://jb-oh.github.io/eink-morning/dashboard.png and /meta.json

Poke 3, app app.einkmorning, AlarmManager 07:00 local
  wake screen -> wait for network -> GET meta.json + dashboard.png
  -> validate -> write .tmp in the same folder -> rename over dashboard.png
  -> DevicePolicyManager.lockNow() so Onyx redraws the sleep screen
  -> schedule next run (retry same morning on failure or stale image)
```

## Boundaries

- The generator owns all content decisions and layout. The app only moves bytes and toggles sleep.
- The contract between them is the two public files. `meta.json` shape:
  `{"generated_at": "<ISO 8601 with +09:00>", "date": "YYYY-MM-DD", "status": "ok" | "degraded", "version": 1}`
  `degraded` means news summarization failed and raw headlines were used.
- The app never parses the PNG content beyond validating it decodes.
