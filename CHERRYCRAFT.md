# CherryCraft fork of Grim

Branch `cherrycraft`. Grim runs the movement checks, Vulcan runs combat and packets.

## What the fork adds
- **Exemption windows.** `GrimPlayer.cherryExempt(ms, reason)` and `cherryExemptHold`. While one is active,
  no check flags or sets the player back, except Crash checks.
- **`/grim exempt <player> <seconds> [reason]`** (permission `grim.cherryexempt`, 0 clears, max 30).
  Run it from the console in MythicMobs skills (`command{c="grim exempt <target.name> 2 skill"}`),
  CherryItems `command` effects or CCDungeons whenever a plugin moves a player in a way the client can't
  predict.
- **Automatic windows** (`bukkit/.../initables/CherryCompat.java`):
  - Any `PlayerVelocityEvent` that isn't hit knockback in the same tick. This covers CherryItems velocity
    and dash perks, the Wind Burst/Lunge undo, CCDungeons gate pushes, piñata knockback and MythicMobs
    throw/leap skills.
  - GSit crawl and pose: held for as long as they last, plus a short tail when they end.
- **Config** (Grim `config.yml`, all optional): `cherrycraft.velocity-exempt-ms` (1500),
  `cherrycraft.gsit-exempt-ms` (1000), `cherrycraft.debug` (false).

## Build
    GRIM_SKIP_FABRIC=1 ./gradlew :bukkit:shadowJar   # Java 21; Fabric needs Java 25
    -> bukkit/build/libs/grimac-bukkit-<ver>-cherrycraft-<sha>.jar

## Server setup
- `plugins/GrimAC/punishments.yml` lists only Simulation/GroundSpoof/Timer/NoFall/Phase, Knockback/Explosion,
  Elytra/Vehicle/NoSlow/Sprint and Crash. Grim turns off any check that isn't listed.
- Vulcan: `/root/.hermes/scripts/anticheat/vulcan_split.py <config.yml> --write` turns off every movement
  check, combat.velocity, player.timer and player.groundspoof.

## Updating from upstream
    git fetch upstream && git rebase upstream/2.0   # or merge; small diff, few conflicts
