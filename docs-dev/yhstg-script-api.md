# YH STG Script API

`YHStg` is registered as a KubeJS global. `YHStgApi` exposes the equivalent
typed Java API. Additive API changes must be kept in sync between both classes.

## Spell casting (0.22.0)

- `YHStg.getBomb(player)` returns the current display-unit Bomb resource.
- `YHStg.castSpell(player)` casts the first available spell card in this order:
  offhand, main hand, normal inventory, then Curios slots.
- `YHStg.castSpell(player, stack)` casts a specific `ItemStack`, including a
  stack obtained from a Curios slot or another scripted inventory.
- `YHStg.tryManualBomb(player)` performs the complete manual Bomb action: select
  and cast a card, erase active hostile session danmaku, and fire the public
  manual Bomb event.

All cast methods return `false` when the card is missing, disabled, still on
cooldown, rejected, or cannot be paid for. They use normal server-side spell
validation, payment, cooldown, single-use consumption, and KubeJS cast hooks.
Scripts must not inspect or deduct Bomb separately; the configured/replaced
spell payment provider owns the affordability check and deduction.

As of 0.36.2, the default combat mode is `auto`: non-player hits use novice
automatic Bomb, while player-sourced hits use classic Life loss. Explicit
`novice` and `classic` selections apply to both PvE and PvP. Manual Bomb APIs
work in every mode. Mode selection is independent of the classic client
movement controls.

Operators can select a player's mode with `/yhstg mode <player> <mode>`:

```text
/yhstg mode @s auto
/yhstg mode @s novice
/yhstg mode @s classic
```

`YHStg.setMode(player, "auto" | "novice" | "classic")` exposes the same selection
to scripts; `YHStgApi.setMode(player, StgCombatMode.AUTO)` is the typed Java
equivalent. `YHStg.getMode(player)` returns the selected mode, without changing
it on PvP entry or exit. Saved novice/classic selections remain explicit
overrides; select `auto` to use the new context-sensitive behavior.

Hit and opponent-exit cleanup erases an attacker's current non-spell output
without disabling its sustained firing loop or source-card possession check.
Ordinary spell-card interruption, the hit player's own firing cancellation,
manual stop, source loss and permission revocation retain their existing rules.

PvP requires mutual consent. Players who have both explicitly enabled combat
(default Shift+F) retain immediate combat. Otherwise, aiming a ready spell or
non-spell card at a player and right-clicking only sends an invitation; it does
not cast, pay, or apply cooldown. The recipient accepts by aiming a ready card
back and right-clicking, or by pressing the combat shortcut. Acceptance enables
combat for both players; use the card again to attack. Both need a usable spell
or non-spell card in their carried inventory. Pending invitations outline the opponent
only for the two participants and expire on distance, timeout, dimension change,
death, logout, or loss of eligibility. Distance and timeout are configured by
`pvpDuelInviteRange` (64 blocks) and `pvpDuelInviteTicks` (600 ticks).
Automatic Bomb and script casts never invite or accept another player, and
unconfirmed player danmaku cannot cause Life or HP damage to that player.

Right-clicking a highlighted non-player living target with a ready card also
marks it as a temporary damage target for that caster. This enables passive
creatures without enrolling them in STG Life sessions or making them hostile to
other players. Marks are not saved; combat exit, defeat, logout and dimension
change clear them, and invalid or unloaded targets are removed. Allied entities
remain protected.

```js
if (YHStg.castSpell(player)) {
  // The card was found, validated, paid for, and released.
}
```

Certification no-Bomb/no-other-spell rules and Beaten/active-spell restrictions
remain authoritative for script-triggered casts.

## Spell-card completion events (0.22.1)

The server posts `dev.xkmc.youkaishomecoming.compat.stg.event.SpellCardEvent`
on the Forge event bus when a boss `set_spell_health` segment is broken or
times out immediately before its embedded transition action runs. The event is
informational and does not cancel the transition.

Available fields:

- `getOutcome()` is `Outcome.BROKEN` or `Outcome.TIMEOUT`; `isBroken()` and
  `isTimeout()` are convenience checks.
