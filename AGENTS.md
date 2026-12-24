# Curve Generator

Curve Generator builds 2D and 3D shapes in Minecraft Java 1.21.11. It ships for Fabric and NeoForge and supports previews, in-world editing, painting, operator-only placement and Litematica export. This branch is ported from `main`.

## Build

Use JDK 21 or newer. The code compiles for Java 21. Run `./gradlew build` after every change. Javac warnings and Error Prone findings fail the build, and IDE warnings stay at zero. Java 21 has no unnamed `_` variables, so call an unused catch parameter `ignored` and an unused lambda parameter `unused`.

- Run focused tests with `./gradlew :core:test --tests '<class>'`, or `:fabric:test` for tests that use the game or the client. Use `./gradlew :fabric:runClient` or `./gradlew :neoforge:runClient` for a dev client, and `runServer` for a dev server.
- `./gradlew spotlessApply` formats Java with Palantir's formatter and removes unused imports. `build` fails on unformatted code. `./gradlew checkstyle` checks the source rules. The root `build.gradle` lists the Error Prone checks that are off. Fix a new finding instead of adding its check to that list. `git config blame.ignoreRevsFile .git-blame-ignore-revs` hides the formatting commit from `git blame`. `-Xlint` skips `classfile` because those warnings are about the libraries' own class files.
- `fabric_version` and `neoforge_version` in `gradle.properties` are the oldest builds the jars accept, so raise them only when the code needs a newer one. The first NeoForge 26.4 build with `RegisterHudLayersEvent` is 26.4.0.6-beta. CI also compiles against newer builds.
- The exports in `org.gradle.jvmargs` let Error Prone run inside the Gradle daemon. Without them Gradle forks separate compiler JVMs and keeps them alive, which stalls an 8 GB machine.
- Keep `disableRecompilation` on in `neoforge/build.gradle`. Decompiling Minecraft starts a 4 GB JVM that stalls an 8 GB machine, and the build doesn't use the sources.
- Chroma Studio's jars come from its GitHub releases, which carry no Gradle metadata. Keep the `allVariants` rule in `fabric/build.gradle`, because Loom's lookup of mod metadata fails on a file without attributes.

Both jars target 1.21.11 only. Minecraft 1.21.11 is obfuscated: use Mojang's names, which Fabric's `fabric-loom-remap` plugin maps with `loom.officialMojangMappings()` and remaps the jar from, and which NeoForge runs on as they are. On Fabric, other mods are `modCompileOnly` and `modLocalRuntime`, so Loom remaps their jars. Builds use the minimum supported Fabric API and NeoForge versions. CI also compiles against newer ones.

## Boundaries

- Read a package's `AGENTS.md` before editing it. Record decisions and reasons the code can't show. Java and Gradle files have no comments, Javadoc included. Checkstyle enforces that and fails a source tree that names a package the rules below keep out of it.
- Put logic that needs nothing from the game in the `core` module. It compiles without Minecraft, NullAway checks its nulls, and both loaders copy its classes into their jars.
- Both loaders compile the shared `src/main` and `src/client` trees. Keep client classes out of common code and loader imports in their own source trees. Shared client code uses `ClientPlatform`. Update both loaders when changing it or adding a hook.
- Keep optional Mod Menu references in `ModMenuIntegration` and Chroma Studio references in `ChromaBridge`. Both loaders compile against `chromastudio_version` from its GitHub releases tagged `+mc1.21.11`. Use `-PwithChroma` to add Chroma Studio to a dev client.
- Keep the 2D and 3D solvers independent. `Settle2D` uses `Solver3.settle` only after a 2D solve to settle around pattern holes. Run `GameRules2Test` after changes to `Settle2D`, 2D block states or `Solver3`'s game rules. Run `GameRules3Test` after changes to `Pieces3` or `Solver3`'s game rules. The [core guide](core/src/main/java/dev/curvegen/core/AGENTS.md) covers refinement and new 3D shapes.
- Paint reuses the last solve unless it changes the solver input `fullConnects`. Holes open after the solve and settle their neighbours. Placement leaves the holes alone. See the [paint guide](core/src/main/java/dev/curvegen/core/paint/AGENTS.md).
- Route external hologram edits through `Editor.edit(group, change)`. See the [editor guide](src/client/java/dev/curvegen/client/edit/AGENTS.md) for snapshots and background work.
- Read [the listing guide](listing/README.md) before changing listing files. Regenerate the CurseForge HTML after editing the description. The listing is `main`'s: this branch carries a copy and never publishes it.

