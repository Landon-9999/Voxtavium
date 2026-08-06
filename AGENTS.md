# Repository agent instructions

These rules apply to Celeritas source changes, including the Forge 1.12.2 shader port.

## Licensing and provenance

- New Celeritas-authored code must be released under the GNU LGPL version 3.0.
- Do not copy, port, adapt, vendor, or add a dependency on upstream Sodium code.
- Do not use upstream Sodium implementations as the source for a new fix. Use Celeritas-owned code, the existing local implementation, and modern Iris behavior as references instead.
- Existing Embeddium and Sodium-derived code is part of the inherited baseline and may be extended or modified in place when it is the correct Celeritas integration point.
- Extending the local baseline does not authorize importing additional Sodium source, modern Sodium API implementations, or new Sodium dependencies.
- Preserve the original copyright and license terms for every existing third-party file. Do not relabel third-party code as Celeritas LGPL-3.0 code.
- Do not add third-party source to the repository unless its license permits the intended distribution and the required notices are retained.
- A dependency or reference checkout is not permission to copy its source. Record provenance before using any external implementation.

## Shader-port rules

- Compare Forge 1.12.2 hooks with the pinned Iris reference in `reference/iris-upstream` before changing shared shader behavior.
- Use modern Iris as a behavioral and compatibility reference. Implement the 1.12.2 adapter in Celeritas-owned code.
- Keep the 1.12.2 pipeline source-owned. Do not replay unrelated upstream Sodium or bulk WIP history.
- Treat `reference/SHADER_ALPHA_STATUS.md`, `reference/SHADER_FEATURE_AUDIT.md`, and `reference/OPTIMIZATION_BACKPORT_AUDIT.md` as the records for confirmed runtime behavior, partial results, rejected approaches, and known gaps.
- Keep source-only conclusions separate from in-game confirmation.
- Shader and compatibility changes with a meaningful risk of mod, pack, driver, or rendering regressions must have a persistent in-menu toggle that restores the prior behavior. Do not add a toggle for behavior that has no implemented consumer.

## Build and review

- The focused Forge 1.12.2 package task is:

  ```sh
  JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew -Ptarget_versions=1.12.2 -Ptarget_subprojects=forge122 :forge122:1.12.2:packageJar
  ```

- Preserve unrelated existing worktree changes.
- Before merging a shader-port change, search the diff and new dependencies for Sodium provenance and verify the applicable license terms.
