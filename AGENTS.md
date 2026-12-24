# Curve Generator

Curve Generator builds 2D and 3D shapes in Minecraft Java 1.21 and 1.21.1. It ships for Fabric and NeoForge and supports previews, in-world editing, painting, operator-only placement and Litematica export. This branch is ported from `main`.

## Build

Use JDK 21 or newer. The code compiles for Java 21. Run `./gradlew build` after every change. Javac warnings and Error Prone findings fail the build, and IDE warnings stay at zero. Java 21 has no unnamed `_` variables, so call an unused catch parameter `ignored` and an unused lambda parameter `unused`.

- Run focused tests with `./gradlew :core:test --tests '<class>'`, or `:fabric:test` for tests that use the game or the client. Use `./gradlew :fabric:runClient` or `./gradlew :neoforge:runClient` for a dev client, and `runServer` for a dev server.
- `./gradlew spotlessApply` formats Java with Palantir's formatter and removes unused imports. `build` fails on unformatted code. `./gradlew checkstyle` checks the source rules. The root `build.gradle` lists the Error Prone checks that are off. Fix a new finding instead of adding its check to that list. `git config blame.ignoreRevsFile .git-blame-ignore-revs` hides the formatting commit from `git blame`. `-Xlint` skips `classfile` because those warnings are about the libraries' own class files.
- `fabric_version` and `neoforge_version` in `gradle.properties` are the oldest builds the jars accept, so raise them only when the code needs a newer one. The first NeoForge 26.4 build with `RegisterHudLayersEvent` is 26.4.0.6-beta. CI also compiles against newer builds.
- The exports in `org.gradle.jvmargs` let Error Prone run inside the Gradle daemon. Without them Gradle forks separate compiler JVMs and keeps them alive, which stalls an 8 GB machine.
- Keep `disableRecompilation` on in `neoforge/build.gradle`. Decompiling Minecraft starts a 4 GB JVM that stalls an 8 GB machine, and the build doesn't use the sources.
- Chroma Studio's jars come from its GitHub releases, which carry no Gradle metadata. Keep the `allVariants` rule in `fabric/build.gradle`, because Loom's lookup of mod metadata fails on a file without attributes.

Both jars build against 1.21.1. The Fabric jar runs on 1.21 and 1.21.1, and the NeoForge jar on 1.21.1, the only version NeoForge 21.1 supports. Minecraft 1.21.1 is obfuscated: use Mojang's names, which Fabric's `fabric-loom-remap` plugin maps with `loom.officialMojangMappings()` and remaps the jar from, and which NeoForge runs on as they are. Builds use the minimum supported Fabric API and NeoForge versions. CI also compiles against newer ones. Fabric API's "+1.21" builds refuse to load on 1.21.1, so the build uses 0.101.2+1.21.1, the first for 1.21.1, and `fabric.mod.json` accepts 0.100.1, the first for 1.21, which has everything the mod uses.

## Boundaries

- Read a package's `AGENTS.md` before editing it. Record decisions and reasons the code can't show. Java and Gradle files have no comments, Javadoc included. Checkstyle enforces that and fails a source tree that names a package the rules below keep out of it.
- Put logic that needs nothing from the game in the `core` module. It compiles without Minecraft, NullAway checks its nulls, and both loaders copy its classes into their jars.
- Both loaders compile the shared `src/main` and `src/client` trees. Keep client classes out of common code and loader imports in their own source trees. Shared client code uses `ClientPlatform`. Update both loaders when changing it or adding a hook.
- Keep optional Mod Menu references in `ModMenuIntegration` and Chroma Studio references in `ChromaBridge`. Use `-PwithChroma` to add Chroma Studio to a dev client.
- Keep the 2D and 3D solvers independent. `Settle2D` uses `Solver3.settle` only after a 2D solve to settle around pattern holes. Run `GameRules2Test` after changes to `Settle2D`, 2D block states or `Solver3`'s game rules. Run `GameRules3Test` after changes to `Pieces3` or `Solver3`'s game rules. The [core guide](core/src/main/java/dev/curvegen/core/AGENTS.md) covers refinement and new 3D shapes.
- Paint reuses the last solve unless it changes the solver input `fullConnects`. Holes open after the solve and settle their neighbours. Placement leaves the holes alone. See the [paint guide](core/src/main/java/dev/curvegen/core/paint/AGENTS.md).
- Route external hologram edits through `Editor.edit(group, change)`. See the [editor guide](src/client/java/dev/curvegen/client/edit/AGENTS.md) for snapshots and background work.
- Read [the listing guide](listing/README.md) before changing listing files. Regenerate the CurseForge HTML after editing the description. The listing is `main`'s: this branch carries a copy and never publishes it.