- `getCaster()` is the spell host; `getOpponent()` is the damage attacker when
  available, otherwise the current host target (nullable).
- `getSpellId()` and `getPhaseId()` identify the segment that ended.
- `getBattleDurationTicks()` is the elapsed duration of that segment.
- `getActiveDanmakuCount()` is the number of active danmaku owned by the host
  at the event point.

Listeners should treat the entity references as server-side objects and avoid
using this event to infer client rendering state.

## Classic control client hook (0.28.5)

The classic planar-control toggle is server-authoritative but projected to the
local client. Client scripts can read the accepted state through
`YHStgClient.isClassicControlEnabled()` or `YHStgClient.getControlMode()`.
`getControlMode()` returns `"classic"` or `"modern"`; this is separate from
the server-side auto/novice/classic Bomb setting exposed by `YHStg.getMode(player)`.

`YHStgEvents.classicControlChanged` fires in `kubejs/client_scripts` only when
the accepted client state actually changes. It also fires with modern mode when
classic controls are cleared by combat exit or disconnect.

```js
YHStgEvents.classicControlChanged(event => {
  if (event.classic) {
    // Ask the installed camera mod to enter its third-person top-down preset.
  } else {
    // Restore the desired modern-mode camera, such as first person.
  }
})
```

The event exposes `classic`, `modern`, `mode`, `previousMode`, and
`wasClassic()`. A client script reloaded while combat is already active should
use `YHStgClient.getControlMode()` to obtain the initial state.

Client-side Java integrations may instead listen for
`dev.xkmc.youkaishomecoming.compat.stg.event.ClassicControlModeEvent` on the
Forge event bus. Camera ownership and restoration remain with the camera mod or
script; YH only publishes the accepted control-mode transition.

### Explicit classic spell aim target (0.36.4)

Client scripts can forward a living entity selected by their lock-on system:

```js
const YHClassicAim = Java.loadClass('dev.xkmc.youkaishomecoming.compat.stg.YHStgClient')
YHClassicAim.setSpellAimTarget(lockedLivingEntity)
// Release on Z up, unlock, camera exit, menu/focus/death gates or logout:
YHClassicAim.setSpellAimTarget(null)
```

`setSpellAimTarget(@Nullable LivingEntity)` returns whether a request was queued,
not whether the server accepted it. Send on target changes rather than every
render frame. A disconnected client returns false; null may be sent after the
classic toggle is cleared. Re-send after replacing the local player/world.

The server accepts a target only for an alive, non-spectator player in an active
danmaku session with classic controls enabled. It uses the existing player-spell
eligibility rules, requires the same level and at most `SPELL_TARGET_RANGE`
(currently 64 blocks), and excludes self, spectators, unpickable entities and
allies in either direction. Player targets still require existing PvP consent.
The API does not add arbitrary entities to selected damage targets or bypass
spell permissions. Invalid requests clear the old focus. Stored focus is
transient and revalidated on access/tick; mode exit, reset and disconnect clear it.

An accepted focus takes priority in spell target resolution, aim-point helpers,
dynamic player/entity proxy target getters, and the built-in item-spell runtime.
Running spells can therefore observe a changed lock without being restarted.
Releasing focus restores each runtime's existing targeting fallback. Only
target-relative patterns consume it: fixed-direction patterns keep their authored
directions, and already emitted projectiles keep their own movement behavior.

The pack's `yh_classic_lockon_aim.js` forwards its current LockOn entity while
physical Z and its owned classic camera are active, deduplicates requests across
script reloads, and sends null on release. A missing API leaves client LockOn
usable with one warning. The new C2S packet is appended after existing packet
registrations so older packet IDs are unchanged; both sides need the same 0.36.4
build. The released pack artifact promotes the validated scoped lock-on hotfix;
unrelated pending workspace changes are not included.

Focused headless regression: `./gradlew.bat runClassicSpellAimTargetTest`. This
does not launch Minecraft or verify live packet delivery/rendering.
