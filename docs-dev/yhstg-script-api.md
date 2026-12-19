# YH STG Script API

`YHStg` is registered as a KubeJS global. `YHStgApi` exposes the equivalent
typed Java API. Additive API changes must be kept in sync between both classes.

## Client danmaku presentation events (0.38.0 amend)

`YHDanmakuEvents` and `YHDanmakuClient` are client-script-only.
`YHDanmakuClient.getApiVersion()` returns **2**. A
`projectileSpawned` event exposes `event.projectile` as an immutable snapshot;
call `event.track()` to opt into `projectileUpdated` events once per client tick
and a final `projectileRemoved` event. Untracked projectiles produce no update or
remove events. The removed event exposes `event.kill`; YH does not infer a more
specific removal cause. `projectilesReset` fires on world replacement/unload and
when `YHDanmakuClient.clearTracking()` is called. Reset reasons are
`world_change`, `world_unload`, `disconnect` and `script`.

Snapshots expose `id`, `age`, `entityType`, current and previous coordinates,
velocity components, `pitch`, `yaw`, `itemId`, `sourceSpellId`, `text`,
`beamLength`, `itemStack`, `hasItemStack`, `scale` and `tint`. `itemId` and
`sourceSpellId` are empty strings when unavailable. `sourceSpellId` identifies
the data-driven spell definition, including projectiles fired by its callbacks.
Native Java spells and directly fired items can use `itemId` or `entityType` instead.
`text` is empty for non-text projectiles and `beamLength` is zero for non-lasers.
The item stack is copied when the snapshot is made and when read. Scripts can recover
from reload by clearing their visual state, enumerating
`YHDanmakuClient.getProjectiles()`, creating effects for those snapshots and
calling `YHDanmakuClient.track(snapshot.id)`. `track(id)` returns false if that
projectile is no longer active; `untrack(id)` stops further events for it.
`itemStack` is populated on spawn and explicit enumeration snapshots; per-tick
and removal snapshots omit it to avoid copying stacks every tick.
Tracking is shared across client scripts; use one central VFX script as the
owner so one listener does not untrack another listener's projectile.

Ordinary world entities (`ItemDanmakuEntity`, `ItemLaserEntity` and
`TextDanmakuEntity`) use `worldProjectileAdded` and `worldProjectileRemoved`.
Both expose `event.entity` and `event.projectile`. The added event runs on the
client thread after Forge has applied the spawn data. The removed event reports
leaving the client world. It cannot distinguish a hit from tracking loss.
`YHDanmakuClient.snapshotWorldProjectile(entity)` returns a fresh visual snapshot
for a supported entity in the active client level, or null. The per-tick method
and the removed event omit the item stack copy. `itemId` remains available.
`YHDanmakuClient.getWorldProjectiles()` enumerates supported entities for a
one-time bootstrap. Use it when entering a level or restoring client effects.
`getResourceGeneration()` increases when Minecraft applies client resources.
Scripts can use it to drop cached assets and rebuild active visuals once.

```js
YHDanmakuEvents.projectileSpawned(event => {
  const projectile = event.projectile
  createPhotonEffect(projectile.id, projectile.itemStack, projectile.x, projectile.y, projectile.z)
  event.track()
})

YHDanmakuEvents.projectileUpdated(event => updatePhotonEffect(event.projectile))
YHDanmakuEvents.projectileRemoved(event => fadePhotonEffect(event.projectile.id, event.kill))
YHDanmakuEvents.projectilesReset(() => clearPhotonEffects())
YHDanmakuEvents.worldProjectileAdded(event => trackEntity(event.entity, event.projectile))
YHDanmakuEvents.worldProjectileRemoved(event => fadeEntity(event.entity, event.projectile))

// After registering the reset listener, rebuild tracking after script reload.
YHDanmakuClient.clearTracking()
for (const projectile of YHDanmakuClient.getProjectiles()) {
  createPhotonEffect(projectile.id, projectile.itemStack, projectile.x, projectile.y, projectile.z)
  YHDanmakuClient.track(projectile.id)
}
```

The spawn event runs on the client thread when its network spawn packet is
applied. Update and invalid-removal events run after the cache finishes ticking;
explicit erase and reset events run when their corresponding packet or lifecycle
action is applied on the client thread. `clearTracking()` clears tracked IDs
before firing the reset event, so script-owned effects should be cleared there
before rebuilding state after a script reload. The interface has no Photon
dependency and does not alter projectile simulation or rendering. The shared
network protocol is **6** because spell provenance travels with the spawn data.
Use the same build on both sides of multiplayer.

