<div align="center">
<h1>Curve Generator</h1>
  
![Curve Generator. A Bézier curve made of blocks becomes a heart, fills with checks and then bricks, and turns into a spinning ring.](listing/media/banner.gif)
<a href="https://www.curseforge.com/minecraft/mc-mods/curvegen"><img alt="Available on CurseForge" height="48" src="https://cdn.jsdelivr.net/gh/JMcrafter26/badges@main/src/assets/available/curseforge/cozy.svg"></a>
</div>


Building requires JDK 25.

```
./gradlew build                 # builds both jars and runs the tests
./gradlew :fabric:runClient     # starts a Fabric dev client with the mod
./gradlew :neoforge:runClient   # starts a NeoForge dev client with the mod
```

On Windows, use `gradlew.bat`. The jars end up in `fabric/build/libs/` and `neoforge/build/libs/`. The Minecraft, Fabric and NeoForge versions are in `gradle.properties`.

- The shared code is in `src/`. `fabric/` and `neoforge/` each hold only that loader's entrypoints and metadata.
- `core` holds the shape maths, the 2D and 3D solvers, painting and the editor's maths. It compiles without Minecraft, so nearly all the tests run without the game.
- [Chroma Studio](https://github.com/Neil-001/chroma-studio) 1.2 or newer is an optional dependency that adds gradients, palettes and its colour matching. The build compiles against the version in `gradle.properties` without bundling it. Add `-PwithChroma` to `runClient` to start a dev client with it.
- On Fabric, [Axiom](https://modrinth.com/mod/axiom) adds the [Curve Generator tool](docs/axiom.png) to its editor. Use **Edit shape** to choose a preset or change the current shape and its paint. Use the tool on a block to position the preview, then choose **Apply**. Axiom handles undo and redo. Placement requires operator permissions. Turn off cushions for shapes that use them.
- The Fabric build compiles against the Axiom client API and ImGui binding without bundling them. To test with Axiom, add `-PaxiomJar=/absolute/path/to/axiom.jar` to `:fabric:runClient`. Use Axiom 6.2.1 for Minecraft 26.4.
- Run `./gradlew build` before pushing.

Development PRs target `main`. When a version is ready, one release PR promotes a tested commit to `26.4/stable`, using a merge commit, and backport PRs port it to the older lines' stable branches. Publishing runs from each stable branch's source. See [the branch and release workflow](AGENTS.md#branch-workflow) for the steps.

---

License: MIT.
