# Companion flight movement modes

Pass `movement_mode` in the JSON argument to `YHCompanionApi.activate`.
The COMMON `companion_flight.movementMode` configuration supplies the default.

- `STEER` (default): smooth direct tracking. No obstacle search, sweep rejection,
  or obstacle braking; normal Minecraft entity collision still applies.
- `STEER_AVOIDANCE`: smooth tracking with the existing bounded local flying route
  and stationary recovery, only for the default `LEGACY` daily target. It may
  slow down or stall in complex terrain; it is an optional behaviour, not a
  guarantee of reaching every target.
- `LOCK_TO_TARGET`: positions the entity at the sampled target after endpoint
  validation; ignores the steering speed cap.

Both steering modes retain automatic formation slots for `LEGACY` daily follow.
`PLAYER_LOCAL`, `PLAYER_WORLD` and `ABSOLUTE` use the supplied coordinates without
formation offsets or obstacle route substitution. Target dimension, world border,
loaded-chunk and position-lock safety checks remain in place.

Examples: `{"movement_mode":"STEER"}` and
`{"movement_mode":"STEER_AVOIDANCE"}`. Changing the settings clears the cached route.
No compatibility migration or old tag activation is added.

Steering can follow above or below the dimension build height. Outside the block
volume, avoidance also uses direct steering. Build-height checks still apply to
position locking and long-distance teleport destinations.