## Native flight routes (0.38.0)

`YHFlight` / `YHFlightApi` now report API version **2**. Version 1 NPC method
signatures and route JSON remain valid; server-thread `ServerPlayer` actors are
additionally accepted by `activate(entity, owner, json)`, `deactivate(entity, owner)`
and `getStatusJson(entity)`. Owner isolation and ordered waypoint receipts apply to
both actor types. This is an additive actor extension, not an implicit activation
from tags or persisted data.

Player routes use the shared curve/follower, server-confirmed receipts and a native
client travel motor; they never require a hidden Mob, mount or external script.
Only server Java/API callers can activate them. The initial route release used protocol 5. The danmaku amendment above uses protocol 6. Spell movement preempts the route; manual,
classic, floating and auto-dodge movement yield while the route owns travel.
NPCs and players share bounded local trajectory repair, corridor centering and
smooth detour guidance. NPC fallback retains FlyingPathNavigation/FlyNodeEvaluator;
players use vanilla PathFinder with player-body node evaluation. Chunk tickets
remain NPC-only, and unloaded/non-ticking chunks stop both actors. Status JSON adds
`avoidance_active`, `avoidance_curve`, `avoidance_path_status` and
`avoidance_search_budget` for players, matching NPCs. Active `movement_status` and
`route_status` may be `PLANNING_ROUTE` while deferred work/braking completes, or
`AVOIDING_TERRAIN` while following a detour; these are nonterminal states. API v2,
request JSON and method signatures are unchanged by this amendment. See [route and presentation contract](../docs/0.38.0-player-routes-and-presentation.md)
for configuration, lifecycle, supported fields and validation boundaries.

## Spell casting (0.22.0)

- `YHStg.getBomb(player)` returns the current display-unit Bomb resource.
- `YHStg.getPointsRaw(player)` returns progress within the current 100-point
  graze cycle. The built-in `youkaishomecoming:points` provider charges and
  refunds these units. A 10-point payment reduces `YHStg.getPoints(player)`
  by 0.10. The public display scale and saved balance are unchanged.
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

## Server combat facts

The Forge event bus publishes these notifications under
`dev.xkmc.youkaishomecoming.compat.stg.event.StgCombatEvent`. `getEntity()` returns
the player. `getOpponentIds()` and `getOpponents()` expose the opponent snapshot.

- `SessionStart` fires when YH adds the opponent to the player's active sessions.
  `getOpponent()` returns the Youkai. `getCause()` distinguishes `SPELL_TARGET`,
  `NON_SPELL_TARGET`, `PLAYER_DANMAKU`, `YOUKAI_DANMAKU` and `UNSPECIFIED`.
  `SPELL_TARGET` can precede payment and identifies the reason for session entry.
- `SpellDeclared` fires after the card activates successfully with the Youkai
  as a target in an active session, before projectile ticking. It works for
  ordinary and scripted casts and exposes `getOpponent()` and `getSpellName()`.
- `Beaten` fires after the player or Youkai newly enters the beaten state during
  STG settlement. `getDefeated()` identifies the participant and
  `getFinalSource()` gives the final attacker when available. Opponent snapshots
  are captured before settlement clears targets. An ordinary session exit or
  spell segment break has no `Beaten` notification.

Existing `Victory` and `Defeat` listeners retain their dispatch points. A
consumer that needs confirmed beaten state should subscribe to `Beaten`.
CreatureChat's `cchat_yh_combat_perception.js` consumes these three facts using
its optional Forge event bridge.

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

## Youkai bed assignments

`YHSleep` is available to server-side KubeJS scripts. Java integrations can use
`dev.xkmc.youkaishomecoming.compat.kubejs.YHSleepApi` on the server thread.

| Method | Result |
|---|---|
| `isYoukai(entity)` | True when the entity is a loaded Youkai and the call is on the server thread. |
| `sleepNow(entity)` | Starts temporary script-controlled sleep without a bed. It chooses the nearest collision-free standable position within 8 blocks, or sleeps at the current position if no nearby floor is available and the sleeping bounds are clear. |
| `wakeNow(entity)` | Wakes only a sleep started by `sleepNow`. Returns false for natural bed/furniture sleep. |
| `isScriptSleeping(entity)` | True while temporary API-controlled sleep is active. |
| `isSleeping(entity)` | Returns the character's current vanilla sleeping state. |
| `bindBed(entity, x, y, z, daytime)` | Assigns either half of a loaded vanilla bed or the nearest sleep slot on supported furniture in the character's dimension. Returns false for an invalid bed. |
| `bindBed(entity, x, y, z, daytime, slot)` | Selects a 1-based furniture sleep slot in the order its sleep markers are defined. Use `0` for automatic selection. |
| `clearBed(entity)` | Removes the assignment and wakes the character. Returns false if there was no assignment. |
| `getBed(entity)` | NBT snapshot with `dimension`, `x`, `y`, `z`, and `daytime`, plus `slot` for furniture, or an empty tag. Furniture coordinates identify the base block. |

