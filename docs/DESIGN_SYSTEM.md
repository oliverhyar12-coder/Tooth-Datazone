# Tooth Data Zone design system

The app uses its own native Compose design system. The supplied Figma document presents the Doct web kit as flattened light and dark preview images. Its side navigation, individual category tiles and separation of practice activity informed this milestone. Tooth Data Zone uses its existing branding, type and icons, plus its own clinical layout, status colors and workflows. The UI draws text, icons, charts and controls from structured app data. Figma preview images are reference material only.

## Gold theme and viewport

The light mode pairs ivory with white panels and dark gold controls. Dark mode uses charcoal panels with light gold controls. Finance and odontogram status colors retain their semantic meaning. Main workspaces fill the safe content area. Settings group into columns on wide windows and retain a single scrollable column on small windows. Editors keep a readable line length and small phones show the full week grid without horizontal scrolling.

## Tokens and components

- `Theme.kt` defines light and dark Material color schemes, Manrope headings, body and label sizes, and 8, 12, 16 and 22 dp shape roles.
- `ClinicDesign.kt` defines the four dashboard metric tints, responsive breakpoints, insets and minimum control height.
- `GlassCard` provides a solid surface with a thin outline. This replaces multiple alpha layers on frequently redrawn content. Floating phone navigation and supported dialog effects retain their existing glass treatments.
- `PrimaryAction`, `GlassTextField` and `GlassDialog` share the theme and preserve press feedback, field errors, focus, protected windows and keyboard handling.
- Existing patient avatars use initials from local patient names. Icons are the bundled vector resources. Dashboard figures and finance charts read live local data.
- Metric meaning comes from labels and icons. Chart values have spoken descriptions and separate previous and next interval buttons. Physical-device TalkBack and large-font acceptance are separate from the host layout tests.

## Small windows and accessibility

The dental board wraps controls when they cannot share a row. The 2D and 3D views share a zoom toolbar with separate camera state and reset labels. Chart height accommodates narrow windows and larger text. A wide window with less than 380 dp of usable chart height uses the scrollable layout. A 3D pick is valid only for its matching render size and current view.

Shared modal content scrolls on short screens. Use descriptive state and action labels on expandable controls and selected items. Test effective touch bounds in Compose, including the padding Material supplies around icons. Verify focus order, spoken labels and text scaling with TalkBack on a device before a pilot.

## Adaptive behavior

| Area | Behavior |
| --- | --- |
| Main navigation | Compact sidebar at 600 dp, or at 510 dp in a short landscape window. Expanded sidebar at 1000 dp. The patient workspace reserves a compact rail until 1200 dp to leave room for its two panes. Phone navigation supports taps and swipes. |
| Dashboard metrics | One, two or four columns at available content widths below 290 dp, from 290 dp and from 720 dp. Clinical and financial cards flow through the existing responsive sections. |
| Patient register | Directory and patient profile share the available content from 760 dp. Narrower windows navigate between them. |
| Odontogram | The full workspace uses three panes from 900 dp. History and tooth details remain reachable from the narrow workspace. |
| Appointments, finance and settings | Use shared theme components and content containers. Calendar and chart interactions are retained. |

When changing tokens, test light and dark themes, phone portrait, tablet portrait and landscape, narrow window resizing, keyboard access, long labels and large type. Use synthetic records for all visual comparisons.
