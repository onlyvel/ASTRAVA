# Minecraft Integration: What Works, What Does Not, and Why

Android package `dev.astrava.launcher`. Game package `com.mojang.minecraftpe`.

## Implemented

| Capability | How | Limit |
|---|---|---|
| Status: Installed, Not installed, Unsupported, Error | `PackageManager` package info, enabled flag and launch intent | There is deliberately no *Connected* state. Launching opens Minecraft as its own app, with no ASTRA code in it. |
| Version and instruction set of the installed game | `versionName`, native library directory name | No minimum-version rule exists, because nothing in ASTRA depends on a game version yet. |
| One-tap launch, with a fresh check first | `getLaunchIntentForPackage` | A successful start does not prove the game finished loading. |
| Get or re-enable the game | Google Play page, Android app info | The user completes the step. |
| Send one imported `.mcpack` to the game | `ACTION_VIEW` with a `FileProvider` URI and a temporary read grant | ASTRA cannot observe the import. Not yet verified against a real Minecraft install. |
| Save a copy of a pack | Storage Access Framework (`CreateDocument`) | The user opens the copy with Minecraft. |

## Stage 1 of an in-app host: the runtime test

**Test in-app runtime** on the Home screen starts `GameHostService` in a separate
`:gamehost` process. It reads the installed game's APK files, assets and classes,
loads its native libraries unchanged, and writes each step to a report. A library
that aborts the process takes down only `:gamehost`; the report then names the
step and Android's exit reason. For a native crash on Android 12 or later the
report adds the signal, abort message, backtrace and warnings from Android's own
crash record of that process (`TombstoneSummary`).

A first run on a real device (Infinix X6882, Android 14, game 1.26.71.1,
arm64) read the game and loaded its supporting libraries, including
`libpairipcore.so`, then aborted while loading `libminecraftpe.so`: "Pointer tag
... was truncated", raised from one of the library's static constructors. That is
Android's heap pointer tagging, not the game's protection. ASTRA now turns
tagging off with `android:allowNativeHeapPointerTagging="false"`. This applies to
the whole app (a small loss of memory hardening), and Android says the switch
will be removed in a future version. Whether the library then loads has not been
confirmed yet. If the game's protection refuses to run outside its own app, this
route ends there; ASTRA does not work around it.

It does **not** start the game, patch anything, or create game data. A passing
report means the libraries load, not that the game would run.

## Feasibility audit: an in-game client

Ordinary Android APIs give one app no way to draw modules into, read, or change
another app. A launch intent carries no configuration that Minecraft reads for
client features. The known ways around this all change where or how the game runs:

1. **Run the game's own libraries and classes inside the launcher process.**
   [Cubix](https://github.com/zeonnbyte/Cubix) and
   [LeviLauncher](https://github.com/LiteLDev/LeviLaunchroid) publish this
   approach. Both carry their own copies of the game's Java glue classes and
   require a licensed, installed Minecraft. The game then runs under ASTRA's
   sandbox, so its worlds, settings and sign-in live in ASTRA's storage, separate
   from the Minecraft app's. Some builds ship an integrity protection library
   (`libpairipcore.so`); Cubix loads it unmodified, and its notes describe
   crashes still being diagnosed.
2. **Patch and re-sign the Minecraft APK.** The result is a different app: it
   cannot update the Play install or reach that install's data.

[Flarial](https://flarial.xyz/docs/usage/) ships a closed-source Android client
that requires an owned copy of Minecraft. On a test device Android lists the
running game under Flarial's own name and icon, so the game appears to run inside
Flarial's app (approach 1). Its public pages do not document the mechanism.

**Conclusion.** An in-game ASTRA client is not implemented. Approach 1 is the
compatible route and stage 1 above is its first piece. Before stage 2 (starting
the game's activity in the host process):

- The runtime test has to pass on real devices with the real game.
- The product owner has to accept that a hosted game keeps separate data inside
  ASTRA, and that Microsoft sign-in may behave differently.
- ASTRA will not bypass or weaken license checks or integrity protection. If the
  game refuses to run when hosted, that route ends there.
- Mojang's and Microsoft's Java classes must not be copied into this repository
  without the right to do so.

## Design for a future client (nothing below is implemented)

- **Modules.** Reuse `ModuleDescriptor` and `PermissionDecision` from
  `core/module_system`: each module declares an id, version and permissions, and
  stays disabled until the user grants them. Only modules built and shipped with
  ASTRA, never downloaded native code.
- **Themes.** Data only (colours, opacity, layout anchors), validated against a
  schema. No scripts.
- **Configuration.** One versioned JSON document in the `settings` field of an
  ASTRA profile (`profile.update_settings`), for example
  `{"schema":1,"theme":"midnight","modules":{"fps":{"enabled":false}}}`.
- **Communication.** Meaningful only once a component runs in the game process.
  It would receive a read-only snapshot of that document at launch and report a
  version handshake back. No channel exists today, so there is no control for one.

The UI must not offer module, theme or overlay controls until the component that
obeys them exists.
