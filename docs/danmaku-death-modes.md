# Entity danmaku death modes (HCDRS 0.36.0)

`SmallFairyEntity` and `ShooterEntity` default to `DRAIN`. Other YH youkai retain
`CLEAR`; player spells, fixed traps and externally attached proxy lifecycles are
unchanged. The setting belongs to each emitting entity and is saved with it.

| Mode | After the emitting entity dies |
| --- | --- |
| `CLEAR` | Erase its emitted danmaku and stop its cast loop. |
| `DRAIN` | Stop its cast loop, but let emitted danmaku move, collide, deal damage, run projectile callbacks, and expire normally. |

Recoverable STG `BEATEN` defeats and explicit screen clears still clear danmaku.
`DRAIN` does not keep a dead caster's normal phase actions generating new waves.
A short-lived entity-spell proxy ticks transferred virtual projectiles and
pending hold-release callbacks, retaining the original caster for damage
attribution and target eligibility; it removes itself when both have drained.
World-entity projectiles keep their original owner reference.

## KubeJS server scripts

```js
YHDanmaku.setDeathMode(entity, "DRAIN")
YHDanmaku.setDeathMode(entity, "CLEAR")
const mode = YHDanmaku.getDeathMode(entity) // "CLEAR" or "DRAIN"
```

Configure the emitting entity before it dies. Strings are case insensitive.
An unsupported entity or invalid mode throws `IllegalArgumentException`.
There are no external-mod tags, NBT probes or implicit script-mode bindings.

## Java

```java
if (entity instanceof DanmakuDeathModeHolder holder) {
    holder.setDanmakuDeathMode(DanmakuDeathMode.DRAIN);
    DanmakuDeathMode mode = holder.getDanmakuDeathMode();
}
```

The enum and interface are in
`dev.xkmc.youkaishomecoming.content.entity.danmaku`.
Changing a shooter's death mode does not reassign projectile damage ownership
or override its parent spell proxy's own lifecycle.

Draining proxies and their virtual projectiles are transient and are not saved
across world shutdown. This API does not provide persistent bullets after a
restart or force chunks to remain loaded. Client and server must update
together because projectile spawn data includes the owner-retention flag.

## Validation

Run `./gradlew.bat compileJava runDanmakuDeathModeTest`. The focused regression
compiles only its test and the headless bootstrap; it does not run `testClasses`,
launch Minecraft or register diagnostic commands.

Real-game acceptance remains: kill a small fairy while bullets are in flight,
check damage after its death animation, compare `CLEAR`, exercise shooter
callbacks, hold release and Bomb clearing, and reload a living entity with an
overridden mode. Compilation and headless checks do not certify these scenes.