```js
YHSleep.bindBed(remilia, 14, 64, 20, true)
YHSleep.sleepNow(remilia)
```

Operators can also use `/yhdev sleep set <target> <x> <y> <z> [day|night] [slot <number>]`,
`/yhdev sleep get <target>`, and `/yhdev sleep clear <target>`. The command
defaults to `night`. In dimensions with skylight, daytime is 0–11999 on the
world's day clock and nighttime is 12000–23999. Assignments are saved with the
entity. Characters walk to a reachable, unoccupied bed during their rest
period. Damage, combat, movement orders, and bed loss interrupt sleep.

With Immersive Furniture 0.4.1 installed, a placed furniture block with a
`SLEEPING` marker can be assigned from any of its blocks. Each slot is checked
individually. A player using the same slot takes priority over a sleeping Youkai.

## Classic control client hook (0.28.5)

### Spell target highlighting (0.38.0 amend, 2026-11-18)

The client-only `YHStgClient` Java class and its existing KubeJS client binding
now expose `isTargetHighlightEnabled()` and `setTargetHighlightEnabled(boolean)`.
This additive presentation API has identical signatures in Java and client
scripts; it is not a server API or an authorization to attack.

The CLIENT configuration `spellTargetHighlightEnabled` defaults to true.
The aimed-target outline requires danmaku combat, a cast-ready card in either
hand, and local spell attack readiness. Readiness uses synced permission,
defeated state, ordinary spell cooldown, broken-card and resource projections.
Non-spell held-fire follows its existing cooldown-free entry. Costs overridden
by server scripts and final spell validation remain server-authoritative.

`setTargetHighlightEnabled(false)` immediately suppresses the YH aimed-target
outline for this connection. `true` releases that suppression; it cannot override
a disabled client configuration. `isTargetHighlightEnabled()` returns the
combined switches, not whether a target is currently present or a cast will
succeed. Scripts should call on transitions. Suppression resets on disconnect;
dimension unload clears only the highlighted entity. This does not modify
configuration files, server focus, target selection, PvP consent, vanilla glow,
another mod's outlines or the existing duel-invitation outline.

```js
// kubejs/client_scripts: hide YH's spell aim outline while another lock-on UI owns it.
YHStgClient.setTargetHighlightEnabled(false)
// Release when that UI closes:
YHStgClient.setTargetHighlightEnabled(true)
```

The aimed living target still includes neutral mobs and potential PvP invitees;
allies in either direction, owned/allied Shooters, internal spell proxies and
invalid/out-of-range entities are excluded. Highlighting never selects a damage
target or grants PvP consent. YH cards no longer implement the internal L2Library
`IGlowingTarget` adapter: client aim is read separately so a display toggle cannot
clear shared target state belonging to another item/mod. The server's held-card
focus updates and cast target resolution are unchanged. Network protocol stays 5.

Focused validation: `runSpellTargetHighlightTest`; live outline appearance and
Curios-equipped gameplay still need in-game verification.

### Classic control state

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

Since 0.37.1, aiming a cast-ready card held in the main hand at an eligible
highlighted enemy also updates transient focus while spell/non-spell output is
running. Explicit classic focus keeps priority; releasing it restores held-card
focus when present, followed by the runtime's original fallback. Held-card focus
retains the last target when looking away and clears when output stops or the
target becomes invalid. Existing player-owned shooters also read this focus.

The pack's `yh_classic_lockon_aim.js` forwards its current LockOn entity while
physical Z and its owned classic camera are active, deduplicates requests across
script reloads, and sends null on release. A missing API leaves client LockOn
usable with one warning. The new C2S packet is appended after existing packet
registrations so older packet IDs are unchanged; both sides need the same 0.36.4
build. The released pack artifact promotes the validated scoped lock-on hotfix;
unrelated pending workspace changes are not included.

Focused headless regression: `./gradlew.bat runClassicSpellAimTargetTest`. This
does not launch Minecraft or verify live packet delivery/rendering.


### Native combat lock and mouse movement (0.38.2)

