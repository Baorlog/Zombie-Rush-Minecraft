# ZombieRush (Paper 1.21.x Plugin)

ZombieRush is a Minecraft Java plugin built on Paper API for L4D-style horde gameplay testing.

Core features:
- Continuous or finite zombie wave spawning.
- Special mobs (spider, creeper, skeleton) for scenario testing.
- Custom weapons (multiple bows, swords, mace, spear, healing flask).
- Custom grenades (frag, molotov, pipe bomb).
- Time lock modes (`night`, `day`, `off`).

---

## 1) Tech Stack and Requirements

- Minecraft server: Paper `1.21.x` (currently tested with `1.21.11-R0.1-SNAPSHOT` API).
- Java: JDK `21`.
- Maven: `3.9+`.

Quick environment check:

```powershell
java -version
javac -version
mvn -version
```

---

## 2) Build the Plugin

From repository root (`minecraft-zombie`):

```powershell
mvn -s .mvn-settings.xml clean package -DskipTests
```

Output artifact:
- `target/zombie-rush-0.1.0-SNAPSHOT.jar`

### Build + Local Deploy (auto-copy to sibling local server)

```powershell
mvn -s .mvn-settings.xml clean package -DskipTests -Plocal-deploy
```

The `local-deploy` Maven profile will:
- remove old `../mc-server-1.21/plugins/ZombieRush.jar` if present,
- copy the newly built jar to that path.

---

## 3) Install on a Local Paper Server

1. Start Paper once:
```powershell
java -Xms2G -Xmx2G -jar paper-1.21.11.jar nogui
```
2. Open `eula.txt` and set `eula=true`.
3. Place plugin jar into `plugins/`.
4. Start server again.

If you use `-Plocal-deploy`, manual copy can be skipped.

---

## 4) Gameplay Overview

### Zombie Rush
- `zombie-start` enables maintain mode to keep a target zombie count alive.
- `spawn-zombie` queues finite waves (similar to bell-triggered wave behavior).
- Zombies use chain boost and air steering logic to simulate climbing horde pressure.
- Managed zombies are tagged so `zombie-stop` can clean all managed entities.

### Special Mobs
- `spawn-spider`: hunter spider (long leap, climb assist, player debuffs, no fall damage).
- `spawn-creeper`: fast special creeper (larger explosion + lightning ring).
- `spawn-skeleton`: special skeleton (3-arrow burst behavior, fire arrows, no fall damage).

### Weapon System
- Storm Bow, Auto Bow, Pierce Bow.
- Special Sword, Blood Sword, Blast Mace, Spear.
- Stackable Healing Flask.

### Grenade System
- `Frag`: explodes after fuse timer.
- `Molotov`: ignites immediately on impact and creates a short burn zone.
- `Pipe Bomb`: beeps, attracts mobs, then explodes.

### Time Lock
- `always-night`: lock worlds to midnight.
- `always-day`: lock worlds to daytime.
- `always-time-off`: disable time lock and return to vanilla time progression.

---

## 5) Command List

All commands require:
- `zombierush.control` (default: op)

### Core Control
- `/zombie-start [maxZombies]`
- `/zombie-stop`
- `/zrreload`
- `/always-night`
- `/always-day`
- `/always-time-off`

### Give Custom Items
- `/give-zbow [player]`
- `/give-zautobow [player]`
- `/give-zpiercebow [player]`
- `/give-zsword [player]`
- `/give-zbloodsword [player]`
- `/give-zblastmace [player]`
- `/give-zspear [player]`
- `/give-zhp <player> [amount]`
- `/give-znade <frag|molotov|pipe> [player|amount] [amount]`

### Spawn Mobs
- `/spawn-zombie [amount] [x y z]`
- `/spawn-spider [count] [x y z]`
- `/spawn-creeper [count] [x y z]`
- `/spawn-skeleton [count] [x y z]`

---

## 6) Quick Test Flow

1. Build + deploy:
```powershell
mvn -s .mvn-settings.xml clean package -DskipTests -Plocal-deploy
```

2. Test time lock:
```text
/always-night
/always-day
/always-time-off
```

3. Test zombie wave:
```text
/spawn-zombie 200 -264 64 -34
```

4. Test special mobs:
```text
/spawn-spider 10 -182 77 -44
/spawn-creeper 10 -182 77 -44
/spawn-skeleton 10 -182 77 -44
```

5. Test grenades:
```text
/give-znade frag 16
/give-znade molotov 16
/give-znade pipe 16
```
Hold the item and right-click to throw.

---

## 7) Configuration (`config.yml`)

Runtime config path:
- `plugins/ZombieRush/config.yml`

After config changes:
- run `/zrreload`

### Main Keys

- `target-total-zombies`: target count for maintain mode.
- `check-interval-ticks`: spawn check frequency.
- `spawn-batch-per-tick`: spawn count per cycle.
- `spawn-world`, `spawn-x/y/z`: zombie spawn anchor.
- `spider-spawn-x/y/z`: spawn anchor for spider/creeper/skeleton special mobs.
- `spawn-spread-radius`: random spawn spread around anchor.
- `time-lock-mode`: `night` | `day` | `off`.

### Grenade Config (Summary)

- `grenades.frag.*`
  - `fuse-ticks`
  - `explosion-power`
  - `player-damage-max/min`
- `grenades.pipe.*`
  - `fuse-ticks`
  - `explosion-power`
  - `beep-interval-ticks`
  - `aggro-radius`
  - `pull-strength`
  - `zombie-steer-min-strength`
  - `zombie-steer-strength`
  - `zombie-min-horizontal-speed`
  - `zombie-max-horizontal-speed`
  - `player-damage-max/min`
- `grenades.molotov.*`
  - `fuse-ticks`
  - `radius`
  - `burn-duration-ticks`
  - `entity-fire-ticks`
  - `direct-damage`

### Zombie Chain-Boost Config

All under `chain-boost.*`:
- radius/cooldown/vertical/horizontal/air-steer/neighbor triggers...
- These values are the most important tuning controls for horde movement behavior.

---

## 8) Project Structure (High Level)

- `src/main/java/com/baorlog/zombierush/ZombieRushPlugin.java`
  - plugin bootstrap, command/listener registration.
- `ZombieRushManager.java`
  - managed zombie spawn, targeting, and boost logic.
- `SpiderHordeManager.java`
- `SpecialCreeperManager.java`
- `SpecialSkeletonManager.java`
- `GrenadeListener.java`
  - grenade throw, fuse, detonation, molotov burn zone, pipe bomb attraction.
- `CombatListener.java`
  - combat calibration, fall-damage immunity, hit rules.
- `src/main/resources/plugin.yml`
  - command metadata.
- `src/main/resources/config.yml`
  - runtime tuning values.

---

## 9) Troubleshooting

### Commands do not update after build
- Ensure the new jar is in the correct `plugins/` folder.
- Restart server or use `/reload confirm` (restart is recommended).

### Config changes have no effect
- You may be editing the wrong file (`src/.../config.yml` does not apply immediately at runtime).
- Edit runtime file: `plugins/ZombieRush/config.yml`, then run `/zrreload`.

### Grenades throw but do not detonate/ignite
- Ensure items are obtained via `/give-znade`.
- Verify `fuse-ticks` and grenade keys in runtime config.
- Check for other plugins cancelling explosion or damage events.

---

## 10) Author / Version

- Author: `baorlog`
- Plugin version in `plugin.yml`: `0.1.0`
