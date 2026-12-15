# eink-morning

Personal morning dashboard for an Onyx Boox Poke 3 (6" e-ink, Android 10, 1072x1448).
A Mac job renders one grayscale PNG each morning and publishes it to GitHub Pages.
A small Android app on the Poke 3 downloads it and makes it the sleep-screen image.

Read `.ai/requirements.md`, `.ai/context/architecture.md` and `.ai/context/environment.md`
before changing anything.

## Layout

- `generator/` : Python job on the Mac (collect weather + RSS, summarize with Claude Code headless, render PNG)
- `launchd/` : publish script, LaunchAgent plist template, install/uninstall scripts
- `android/` : Kotlin app for the Poke 3 (download PNG, swap sleep-screen file, wake and re-lock)
- `.ai/` : shared planning state (requirements, plan, tasks, handoffs, reviews)

## Rules

- Personal project. Keep it small and direct. No speculative abstraction, no plugin systems.
- Never write secrets, account names, emails or tokens into the repo, logs or images.
  Refer to configuration by environment variable name only.
- The rendered image and everything on the `gh-pages` branch are public. Put nothing personal in them.
- Python: 3.12, stdlib plus Pillow only. Tests use stdlib `unittest`.
- Android: Kotlin, Gradle wrapper inside `android/`. No new third-party libraries beyond AndroidX/Compose/coroutines without a stated reason.
- Korean UI and image text. Do not use the em dash character in any text, comment or doc.
- Do not commit or push. Claude handles git.

## Definition of done

- The task's acceptance criteria are met and its required checks were actually run.
- A handoff is written to `.ai/handoffs/TNNN-handoff.md` from `.ai/templates/handoff.md`.
