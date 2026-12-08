# GTNH SeedGen

GTNH SeedGen is a Forge 1.7.10 addon that generates distant terrain for classic Realistic World Gen
(RWG) worlds in GT New Horizons. It sends terrain columns straight to Distant Horizons (DH) without
generating Minecraft chunks at those distant positions. Minecraft still generates chunks around spawn
and players normally. DH can replace the preview with more complete data from loaded chunks.

The preview uses RWG height, biomes, and surface painters, including mesa and canyon terracotta.
It approximates snow, ice, trees including Greatwood and Silverwood, bamboo, redwoods, villages, and
slime islands. It omits caves,
underground rooms, speculative oil wells, and player changes. Coarse LODs skip features smaller
than their sample spacing.

## Build

Use a JDK supported by the Gradle wrapper (tested with Temurin 25). The build follows
[GTNH ExampleMod][examplemod] and resolves the GTNH 2.9.2 compile dependencies through Maven.
Build Distant Horizons 3.4.1-dev from the [SeedGen preview branch][dh] first, following that branch's
instructions for the Forge 1.7.10 jar. Use the same DH build when compiling and running the addon.

From this checkout, set the intended artifact version and run the Gradle wrapper. This replaces
the old PowerShell build and its local SRG, pack, and fastutil arguments.

```powershell
$env:VERSION = '0.10.0'
.\gradlew.bat build "-PdhJar=C:/dependencies/DistantHorizons-forge17-1.7.10.jar"
```

On Linux or macOS, run `VERSION=0.10.0 ./gradlew build -PdhJar=/path/to/the/DistantHorizons.jar`.
Install the reobfuscated `build/libs/GTNH-SeedGen-0.10.0.jar`. The addon targets Java 8 bytecode.
At runtime the pack supplies its mods and GTNHLib supplies fastutil.

[examplemod]: https://github.com/GTNewHorizons/ExampleMod1.7.10
[dh]: https://github.com/secondfry/distant-horizons/tree/gtnh/seedgen

## Preview a copied save

Put the built addon and the matching DH jar in the mods folder of a preview instance or
disposable server with classic RWG. Add the JVM argument
`-Dseedgen.roughWorld=<absolute path to the copied save directory>`, using the directory containing
`level.dat`. Quote the argument when the path contains spaces. Enable distant generation in DH
and open the copied world. The console prints `Registered classic RWG noise generator` once
the addon activates for the classic RWG overworld. Without the property the addon stays inactive.

SeedGen creates one sampler for each configured Distant Horizons thread when the world opens.
Reopen the world after changing DH's thread count to update SeedGen's sampler count. Requests wait
for a sampler before entering DH's shared executor, where DH still controls thread priority.

Use a fresh DH cache to compare preview changes. Existing sections can remain cached until
real chunks replace them.

## Generate a database headlessly

Use Python 3 and a freshly extracted GTNH 2.9.2 Java 17–26 server pack with the Minecraft EULA
accepted for that copy. Put one matching DH Forge 1.7.10 jar and the built addon in its `mods`
directory. This command starts the server on loopback, prompts for the seed without echoing it,
and asks DH to generate around the given block coordinates. The radius is in chunks.

```powershell
python ./seedgen.py ../GTNH-Disposable --x 4096 --z 4096 --radius 6
```

The database is `SeedGenWorld/data/DistantHorizons.sqlite` in the disposable pack. The runner
sets the JVM property automatically for classic RWG, verifies that the addon registered, and
checks that the requested DH sections were persisted. The runner writes the world seed to
`server.properties`, as required by Minecraft. Keep the disposable pack private if the seed
is private.

If your copied classic RWG save contains `data/rwg_data.dat`, pass its path with `--rwg-data`
to carry over the noise implementation and biome-list version. The world seed, world settings,
and mods and configuration all affect the result.

## License and provenance

SeedGen is licensed under the [GNU General Public License, version 3][license].
The published code contains only SeedGen source and the build and run scripts. The addon calls
the installed mod classes and reuses their registered block and biome types.

- Terrain, surface, and vegetation approximations follow Ted80's classic [Realistic World Gen][rwg]
  as maintained by GT New Horizons (GPL-3.0). The addon calls RWG's surface painters and noise
  routines. Its optimized river sampler follows RWG's GPL-licensed river and cellular noise logic.
- The candidate grid in `RwgStructures.java` follows AstroTibs' [VillageNames][villages] (GPL-3.0)
  and the GTNH 2.9.2 village settings. The preview uses its own simplified house geometry.
- Slime island placement follows [Tinkers’ Construct][tinkers] (LGPL-3.0). The preview uses a
  seeded ellipse and simplified layers with the installed mod's blocks.
- Greatwood and Silverwood placement rolls and eligibility follow Azanor's [Thaumcraft 4][thaumcraft].
  The rules were inspected with `javap -c -p` against the installed
  `Thaumcraft-1.7.10-4.2.3.5.jar`. The addon calls the installed eligibility helpers and draws its own
  canopy geometry. The original SeedGen implementation was never consulted for this addon.
- The addon uses the [Distant Horizons API][upstream-dh] for level events and section output.

[license]: LICENSE
[rwg]: https://github.com/GTNewHorizons/Realistic-World-Gen/tree/alpha-1.5.3
[villages]: https://github.com/GTNewHorizons/VillageNames/tree/4.5.22-GTNH
[tinkers]: https://github.com/GTNewHorizons/TinkersConstruct
[thaumcraft]: https://www.curseforge.com/minecraft/mc-mods/thaumcraft
[upstream-dh]: https://gitlab.com/distant-horizons-team/distant-horizons