Client scripts use the existing `YHStgClient` binding.

- `setPlayerLockTarget(entityOrNull)` queues a lock or unlock request in either
  combat control mode. `getPlayerLockTarget()` reads the confirmed local lock,
  and `getCombatPreLockTarget()` reads the current reticle candidate. Both getters
  may return null. The server checks spell permissions, the combat session and
  the existing spell target rules, including PvP consent.
- `setCombatTargetMarkersEnabled(boolean)` controls combat target diamonds
  until the local world or connection resets. `areCombatTargetMarkersEnabled()`
  reads the script switch. Display also depends on the client reticle setting
  and whether the player can use a carried card or already has output active.
- `getMouseMovementMode()` reads the requested plane, and
  `getEffectiveMouseMovementMode()` reads the plane after combat and flight
  checks. `setMouseMovementMode(mode)` accepts `off`, `horizontal` or
  `vertical`. A vertical request uses the horizontal plane on the ground until
  the player can fly or float.
- `setMouseMovementSuppressed(source, boolean)` temporarily yields mouse input
  for a named integration. Release the same source after handling the gesture.
  `isMouseMovementSuppressed()` includes the configured middle-button guard.

`YHStgEvents.mouseMovementModeChanged` fires when the requested or effective
plane changes. It exposes `mode` (requested), `effectiveMode`, `previousMode`
(previous effective plane), and the effective-plane flags `off`, `horizontal`
and `vertical`. Read the current state before subscribing if a script can reload
mid-combat. A camera or radar integration may use the effective plane.

The native lock is prioritized ahead of the existing classic script aim. The two
native lock packets use main network protocol 7. Update both ends for multiplayer.

During active spell or non-spell output, both control modes reacquire a target
from the lock box when the current automatic lock is lost. A valid manual pin
can stay outside the box. The beaten effect invalidates both native and classic
aim targets, and prevents starting a new danmaku session. This includes forced
entry through `YHStgApi.setDanmakuCombat(player, true)`.

### Manual combat flight presets

The Alt wheel applies a preset during player-controlled hover flight in a
danmaku session. Hold Alt, move the mouse toward an option, then release Alt.
The center restores first-person mouse look. Left requests overhead
horizontal movement, right requests chase view with vertical movement,
up requests overhead view with mouse look, and down requests first-person
vertical movement. Wheel selections restore automatic keyboard selection.
Client scripts can mix the same inputs through `YHStgClient`.

```js
YHStgClient.applyCombatFlightPreset('vertical', 'auto', 'youkaishomecoming:chase')
YHStgClient.setCombatFlightMouseMode('look') // also accepts 'off', 'horizontal' and 'vertical'
YHStgClient.setCombatFlightKeyboardLayout('wasd') // force WASD, force 'classic', or return to 'auto'
YHStgClient.setCombatFlightCameraPreset(null) // release the camera request
```

Each setter has a matching getter. `getCombatFlightKeyboardLayout()` returns
the effective `classic` or `wasd` layout. The requested mouse plane and
keyboard override reset on disconnect or client world unload. `getCombatFlightCameraPreset()`
returns the effective camera request during hover combat flight, or null. The
`YHStgEvents.combatFlightCameraPresetChanged` client event has `preset` and
`previousPreset` properties. Camera providers can use any resource ID. The
built-in wheel requests `youkaishomecoming:first_person`,
`youkaishomecoming:overhead` or `youkaishomecoming:chase`. A camera provider, such
as the ReSt CMDCam script, applies the view.

`getCombatFlightWheelSlot()` reads the matching built-in slot or returns null
for a custom combination or outside combat flight. The lower-left flight
indicator uses the same slot. `selectCombatFlightWheelSlot(slot)` applies a
built-in preset during manual flight. Slots are `left`, `right`, `up`, `down`
and `center`. Scripts can reuse the same geometry in their own GUI render
callback with `drawDiamondWheel(graphics, x, y, radius, highlightedSlot)`.
`getDiamondWheelSlot(offsetX, offsetY, centerRadius)` gives the matching slot
for a pointer relative to the center. A null highlight draws every slot idle.

While mouse movement controls manual flight, a server-confirmed manual lock
updates the player's yaw and pitch from the target's current direction. Camera
providers can use the player's facing for this behavior. Releasing the lock
keeps the current facing. Automatic spell locks leave the view alone.