## UI and tests

- Grey out inapplicable controls and explain why in a tooltip. Shelves are the one exception here, as below. Use plain, sentence case copy. Pair an input with its action as “Enter to confirm” or “Esc to cancel”, not “Esc cancels”. Use translation keys for player-facing text.
- Use `ControlScreen`'s controls for options and numeric input. Size buttons with `tw(...)` and the fitting loops in `CurveScreen.init`. The UI must fit at 427 pixels wide, as at 1280×720 with GUI scale 3. Make room within the layout for new controls.
- Test new core logic. Keep reference values unless the intended output changes. For a visual fix, check that other cases still render as before. `SilhouetteTest` compares pixels across pieces.

## How this line differs from `main`

`main` is on Minecraft 26.4 since 3.0.1, and the list below maps from 26.3's names. In 26.4, screens' `extract…` methods take only the `GuiGraphicsExtractor` and read the mouse and tick from it (`mouseX()`, `partialTicks()`, `extractWithoutMouse`), previews draw into an `ImageTexture` and blit with `GuiPipeline.TEXTURED`, the camera's fluid is `getFogType()`, the water check is `getFogType() == FogType.WATER`, and NeoForge's HUD layer uses `RegisterHudLayersEvent`. Turn new uses of those into this line's forms too.

This branch is `main` ported to 1.21.1 as one commit per release, on top of the last. To port the next release, apply `git diff <old> <new>` of `main` with `git apply -3`. It refuses the whole diff if it touches a file this branch lacks, such as `screen/ImageTexture.java`, so leave those out with a `':!<path>'` pathspec. Files that apply cleanly and files new on `main` still arrive in 26.4 form, so convert them too. Most conflicts are comments `main` removed next to code this branch changed: keep this branch's code and drop the comment, but check whether `main` changed the code in that hunk too. Convert the new code the way the rest of this branch already is:

- Minecraft 1.21.1 has no shelves, which arrived in 1.21.9. The core is as on `main`, and the client removes shelves from the UI and keeps them off. This deliberately departs from the grey-out convention: a control the game can never use would only be clutter. `BlockChoices.FAMILIES` leaves shelves out, so the Blocks tab, the radial menu's Blocks wedges, the colour picker, the Count rows and painting don't offer them, and `CHOICE` has no shelf block. Settings only enter from outside at startup and through presets, so `CurveGenClient.init` and `BlockChoices.apply` both call `BlockChoices.noShelves`, and the solvers never see the shelf toggle on. A preset or `blocks.json` saved here has `"shelfUsed": "false"` and no shelf block, so a newer version loads it with shelves off. The `GameRules` tests skip shelf states and turn shelves off in the shapes they solve.
- Screens draw in `render(GuiGraphics, ...)` and `renderBackground`, not `extractRenderState`: `ctx.drawString`, `drawWordWrap`, `renderOutline`, `renderItem`, a `pose()` stack with `pushPose` and a z of 400 where `main` calls `nextStratum`, and `Screen.setTooltipForNextRenderPass` in place of `setTooltipForNextFrame`. 1.21.1's `Screen.render` draws the background before the widgets, so panels and cards that `main` draws before `super.extractRenderState` go at the end of `renderBackground`. `NameDialogScreen.frame` draws the parent, then pushes the pose to z 400 and leaves it pushed for its caller to pop after `super.render`.
- Screens and widgets take 1.21.1's plain input arguments, such as `keyPressed(int key, int scancode, int modifiers)` and `mouseClicked(double, double, int)`, and buttons `onPress()`. The game doesn't say whether a click is a double click, so `CurveScreen`, the mix and gradient choosers and the pattern library count their own. Nor does it say whether a key press repeats, so `NameDialogScreen.Held` tracks the selection keys held since a dialog opened. Key checks such as `isConfirmation()` become `InputConstants` key codes, and the narrator's `saySystemNow` becomes `sayNow`. 1.21.1's buttons draw their background only with their text, so `CurveScreen`'s cogwheel, tabs and icon buttons draw the game's button sprites themselves. `CycleButton.builder(names).withValues(values).withInitialValue(v)` replaces `builder(names, v)`, in that order, because 1.21.1 looks the initial value up in the values when it is set. 1.21.1's `EditBox` has no edit mode, so a field reached by arrow keys takes typing at once and Enter submits from it. The key category is a translation key, `CurveGenClient.CATEGORY`. `minecraft.setScreen` and `minecraft.screen` replace `minecraft.gui`'s.
- Names: `ResourceLocation` for `Identifier`, `BuiltInRegistries.BLOCK.get` for `getValue`, and a block model is a `BakedModel` whose quads `ClientPlatform.quads` reads. `Direction.fromDelta` stands in for `main`'s `Direction.getNearest` with a fallback.
- 1.21.1's `NativeImage` keeps pixels as ABGR (`getPixelRGBA`, `setPixelRGBA`, `fillRect`). Go through `client/Pixels`, which takes and returns ARGB, and `DynamicTexture` takes only the image.
- World drawing has no submit collector. `Editor.render` and `Capture.render` take the pose stack and camera position after entities and queue their geometry with `Hologram.submit`, and `Hologram.drawAfterWater` draws what goes over water: Fabric from `WorldRenderEvents.AFTER_ENTITIES` and `AFTER_TRANSLUCENT`, NeoForge from `RenderLevelStageEvent`'s `AFTER_ENTITIES` and `AFTER_TRIPWIRE_BLOCKS`. `Hologram.Types` builds the hologram's own quad render types. The HUD comes from Fabric's `HudRenderCallback` and NeoForge's `RegisterGuiLayersEvent`, and both check `options.hideGui`. Fabric's mouse hook is `MouseHandler.onPress`.
- Chroma Studio's Fabric jar for 1.21.1 carries intermediary names, so Fabric depends on it with `modCompileOnly` and `modLocalRuntime`; NeoForge's has Mojang names and uses `compileOnly`. Both read the Ivy pattern `[revision]+mc1.21.1/...`, the GitHub release `1.2.0+mc1.21.1`.
- `LangTest` injects a language of its own, because 1.21.1's default one is private. 1.21.1's Gson has no `Strictness`, so `TranslationResourcesTest` reads strictly with `setLenient(false)`.
- Placement: 1.21.1 has no flag that also skips a block's own placing effects, so sand restored in an earlier batch than its support can still fall, and its `/setblock` has no `strict` mode, so the fallback's undo updates neighbours as it goes and a block restored before its support can break.
- `.github/` is `main`'s, because the release runs `main`'s copy. `build.yml` sets up Java 21 and compiles against this line's newer Fabric API and NeoForge, and `test_release.py` expects `release-java.sh` to read Java 21 here.

