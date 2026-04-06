# ZombieRush (Paper 1.21.x Plugin)

ZombieRush la plugin Minecraft Java (Paper API) cho gameplay theo huong L4D:
- Spawn horde zombie lien tuc hoac spawn wave huu han.
- Co cac quai dac biet (spider/creeper/skeleton) de test scenario.
- Co bo vu khi custom (bow/sword/mace/spear/healing flask).
- Co bo grenade custom (frag, molotov, pipe bomb).
- Ho tro time lock mode (`night`, `day`, `off`).

---

## 1) Tech stack va yeu cau

- Minecraft server: Paper `1.21.x` (hien tai code dang dung `1.21.11-R0.1-SNAPSHOT`).
- Java: JDK `21`.
- Maven: `3.9+`.

### Kiem tra nhanh moi truong

```powershell
java -version
javac -version
mvn -version
```

---

## 2) Build plugin

Tu root repo `minecraft-zombie`:

```powershell
mvn -s .mvn-settings.xml clean package -DskipTests
```

File output:
- `target/zombie-rush-0.1.0-SNAPSHOT.jar`

### Build + local deploy (auto copy sang local server sibling)

```powershell
mvn -s .mvn-settings.xml clean package -DskipTests -Plocal-deploy
```

Profile `local-deploy` se:
- xoa `../mc-server-1.21/plugins/ZombieRush.jar` cu (neu co),
- copy jar moi vao dung path tren.

---

## 3) Cai tren server Paper local

1. Chay Paper server lan dau:
```powershell
java -Xms2G -Xmx2G -jar paper-1.21.11.jar nogui
```
2. Mo `eula.txt`, dat `eula=true`.
3. Copy plugin jar vao `plugins/`.
4. Chay lai server.

Neu da dung `-Plocal-deploy` thi buoc copy thu cong co the bo qua.

---

## 4) Tong quan gameplay/chuc nang

### Zombie Rush
- `zombie-start` bat che do duy tri tong so zombie muc tieu.
- `spawn-zombie` queue wave huu han (giong bell mode).
- Zombie co he chain-boost/air-steer de tao hieu ung dan len nhu horde.
- Zombie khi spawn duoc gan tag quan ly de co the clear boi `zombie-stop`.

### Special mobs
- `spawn-spider`: hunter spider (nhay xa, climb assist, debuff player, fall-damage immune).
- `spawn-creeper`: fast creeper dac biet (no manh + lightning ring).
- `spawn-skeleton`: skeleton dac biet (ban 3 mui ten/lap, fire arrows, fall-damage immune).

### Weapon system
- Storm Bow, Auto Bow, Pierce Bow.
- Special Sword, Blood Sword, Blast Mace, Spear.
- Healing Flask stackable.

### Grenade system
- `Frag`: no sau fuse.
- `Molotov`: no/chay ngay khi cham dat, tao vung lua trong thoi gian ngan.
- `Pipe Bomb`: co beep + hut aggro, sau do no.

### Time lock
- `always-night`: khoa gioi o dem.
- `always-day`: khoa gioi o ban ngay.
- `always-time-off`: tat khoa thoi gian, tra lai cycle vanilla.

---

## 5) Danh sach command

Tat ca command can permission:
- `zombierush.control` (default: op)

### Core control
- `/zombie-start [maxZombies]`
- `/zombie-stop`
- `/zrreload`
- `/always-night`
- `/always-day`
- `/always-time-off`

### Give custom items
- `/give-zbow [player]`
- `/give-zautobow [player]`
- `/give-zpiercebow [player]`
- `/give-zsword [player]`
- `/give-zbloodsword [player]`
- `/give-zblastmace [player]`
- `/give-zspear [player]`
- `/give-zhp <player> [amount]`
- `/give-znade <frag|molotov|pipe> [player|amount] [amount]`

### Spawn mobs
- `/spawn-zombie [amount] [x y z]`
- `/spawn-spider [count] [x y z]`
- `/spawn-creeper [count] [x y z]`
- `/spawn-skeleton [count] [x y z]`

---

## 6) Quickstart test sequence

1. Build + deploy:
```powershell
mvn -s .mvn-settings.xml clean package -DskipTests -Plocal-deploy
```

2. Vao server, test time:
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

5. Test grenade:
```text
/give-znade frag 16
/give-znade molotov 16
/give-znade pipe 16
```
Cam item va right-click de nem.

---

## 7) Cau hinh (`config.yml`)

File config runtime:
- `plugins/ZombieRush/config.yml`

Sau khi sua config, chay:
- `/zrreload`

### Nhom key chinh

- `target-total-zombies`: tong zombie mode duy tri.
- `check-interval-ticks`: tan suat spawn check.
- `spawn-batch-per-tick`: so con spawn moi chu ky.
- `spawn-world`, `spawn-x/y/z`: spawn anchor zombie.
- `spider-spawn-x/y/z`: spawn anchor cho spider/creeper/skeleton.
- `spawn-spread-radius`: do lan quanh anchor.
- `time-lock-mode`: `night` | `day` | `off`.

### Grenade config (nhanh)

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

### Zombie chain-boost config

Nam trong `chain-boost.*`:
- radius/cooldown/vertical/horizontal/air-steer/neighbor trigger...
- Day la nhom thong so quan trong nhat de tune horde movement.

---

## 8) File structure (high-level)

- `src/main/java/com/baorlog/zombierush/ZombieRushPlugin.java`
  - bootstrap plugin, register command/listener.
- `ZombieRushManager.java`
  - spawn/retarget/boost logic cho zombie managed.
- `SpiderHordeManager.java`
- `SpecialCreeperManager.java`
- `SpecialSkeletonManager.java`
- `GrenadeListener.java`
  - grenade throw, fuse, detonate, molotov fire zone, pipe aggro.
- `CombatListener.java`
  - combat calibration, fall immunity, hit rules.
- `src/main/resources/plugin.yml`
  - command metadata.
- `src/main/resources/config.yml`
  - runtime tuning.

---

## 9) Troubleshooting

### Command moi khong thay doi sau khi build
- Dam bao jar moi da vao dung `plugins/`.
- Restart server hoac `/reload confirm` (khuyen nghi restart).

### Config sua roi nhung khong co tac dung
- Ban dang sua sai file (sua `src/.../config.yml` khong anh huong ngay runtime).
- Can sua `plugins/ZombieRush/config.yml` tren server runtime, sau do `/zrreload`.

### Grenade nem duoc nhung khong no/chay
- Kiem tra item dung command `/give-znade`.
- Kiem tra `fuse-ticks` trong runtime config.
- Kiem tra co plugin khac can event explosion/damage khong.

---

## 10) License / author

- Author: `baorlog`
- Version hien tai trong plugin.yml: `0.1.0`
