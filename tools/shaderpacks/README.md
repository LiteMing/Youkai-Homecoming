# YH shader-pack adapters

The mod exports shader-pack-neutral textures. Adapter-specific pass names, color
conversion and bloom energy belong in this directory and in the shader pack,
never in the mod's Java renderer or core shaders.

Client config `shaderEmissionCompatibility` (default `true`, shown as **Shader
Emission Compatibility**) controls both exports below. It affects only the local
client and can be changed without restarting. Disabling returns transparent idle
textures, stops supplemental depth capture/replay, and keeps normal projectile
rendering and the spell-circle/world-card final overlay. An adapted shader pack is still
required for bloom; this switch does not inject rules into arbitrary packs.

## Spell-circle texture contract (0.37.3)

Oculus/Iris shader packs can declare:

```properties
customTexture.yhSpellCircle = youkaishomecoming:textures/effect/spell_circle_overlay
```

The corresponding GLSL uniform is `sampler2D yhSpellCircle`.

Since the 0.38.0 card-rendering revision, this same texture also includes dynamic
spell-card world meshes: casting presentations, certification cards, third-person
held cards, dropped cards and item frames. Inventory and first-person hand cards
retain their own rendering stages and are not exported. The texture name and
color/alpha contract remain unchanged; existing consumers need no new sampler.

- Size: the main render target, native OpenGL screen orientation. Idle/unavailable
  frames return a transparent 1×1 texture. Check `textureSize` before compositing;
  when YH is absent the texture manager may provide a missing-texture image.
- RGB: **premultiplied sRGB color values**, stored in a linear `RGBA16F` container
  (the texture itself does not perform sRGB decoding).
- Alpha: accumulated coverage, including spell/Life fades. Unpremultiply before
  converting the color to linear radiance, then multiply the result by alpha once.
- Depth: tested against an owned copy of the world depth taken before translucent
  terrain. Solid occluders hide circles and world cards; later glass/water do not.
  Card faces retain depth writes for vanilla equal-depth foil, but only into this
  private depth copy. They never write back to the world depth texture.
- Lifetime: current world frame only, cleared on frame start, resource reload and
  logout. Never cache the GL texture name across frames or own/delete it.
- Timing: prepared just before Oculus's composite passes, after world shader
  overrides stop. Packs should sample it once after their glass/refraction passes
  and before bloom source mipmaps are generated.
- The first frame after a consumer becomes active uses the normal final overlay;
  subsequent frames supply the layer. Merely requesting an idle texture does not
  suppress the fallback. Sampling a ready layer acknowledges that frame and
  prevents drawing the final overlay a second time.
- Packs that do not sample this texture, unsupported Oculus versions, and vanilla
  rendering retain the final unlit overlay. No pack name is tested by the mod.

## Native projectile emission contract (0.37.3)

```properties
customTexture.yhProjectileEmission = youkaishomecoming:textures/effect/projectile_emission
```

The GLSL uniform is `sampler2D yhProjectileEmission`.

- Size/orientation, current-frame lifetime and optional consumer detection follow
  the circle contract. This texture also supplies mipmaps for bloom sampling.
- RGB: **linear emission**, already alpha-weighted by the native transparent or
  additive blend. Do not multiply by alpha again, unpremultiply, or gamma-decode.
  The RGBA16F texture preserves additive values above one.
- Original world bodies always render normally. This is a supplemental bloom
  source; adding its color to the body again will double the visible projectile.
- Depth is copied immediately before each original world batch. Ordinary bullets
  retain depth writes; spheres retain their depth-only prepass; laser shell/core
  retain their blend and depth-write policies, with deferred cores after shells.
  This does **not** use the circle's pre-translucent/top-overlay depth policy.
- Only already-generated native projectile mesh batches are replayed. Entity
  ticks, targeting and animation state are not run again. Editor previews do not
  participate. External YSM materials and direct text renderers are not forced
  into this native-mesh contract.
- Inactive consumers stop the depth copies and replay after one warm-up frame.
  The world rendering remains unchanged without an adapted pack or Oculus hook.

Both producers share texture ownership, private framebuffer and state-restoration
utilities, while choosing their own depth capture, blending and composition rules.

## Helian 0.6.10 adapter

```powershell
python tools/shaderpacks/patch_helian_yh_circle.py INPUT.zip OUTPUT.zip
```

The patcher verifies the supported pass layout, changes `shaders.properties`,
`programs/composite/Composite9.frag` and `Composite10.frag`, and adds
`libs/YhSpellCircle.glsl` and `libs/YhProjectileEmission.glsl`.
All original license headers and other ZIP entries are preserved. Input and output
must differ; back up the installed pack before replacing it.

The adapter composites after glass/DOF/TAA and before Composite10 generates bloom
mipmaps. It converts the exported sRGB color to linear light and uses the pack's
existing `PBR_BRIGHTNESS * PI` emission energy, including the pack's 0.5 encoding
scale from Composite7/9. There is no Helian-specific intensity constant in YH.

Projectile emission is added only to Composite10's five bloom-source samples,
using the same native emission energy. Main scene color, motion blur and exposure
samples retain their original inputs. Repatching an already adapted ZIP is
idempotent, including upgrading the earlier circle-only adapter.

Hidden OpenGL checks validate the actual mod shader/JSON, the adapter function,
depth occlusion, alpha, texture ownership, card-only export/fallback, equal-depth
card foil, texture-state restoration, frame reset, linear projectile blending,
sphere prepass, deferred multi-material cores and mipmapped bloom. Minecraft + Oculus +
the selected pack still require manual visual acceptance.