## Branch workflow

Open feature, fix and documentation PRs against `main`. Prepare the 26.4 version and changelog there, then cut `release/26.4-<version>` from the tested commit and open one promotion PR against `26.4/stable`. Keep that branch at the chosen version as development continues on `main`. Use a merge commit for promotions so stable retains the ancestry needed for the next release. Feature PRs may be squashed.

To resolve a promotion conflict, merge `origin/26.4/stable` into the release branch, preserve the intended release contents and rerun the checks. Bring release fixes back to `main`. Hotfixes may target stable when they must ship before the next promotion. Bring those fixes back too.

Port a tested release to each older line as one commit on top of that release, then open a PR to the line's stable branch and merge it with a merge commit. The older lines are `1.21.1/stable` for Minecraft 1.21 and 1.21.1, `1.21.11/stable`, `26.2/stable` and `26.3/stable`. Use the same process for 26.4 once `main` moves to a newer line. Keep the retired `1.21.x/stable` as history.

## Releasing

Only `*/stable` branches publish. Keep `RELEASE_MAIN` unset here. Chroma Studio shares the release workflows and scripts but publishes from `main`. Apply changes to those files in both repositories.

`.github/workflows/actions.lock` pins every action to a commit. After changing which actions a workflow uses, run `gh actions-lock --no-narrow` or GitHub refuses the run. `gh extension install github/gh-actions-lock` adds the command.

1. Bump `mod_version` in `gradle.properties` and add `# <version>` at the top of `CHANGELOG.md`. Use `-beta.1` or `-alpha.1` for prereleases. Prepare current releases on `main` and older releases in a PR to their stable branch.
2. After the release PR merges and stable's checks pass, run `gh workflow run release.yml --ref main -f branches=1.21.1/stable -f dry_run=true`. It builds this branch with Java 21. Check the summary's jars and notes, then run it again without `dry_run`.

The changelog supplies the notes for Modrinth, CurseForge and GitHub. Start with a short paragraph for players. Under `## Features` and `## Fixes`, give each player-facing PR one bullet ending in its number, such as `(#21)`. Omit CI, refactors and docs.

For a partial failure, retry failed jobs or start a fresh run. If the CurseForge upload or receipt failed, check the files page first. A jar can have uploaded before its receipt was saved. Delete the corresponding `curseforge-<jar-version>` artifact only to upload a jar again.