In automatic mode, held arrows take precedence over WASD. Arrows cruise at
full speed and use the focus binding for half speed. WASD uses half speed,
the sprint binding for full speed and the sneak binding for descent. With
no direction keys held, mouse movement uses the focus binding for half speed,
and the classic ascend/descend bindings can move the player independently.
With vertical mouse movement and classic keys, arrows move in the vertical
plane and the classic ascend/descend keys control depth. The six directions
share one speed limit. Pack configuration can scale both tiers with
`danmaku_battle.combatFlightSpeedMultiplier`.

## Danmaku contact protection (0.38.0)

The server-side `YHStg` binding and typed `YHStgApi` expose:

- `grantDanmakuProtection(LivingEntity entity, String source, int ticks)`
- `clearDanmakuProtection(LivingEntity entity, String source)`
- `hasDanmakuProtection(LivingEntity entity)`

Use an actual Minecraft living entity, including players, mobs and independent
Shooters, and a namespaced source such as `pack:roll_dodge`. Call on the server
thread. Positive ticks replace this source's deadline; zero/negative ticks clear
only this source. Different source windows coexist. State is transient and ends
on expiry, death/removal or dimension change. It is not saved or a client HUD flag.

```js
// In a server-authorized ability handler, after its own unlock/cost checks:
YHStg.grantDanmakuProtection(player, 'pack:roll_dodge', 4);
// Optional early cancellation of this ability's window only:
YHStg.clearDanmakuProtection(player, 'pack:roll_dodge');
```

Protected entities are skipped before projectile/laser hit callbacks, damage,
dispositions and graze rewards. This does not consume bullets or shield an
unprotected entity behind them. New valid protection is a legal dodge during
No-Hit certification; existing vanilla hurtTime or miss/Bomb immunity alone
does not grant that exemption. Other damage types keep their own rules.

Spell authors can use `{"type":"set_danmaku_protection","duration":4}`.
`duration` accepts the normal NumberProvider syntax; zero removes this cast's
window. The action defaults to permission level 4 / OP_ONLY. Challenger dodge
legality does not make OP-containing spell content survival-certifiable.
The main network protocol is now 3; both client and server must update together.
Cast sources are independent of external ability source strings and are bound
to the actual cast generation; reset/replacement/end invalidates them while
ordinary phase transitions keep them. Old projectile callbacks may continue
their ordinary behavior, but cannot re-grant expired cast protection.

See [implementation and validation](danmaku-protection-and-floating-0.38.0.md).

### Protected graze

`DanmakuProtectedGrazeEvent` reports a projectile or beam that crosses a protected player's ordinary graze range while missing the damage hitbox. It fires after collision on the server thread and exposes `getEntity()` and `getDanmaku()`. Graze rewards continue to use `DanmakuGrazeEvent`. Scripts choose when to grant and clear their on-demand protection with `YHStg.grantDanmakuProtection` and `YHStg.clearDanmakuProtection`.

### TimeClock 4.8 compatibility

The virtual projectile tick schedulers use the optional TimeClock clock and pause policy. The client uses the same tick interval for billboard, YSM, regular model, and collision box visuals. Render interpolation ends at the next simulation tick, including when a fractional virtual tick rate crosses a boundary between game ticks. Exempt virtual projectiles use the raw client frame, and global slowdown interpolation stays monotonic within each movement segment while the rate changes. World-tracked projectiles stay on the ordinary entity path.

## 静止战斗 AI 与独立 Boss 发射器

- `/yhflight ai <targets> static` 和 `YHFlight.setCombatAiMode(entity, "static")`
  禁用妖怪自身的战斗追击、近战和躲弹移动。它继续使用现有选敌及符卡。显式飞行航线、同伴飞行、
  符卡控制的位移、重力和战败坠落均保留。空中待机由场景作者显式设置重力。
- `StageWaveRuntime.spawnShooterSpell` 原签名仍可用。新增重载可在 `bossBar` 后传入
  `bossDefense`。DynamicStage 的等价字段为 `boss_defense`，默认 `false`。仅显示
  `boss_bar` 不会启用防御，旧脚本和旧发射器存档的防御规则保持原样。
- `bossDanmakuSettlementMode` 默认为 `LEGACY_COOLDOWN`。选择
  `SOFT_DECAY_BUCKET` 后，原生 Boss 和主动开启 Boss 防御的 Shooter 使用共享预算。
  只有同时位于 YH 弹幕标签和原版 `bypasses_cooldown` 标签里的伤害使用此路径。
  火力影响单次命中的预算换算，预算在同一个 Boss 上共享。溢出仍按配置比例结算。
  最小间隔设为零时允许同一游戏刻多次结算。符卡无敌和原有弹幕保护继续生效。