## UI and tests

- Grey out inapplicable controls and explain why in a tooltip. Use plain, sentence case copy. Pair an input with its action as “Enter to confirm” or “Esc to cancel”, not “Esc cancels”. Use translation keys for player-facing text.
- Use `ControlScreen`'s controls for options and numeric input. Size buttons with `tw(...)` and the fitting loops in `CurveScreen.init`. The UI must fit at 427 pixels wide, as at 1280×720 with GUI scale 3. Make room within the layout for new controls.
- Test new core logic. Keep reference values unless the intended output changes. For a visual fix, check that other cases still render as before. `SilhouetteTest` compares pixels across pieces.

## How 1.21.11 differs from `main`

`main` is on Minecraft 26.4 since 3.0.1, and the list below maps from 26.3's names. In 26.4, screens' `extract…` methods take only the `GuiGraphicsExtractor` and read the mouse and tick from it (`mouseX()`, `partialTicks()`, `extractWithoutMouse`), previews draw into an `ImageTexture` and blit with `GuiPipeline.TEXTURED`, the camera's fluid is `getFogType()`, the water check is `getFogType() == FogType.WATER`, and NeoForge's HUD layer uses `RegisterHudLayersEvent`. Turn new uses of those into this line's forms too.

The shared code is `main`'s with these changes, and a port keeps them:

- Screens and HUD: `GuiGraphics` instead of `GuiGraphicsExtractor`, with `render`, `renderBackground`, `renderContents` and `renderDefaultSprite` for the `extract…` methods, and `drawString`, `drawWordWrap`, `drawCenteredString`, `renderOutline` and `renderItem` for `text`, `textWithWordWrap`, `centeredText`, `outline` and `item`.
- `minecraft.setScreen`, `mc.screen` and `mc.getOverlay()` for `mc.gui.setScreen`, `mc.gui.screen()` and `mc.gui.overlay()`; `gameRenderer.getMainCamera()`; `options.hideGui` for `gui.hud.isHidden()`; `mc.gui.setOverlayMessage` for `gui.hud.setOverlayMessage`; `displayClientMessage(…, true)` for the server's overlay messages.
- Keys are `InputConstants.Type.KEYSYM`. A key bound by scancode can't be polled, so `StepHold`, `InputScreen` and `RadialScreen` go by key releases for those.
- Helpers that 26.4 hands only the graphics take the mouse position too, such as `NameDialogScreen.frame` and `ConfirmDialogScreen.Row`. `frame` draws the parent screen with the mouse at (-1, -1) where 26.4 uses `extractWithoutMouse`.
- 1.21.11's `KeyEvent` can't tell a repeat from a press, so the dialogs use `SelectionRepeats` for `event.repeat() && event.isSelection()`. It counts a selection key that is down when the dialog opens, or that was pressed and not yet released, as repeating. 26.4's `EditBox` also takes the first Enter after arrow keys reach it, to start editing. `ArrowFocus` does that for `NameDialogScreen`'s field and `PresetsScreen`'s search box.
- 1.21.11's widgets have no `extractTooltipForNextRenderPass` to override. `InputScreen` sets its positioned field tooltip after `super.render`, replacing the vanilla one, while the field is hovered or focused from the keyboard. `RadialScreen` hands its key to `InputScreen.ignoring` only while the key is still down, because a scancode key can't be polled for its release.
- Block models: `BlockModelPart`, `getBlockModelShaper().getBlockModel`, `BakedQuad.sprite()` and `ClientPlatform.particleIcon` in `ColorIndex`; tints from `BlockColors.getColor`. NeoForge's world-aware model methods get `EmptyBlockAndTintGetter.INSTANCE`.
- 1.21.11's `SubmitNodeCollector` has no phase after translucent terrain, and NeoForge has no event that hands it over. So `Editor.render(poseStack, camera)` runs after entities (Fabric's `WorldRenderEvents.AFTER_ENTITIES`, NeoForge's `RenderLevelStageEvent.AfterEntities`), queues everything with `Hologram.submit` and draws what goes under the water at once, and `Hologram.drawAfterWater` draws the rest at the end of the main pass (`END_MAIN`, `AfterTripwireBlocks`). With improved transparency, water draws into its own target, so the after-water part draws into that target (`Hologram.overWater`). `Capture.render` doesn't have a hook of its own: `Editor.render` calls it, so its outline goes in the same queues.
- 1.21.11 keeps the field of view to itself, so `Editor.halfViewHeight` works it out from a projected point, and `Capture` uses the same.
- Fabric registers the payload with `PayloadTypeRegistry.playC2S()`.
- `CurveGen` and the client tell the player with `displayClientMessage(…, true)`. `LangTest` and `PresetDataTest` inject a language of their own, because 1.21.11's default one is private.
- `.github/` is `main`'s, because the release runs `main`'s copy. `build.yml` sets up Java 21 and compiles against this line's newer Fabric API and NeoForge, and `test_release.py` expects `release-java.sh` to read Java 21 here.

