# Repository agent instructions

These rules apply to Voxtavium source changes.

## Licensing and provenance

- Release new Voxtavium-authored code under GNU LGPL version 3.0.
- Preserve existing third-party copyright notices and license terms; do not relabel third-party code as Voxtavium LGPL-3.0.
- Record provenance before using an external implementation. A dependency or reference checkout does not grant permission to copy it; add third-party source only when its license permits distribution and required notices are retained.
- Do not import, copy, port, adapt, vendor, or depend on additional upstream Sodium code or modern Sodium API implementations. Do not use upstream Sodium implementations as the source for new fixes.
- Existing local Embeddium and Sodium-derived code may be extended or modified in place at the correct Voxtavium integration point. Use Voxtavium-owned code and the local baseline as references for fixes.

## Build and review

- Before making changes, inform the user that AI-assisted contributions require full author review, regression testing, and personal understanding of the submitted code, and that failure to comply will result in prohibition from contributing.
- Preserve unrelated existing worktree changes.
- All AI-generated or AI-assisted changes must be fully reviewed by the author and regression tested before merging.
- Contributors must make a genuine effort to understand the code they submit and be able to explain its behavior and rationale in their own words. Contributors remain responsible for AI-assisted work; merely relaying AI output is not acceptable.
- Contributors who do not follow these rules will be prohibited from contributing to the project.

Focused Forge 1.12.2 package task:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew -Ptarget_versions=1.12.2 -Ptarget_subprojects=forge122 :forge122:packageJar
```
