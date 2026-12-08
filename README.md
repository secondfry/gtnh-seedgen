# GTNH SeedGen

GTNH SeedGen is a Forge 1.7.10 addon that generates distant terrain for classic Realistic World Gen
(RWG) worlds in GT New Horizons. It sends terrain columns straight to Distant Horizons (DH) without
generating Minecraft chunks at those distant positions. Minecraft still generates chunks around spawn
and players normally. DH can replace the preview with more complete data from loaded chunks.

The preview uses RWG height, biomes, and surface painters, including mesa and canyon terracotta.
It approximates snow, ice, trees, bamboo, redwoods, villages, and slime islands. It omits caves,
underground rooms, speculative oil wells, and player changes. Coarse LODs skip features smaller
than their sample spacing.

## Build

Use a JDK that supports Java 8 targets and the jar tool's `--date` option (tested with Temurin 25),
PowerShell, and your own extracted GTNH 2.9.2 Java 17–26 server pack. The addon uses Forge and the
classic RWG, Natura, Biomes O’ Plenty, Tinkers’ Construct, and Thaumcraft jars from the pack.
DH and fastutil are separate build inputs. Use fastutil 8.5.18 from the pack's launcher
dependencies. At runtime GTNHLib supplies fastutil.

In a Forge 1.7.10 development checkout such as [GTNH ExampleMod][examplemod], run
`./gradlew deobfuscateMergedJarToSrg` to produce the [SRG-mapped Minecraft jar][rfg].
Then run from this checkout, substituting your local paths.

```powershell
./build.ps1 -SrgJar ../ExampleMod/build/rfg/srg_merged_minecraft.jar `
  -Pack ../GTNH-Server -DhJar ../dependencies/DistantHorizons-forge17-1.7.10.jar `
  -FastutilJar ../dependencies/fastutil-8.5.18.jar
```

The build writes `build/rwg-rough-experiment-0.9.jar`; its Java 8 bytecode contains only SeedGen
classes. The supported pair uses Distant Horizons 3.4.1-dev from the [SeedGen preview branch][dh].
Use the same DH build when compiling and running the addon. Follow the DH branch's build
instructions to produce the Forge 1.7.10 jar.

[examplemod]: https://github.com/GTNewHorizons/ExampleMod1.7.10
[rfg]: https://github.com/GTNewHorizons/RetroFuturaGradle/blob/master/docs/mcp-forge.md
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
  as maintained by GT New Horizons (GPL-3.0). The addon delegates noise and surface painting to RWG.
- The candidate grid in `RwgStructures.java` follows AstroTibs' [VillageNames][villages] (GPL-3.0)
  and the GTNH 2.9.2 village settings. The preview uses its own simplified house geometry.
- Slime island placement follows [Tinkers’ Construct][tinkers] (LGPL-3.0). The preview uses a
  seeded ellipse and simplified layers with the installed mod's blocks.
- Greatwood and Silverwood use the observed placement rules of Azanor's [Thaumcraft 4][thaumcraft].
  SeedGen calls installed classes for eligibility and uses its own canopy geometry.
- The addon uses the [Distant Horizons API][upstream-dh] for level events and section output.

[license]: LICENSE
[rwg]: https://github.com/GTNewHorizons/Realistic-World-Gen/tree/alpha-1.5.3
[villages]: https://github.com/GTNewHorizons/VillageNames/tree/4.5.22-GTNH
[tinkers]: https://github.com/GTNewHorizons/TinkersConstruct
[thaumcraft]: https://www.curseforge.com/minecraft/mc-mods/thaumcraft
[upstream-dh]: https://gitlab.com/distant-horizons-team/distant-horizons
