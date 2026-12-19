<div align="center">
<img src="media/icon.png" width="96" alt="A robin diving toward a star">

# Star Chaser
**知更 · 逐星** &nbsp; · &nbsp; Minecraft Java 26.3 &nbsp; · &nbsp; Fabric &nbsp; · &nbsp; Client
</div>

Choose a target and watch the dive. Star Chaser automates aiming, movement, equipment swaps and attacks for sword duels and rocket-powered elytra mace strikes. The in-game interface is in Simplified Chinese.

![Star Tide spreading across terrain](media/star-tide.png)

## First flight

1. Install Fabric Loader 0.19.5 or later for Minecraft 26.3 with Java 25. Put [StarChaser-fabric-26.3-1.2.3.jar](https://github.com/BerryBlueGel/StarChaser/releases/tag/v1.2.3) in the instance's mods folder. Remove any previous Sword Pilot jar first. Both use the same mod ID and key settings.
2. Put a sword on the hotbar for **剑斗**. For **鞘翅锤**, bring a mace, at least two rockets, and usable elytra on the hotbar or equipped. Leave space to stow the wings or bring a chestplate on the hotbar.
3. Press **C + Z** to open Star Tide. Hold **Z** near a visible target and left-click to lock. Scroll to choose a style and left-click again to start.
4. Right-click to cancel or stop fighting. **Esc** exits the domain. Press **C + Z** again inside the domain to rebind keys or open the classic menu.

Sweep mode cycles through visible targets. Its filters are players, other mobs and all targets. A missed pass can trigger a target change. Tweakeroo free camera is optional.

This version supports automated PvP. Use it in single-player or only where the server and all participants explicitly allow automation. Practice over open terrain. A missed dive can cause fall damage.

## In motion

| [Zombie horse dive · 4 s](media/dive.mp4) | [Ender Dragon pursuit · 6 s](media/dragon.mp4) |
|---|---|
| [![Mace approach](media/dive.png)](media/dive.mp4) | [![Dragon attack](media/dragon.png)](media/dragon.mp4) |

The clips are cropped, silent gameplay excerpts. The dragon view uses Tweakeroo. Other HUD elements may come from the recording setup.

![Target and combat selector](media/targeting.png)

[Daylight gallery](media/daylight.png)

## Build on Windows

Use PowerShell 7 and JDK 25 with java, javac and jar on PATH. The script reads a local Fabric instance with a complete launcher JSON, game jar and downloaded libraries. For compilation, install matching Tweakeroo and MaLiLib jars in the instance's mods folder.

~~~powershell
./build.ps1 -MinecraftHome "D:\.minecraft" -Instance "26.3"
~~~

Set the instance argument to the actual version folder name. The compiled jar is written to build/. Minecraft and dependency binaries are not included.

