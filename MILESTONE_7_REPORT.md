# Milestone 7 · Adaptive Compose redesign

Tooth Data Zone by Data Zone · Android 8.0+ · 1.0.0-rc.2 · Android version code 9

## Figma fidelity

The supplied [Figma document](https://www.figma.com/design/gmfaERo32uWpgaGgeXdYai) contains a cover, an introduction and flattened light and dark web-kit previews. Figma context for the light dashboard (`2:141`) and dark consultation dialog (`2:165`) returned individual raster images. That source does not expose editable controls, font styles, token variables, prototype states or separate photo/icon assets. The visual comparison is therefore qualitative.

The Compose redesign uses the preview’s clear left navigation, separate colored metrics and structured dashboard panels. It adapts those ideas with the Tooth Data Zone name, existing dental glyphs, initials derived from local patient records, an original muted palette and adaptive native forms. It keeps existing charting, patient, security and financial workflows. There are no Figma assets, screenshots or hosted design files bundled into the app.

| Screen or area | Changes |
| --- | --- |
| Dashboard | Adaptive metric tiles, grouped appointment panels and responsive finance sections. Figures come from existing Room flows. |
| Navigation | Docked navy tablet navigation, an explicit compact sidebar width and the existing swipeable phone bar. Data entry and chart views retain dedicated space. |
| Patient directory and profile | Split view at an earlier content-width breakpoint, shared field and surface styling, existing live register and profile controls. |
| Odontogram and treatments | Existing interactive teeth, comparison and treatment tools within the themed workspace, with a visually separated examination pane on tablets. |
| Appointments, income, expenses and reports | Shared palette and controls. Cash-flow chart bars avoid per-frame gradients and can be navigated with interval buttons. |
| Setup, authentication, settings, backup and restore | Shared surfaces, fields, actions and protected dialogs, preserving the existing enrollment, authentication and recovery paths. |

## Architecture and data

The changes are confined to Compose presentation, version metadata, tests and documentation. Room remains at schema 6. The database files, SQLCipher setup, signing configuration, clinic permissions policy and recovery format are compatible with the preceding candidate. The evaluation package can be installed separately for fictional records. The normal debug package requires the original matching certificate for an in-place update.

The four dashboard metric text/background pairs measure at least 6.21:1 in light mode and 8.30:1 in dark mode using the WCAG sRGB formula. This checks the specific token pairs. Hardware frame pacing, full TalkBack traversal, live biometric enrollment and physical tablet acceptance require device testing. See [the design system](docs/DESIGN_SYSTEM.md) and [installation and recovery](docs/RELEASE.md).

## Validation

- Built and checked the regular debug and standalone evaluation APKs. Both packages retain their prior package IDs and their matching workspace certificates. Reviewed the packaged version metadata and verified the SHA-256 download checksums.
- The final run passed 62 Android host tests, including 19 Compose tests, and 19 domain tests. The suites include phone/tablet navigation, chart interactions, recovery and protected export, offline persistence, migration fixtures and a 10,000-patient register. The earlier mixed-source run missed the final chart controls and encountered a Compose test-runner layout exception. Both affected tests passed in the final-source suite.
- Android lint reported zero errors. The debug variant reported five tooling and dependency update notices. The evaluation variant reported no issues.
- Reviewed synthetic light tablet landscape, dark tablet portrait, dark phone and three-pane chart renders. No physical Android device was attached.