Every block that bundled patterns and tests name exists in 1.21.11. `GameRules2Test`, `GameRules3Test`, `BlockChoicesTest` and `PaintBlocksTest` run against 1.21.11's own blocks.

### Porting a `main` release

Apply `main`'s diff between the two releases as a three-way merge onto this branch, for example `git diff <old> <new> | git apply -3`. Most conflicts are comments `main` removed next to code this branch changed: keep this branch's code and drop the comment. Take `main`'s `.github/` with the changes above, rename the API names above in every changed Java file, replace each `_` parameter, build, and fix what's left. Run the tests and a client on both loaders, with Chroma Studio and without.

## Branch workflow

Open feature, fix and documentation PRs against `main`. Prepare the 26.4 version and changelog there, then cut `release/26.4-<version>` from the tested commit and open one promotion PR against `26.4/stable`. Keep that branch at the chosen version as development continues on `main`. Use a merge commit for promotions so stable retains the ancestry needed for the next release. Feature PRs may be squashed.

To resolve a promotion conflict, merge `origin/26.4/stable` into the release branch, preserve the intended release contents and rerun the checks. Bring release fixes back to `main`. Hotfixes may target stable when they must ship before the next promotion. Bring those fixes back too.

Port a tested release to each older line as one commit on top of that release, then open a PR to the line's stable branch and merge it with a merge commit. The older lines are `1.21.1/stable` for Minecraft 1.21 and 1.21.1, `1.21.11/stable`, `26.2/stable` and `26.3/stable`. Use the same process for 26.4 once `main` moves to a newer line. Keep the retired `1.21.x/stable` as history.

## Releasing

Only `*/stable` branches publish. Keep `RELEASE_MAIN` unset here. Chroma Studio shares the release workflows and scripts but publishes from `main`. Apply changes to those files in both repositories.

`.github/workflows/actions.lock` pins every action to a commit. After changing which actions a workflow uses, run `gh actions-lock --no-narrow` or GitHub refuses the run. `gh extension install github/gh-actions-lock` adds the command.

1. Bump `mod_version` in `gradle.properties` and add `# <version>` at the top of `CHANGELOG.md`. Use `-beta.1` or `-alpha.1` for prereleases. Prepare current releases on `main` and older releases in a PR to their stable branch.
2. After the release PR merges and stable's checks pass, run `gh workflow run release.yml --ref main -f branches=1.21.11/stable -f dry_run=true`. It builds this branch with Java 21. Check the summary's jars and notes, then run it again without `dry_run`.

The changelog supplies the notes for Modrinth, CurseForge and GitHub. Start with a short paragraph for players. Under `## Features` and `## Fixes`, give each player-facing PR one bullet ending in its number, such as `(#21)`. Omit CI, refactors and docs.

For a partial failure, retry failed jobs or start a fresh run. If the CurseForge upload or receipt failed, check the files page first. A jar can have uploaded before its receipt was saved. Delete the corresponding `curseforge-<jar-version>` artifact only to upload a jar again.
