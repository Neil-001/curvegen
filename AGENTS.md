# Curve Generator

Curve Generator builds 2D and 3D shapes in Minecraft Java 26.3. It ships for Fabric and NeoForge and supports previews, in-world editing, painting, operator-only placement and Litematica export.

## Build

Use JDK 25 and run `./gradlew build` after every change. Javac warnings and Error Prone findings fail the build, and IDE warnings stay at zero. Use `_` for unused lambda and catch parameters. Use Minecraft's unobfuscated names.

- Run focused tests with `./gradlew :core:test --tests '<class>'`, or `:fabric:test` for tests that use the game or the client. Use `./gradlew :fabric:runClient` or `./gradlew :neoforge:runClient` for a dev client, and `runServer` for a dev server.
- `./gradlew spotlessApply` formats Java with Palantir's formatter and removes unused imports. `build` fails on unformatted code. `./gradlew checkstyle` checks the source rules. The root `build.gradle` lists the Error Prone checks that are off. Fix a new finding instead of adding its check to that list. `git config blame.ignoreRevsFile .git-blame-ignore-revs` hides the formatting commit from `git blame`. `-Xlint` skips `classfile` because those warnings are about the libraries' own class files.
- `fabric_version` and `neoforge_version` in `gradle.properties` are the oldest builds the jars accept, so raise them only when the code needs a newer one. The first NeoForge 26.4 build with `RegisterHudLayersEvent` is 26.4.0.6-beta. CI also compiles against newer builds.
- The exports in `org.gradle.jvmargs` let Error Prone run inside the Gradle daemon. Without them Gradle forks separate compiler JVMs and keeps them alive, which stalls an 8 GB machine.
- Keep `disableRecompilation` on in `neoforge/build.gradle`. Decompiling Minecraft starts a 4 GB JVM that stalls an 8 GB machine, and the build doesn't use the sources.
- Chroma Studio's jars come from its GitHub releases, which carry no Gradle metadata. Keep the `allVariants` rule in `fabric/build.gradle`, because Loom's lookup of mod metadata fails on a file without attributes.

## Minecraft 26.3

This is `26.3/stable`, a maintenance line. It gets each `main` release ported as one commit on top of its last release (see "Branch workflow"). The rest of this file is `main`'s, true of this branch too. Where 26.3 differs:

- Versions: Fabric API 0.160.6, Fabric Loader 0.19.5, NeoForge 26.3.0.0-beta, Mod Menu 21.0.0, Loom 1.18.2 with Gradle 9.8, and Chroma Studio's `1.2.0+mc26.3` release (the Ivy pattern in both `build.gradle` files names this line's tag). Loom 1.18 reads the Ivy jar without the component rule 26.4's Loom needs.
- Screens and widgets render with `(GuiGraphicsExtractor, mouseX, mouseY, partialTick)`, and HUD layers with `(GuiGraphicsExtractor, DeltaTracker)`. A dialog draws its parent with the mouse at `-1, -1`. `GuiGraphicsExtractor` has no `mouseX()`, so helpers that show a tooltip, such as `NameDialogScreen.frame` and `ConfirmDialogScreen.Row`, take the mouse as parameters.
- Widgets expose `visible` instead of `isVisible()`, `FormattedText.getString()` takes no length, and an `EditBox` tooltip hook gets the mouse as parameters. `AbstractWidget` has no `isHighlighted()`: test `getLastInputType()` and use `isHovered()` for the mouse or `isFocused()` for the keyboard.
- `KeyEvent` has no `repeat()`. Dialogs that ignore a held Enter or Space use `HeldKeys`, which counts a selection key as held if it was down when the dialog opened.
- Previews draw into a `DynamicTexture` registered with the texture manager, and blit with `RenderPipelines.GUI_TEXTURED`.
- NeoForge registers the HUD layer through `RegisterGuiLayersEvent`. The camera's fluid comes from `getFluidInCamera`, and the water check uses `FluidTags.WATER`.

To port the next `main` release: branch from `origin/26.3/stable`, apply `git diff <previous>+mc26.4 <release commit>` with `git apply --3way --exclude='*/ImageTexture.java'`, keep this line's versions in `gradle.properties`, `fabric.mod.json`, `neoforge.mods.toml`, `build.yml` and the changelog's version lines, and turn new uses of the APIs above back into their 26.3 forms. This line has no `ImageTexture`, because its previews use `DynamicTexture`. Where a screen conflicts only over these forms, take `main`'s file and convert it. Afterwards, every line of `git diff <release commit> HEAD -- '*.java'` should be one of these conversions.

## Boundaries

