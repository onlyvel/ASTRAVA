# Minecraft Integration: What Works, What Does Not, and Why

Android package `dev.astrava.launcher`. Game package `com.mojang.minecraftpe`.

## Implemented

| Capability | How | Limit |
|---|---|---|
| Status: Connected, Not installed, Unsupported, Error | `PackageManager` package info, enabled flag and launch intent | *Connected* means Android can launch the game. No ASTRA code runs inside it. |
| Version and instruction set of the installed game | `versionName`, native library directory name | No minimum-version rule exists, because nothing in ASTRA depends on a game version yet. |
| One-tap launch, with a fresh check first | `getLaunchIntentForPackage` | A successful start does not prove the game finished loading. |
| Get or re-enable the game | Google Play page, Android app info | The user completes the step. |
| Send one imported `.mcpack` to the game | `ACTION_VIEW` with a `FileProvider` URI and a temporary read grant | ASTRA cannot observe the import. Not yet verified against a real Minecraft install. |
| Save a copy of a pack | Storage Access Framework (`CreateDocument`) | The user opens the copy with Minecraft. |

## Feasibility audit: an in-game client

Ordinary Android APIs give one app no way to draw modules into, read, or change
another app. A launch intent carries no configuration that Minecraft reads for
client features. The known ways around this all change where or how the game runs:

1. **Run the game's own libraries and classes inside the launcher process.**
   [Cubix](https://github.com/zeonnbyte/Cubix) and
   [LeviLaunchroid](https://github.com/LiteLDev/LeviLaunchroid) publish this
   approach. It is large native and JNI work tied to particular game versions.
   The game then runs under ASTRA's sandbox, so its worlds, settings and sign-in
   live in ASTRA's storage. Cubix also notes that Minecraft ships an integrity
   protection library.
2. **Patch and re-sign the Minecraft APK.** The result is a different app: it
   cannot update the Play install or reach that install's data.

[Flarial](https://flarial.xyz/docs/usage/) ships an Android client that requires
an owned copy of Minecraft and is started from Flarial, with an in-game menu. Its
public pages do not document the loading mechanism. Its
[migration notes](https://flarial.xyz/faq/) move worlds and packs between Flarial's
own two builds, which suggests game data lives with Flarial's app. That is an
inference, not a documented fact.

**Conclusion.** An in-game ASTRA client is not implemented and is not reachable
with the current architecture. Option 1 conflicts with the agreed rule that
ASTRA and Minecraft keep separate storage (see `DATA-OWNERSHIP.md`); option 2
additionally modifies Minecraft. Either needs an explicit product decision, a
licensing and integrity review, and testing on real devices before any code.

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