- Read a package's `AGENTS.md` before editing it. Record decisions and reasons the code can't show. Java and Gradle files have no comments, Javadoc included. Checkstyle enforces that and fails a source tree that names a package the rules below keep out of it.
- Put logic that needs nothing from the game in the `core` module. It compiles without Minecraft, NullAway checks its nulls, and both loaders copy its classes into their jars.
- Both loaders compile the shared `src/main` and `src/client` trees. Keep client classes out of common code and loader imports in their own source trees. Shared client code uses `ClientPlatform`. Update both loaders when changing it or adding a hook.
- Keep optional Mod Menu references in `ModMenuIntegration` and Chroma Studio references in `ChromaBridge`. Use `-PwithChroma` to add Chroma Studio to a dev client.
- Keep the 2D and 3D solvers independent. `Settle2D` uses `Solver3.settle` only after a 2D solve to settle around pattern holes. Run `GameRules2Test` after changes to `Settle2D`, 2D block states or `Solver3`'s game rules. Run `GameRules3Test` after changes to `Pieces3` or `Solver3`'s game rules. The [core guide](core/src/main/java/dev/curvegen/core/AGENTS.md) covers refinement and new 3D shapes.
- Paint reuses the last solve unless it changes the solver input `fullConnects`. Holes open after the solve and settle their neighbours. Placement leaves the holes alone. See the [paint guide](core/src/main/java/dev/curvegen/core/paint/AGENTS.md).
- Route external hologram edits through `Editor.edit(group, change)`. See the [editor guide](src/client/java/dev/curvegen/client/edit/AGENTS.md) for snapshots and background work.
- Read [the listing guide](listing/README.md) before changing listing files. Regenerate the CurseForge HTML after editing the description. Rerun `listing/art/render.py` after changing either solver or the 3D preview drawing, and inspect the resulting image diff.

## UI and tests

- Grey out inapplicable controls and explain why in a tooltip. Use plain, sentence case copy. Pair an input with its action as “Enter to confirm” or “Esc to cancel”, not “Esc cancels”. Use translation keys for player-facing text.
- Use `ControlScreen`'s controls for options and numeric input. Size buttons with `tw(...)` and the fitting loops in `CurveScreen.init`. The UI must fit at 427 pixels wide, as at 1280×720 with GUI scale 3. Make room within the layout for new controls.
- Test new core logic. Keep reference values unless the intended output changes. For a visual fix, check that other cases still render as before. `SilhouetteTest` compares pixels across pieces.

## Branch workflow

Open feature, fix and documentation PRs against `main`. Prepare the 26.4 version and changelog there, then cut `release/26.4-<version>` from the tested commit and open one promotion PR against `26.4/stable`. Keep that branch at the chosen version as development continues on `main`. Use a merge commit for promotions so stable retains the ancestry needed for the next release. Feature PRs may be squashed.

To resolve a promotion conflict, merge `origin/26.4/stable` into the release branch, preserve the intended release contents and rerun the checks. Bring release fixes back to `main`. Hotfixes may target stable when they must ship before the next promotion. Bring those fixes back too.

Port a tested release to each older line as one commit on top of that release, then open a PR to the line's stable branch and merge it with a merge commit. The older lines are `1.21.1/stable` for Minecraft 1.21 and 1.21.1, `1.21.11/stable`, `26.2/stable` and `26.3/stable`. Use the same process for 26.4 once `main` moves to a newer line. Keep the retired `1.21.x/stable` as history.

## Releasing

Only `*/stable` branches publish. Keep `RELEASE_MAIN` unset here. Chroma Studio shares the release workflows and scripts but publishes from `main`. Apply changes to those files in both repositories.

`.github/workflows/actions.lock` pins every action to a commit. After changing which actions a workflow uses, run `gh actions-lock --no-narrow` or GitHub refuses the run. `gh extension install github/gh-actions-lock` adds the command.

1. Bump `mod_version` in `gradle.properties` and add `# <version>` at the top of `CHANGELOG.md`. Use `-beta.1` or `-alpha.1` for prereleases. Prepare current releases on `main` and older releases in a PR to their stable branch.
2. After the release PR merges and stable's checks pass, run `gh workflow run release.yml --ref main -f branches=26.3/stable -f dry_run=true`. Check the summary's jars and notes, then run it again without `dry_run`.
3. If the description or gallery changed, follow the [listing release steps](listing/README.md).

The changelog supplies the notes for Modrinth, CurseForge and GitHub. Start with a short paragraph for players. Under `## Features` and `## Fixes`, give each player-facing PR one bullet ending in its number, such as `(#21)`. Omit CI, refactors and docs.

For a partial failure, retry failed jobs or start a fresh run. If the CurseForge upload or receipt failed, check the files page first. A jar can have uploaded before its receipt was saved. Delete the corresponding `curseforge-<jar-version>` artifact only to upload a jar again.
