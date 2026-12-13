---
name: ui-layout
description: Apply reproducible beUI Motion-inspired layout, typography, interaction, accessibility, responsive design and verification techniques to Heartbeat Lab Compose Desktop screens and components. Use for UI design, implementation, visual refinement and interaction fixes.
---

# UI Layout and Motion

## Purpose

Create polished, predictable desktop interfaces that preserve the product's existing behavior. Use Aurora as the visual foundation and https://beui.dev/components/motion as a reference for restrained motion, clear feedback and spatial continuity.

The numerical values below are implementation starting points for Compose Desktop. They are not claimed measurements of the reference website. Prefer approved Figma values and existing Aurora tokens whenever available.

## 1. Establish the implementation scope

1. Read the user's requested outcome, permitted files and verification constraints.
2. Review the affected Figma specification through the official Figma MCP according to the repository instructions. Reuse an already reviewed and applicable specification when its context is available. If the required design is unavailable, follow the repository's access instructions before editing UI.
3. Inspect the current composables, their callers, state, callbacks, theme tokens and reusable components.
4. Identify the primary task, secondary actions, editable values, dependent controls and navigation.
5. Record which behaviors must survive the visual changes. Include cancellation, loading, errors, disabled states and keyboard interaction where applicable.
6. Preserve existing user changes. Keep edits inside the authorized scope.

When the user requests implementation, make the changes directly in the application. Do not rewrite this skill, AGENTS.md or other agent settings as part of an implementation task.

## 2. Establish visual hierarchy

Before editing, identify the first thing the user needs to recognize, the next decision and the most frequent action. Reflect that order in the layout.

- Keep related controls close together and separate independent groups with additional space.
- Give each group one clear visual anchor, usually a label, value or heading.
- Align text baselines, control centers and shared edges across adjacent groups.
- Reserve strong accent colors for active selections, focus and primary actions.
- Prefer one coherent surface with deliberate spacing. Introduce borders and containers only when they clarify grouping or interaction.
- Avoid repeated cards, decorative gradients, excessive shadows, redundant badges and explanatory text that repeats visible labels.
- Keep existing product vocabulary and localization conventions.

### Starting dimensions

| Element | Starting value |
| --- | --- |
| Base spacing unit | 4 dp |
| Icon to label | 6–8 dp |
| Closely related controls | 8 dp |
| Related control groups | 12–16 dp |
| Independent sections | 20–24 dp |
| Desktop horizontal padding | 20–24 dp |
| Compact horizontal padding | 12–16 dp |
| Standard control height | 36–40 dp |
| Compact icon action target | 32–36 dp |
| Standard icon size | 16–20 dp |
| Control corner radius | 8–12 dp |
| Focus outline | 2 dp |

Use the nearest Aurora token. Keep the number of distinct spacing and radius values small. Preserve larger interaction targets when required by the design system or target platform.

## 3. Typography and content

Use existing Aurora text styles before creating local overrides.

| Role | Starting size | Line height | Weight |
| --- | --- | --- | --- |
| Screen title | 20–24 sp | 26–32 sp | Semibold |
| Section or profile title | 14–16 sp | 20–24 sp | Medium or semibold |
| Selected value | 14 sp | 20 sp | Medium |
| Supporting label | 12–13 sp | 16–18 sp | Regular or medium |
| Action label | 13–14 sp | 18–20 sp | Medium |

- Prefer hierarchy through size, weight and spacing before introducing another color.
- Keep selected values readable at a glance.
- Use short, specific labels that describe the action or parameter.
- Preserve meaningful distinctions between similar controls through visible labels and semantics.
- Allow sufficient line height for Cyrillic, diacritics and mixed-language model names.
- Avoid fixed text heights that clip glyphs at increased font scales.
- Apply ellipsis only to genuinely variable content. Provide a reliable way to inspect the complete value through the selector, tooltip or detail view.
- Keep essential action labels and distinguishing profile names visible.

## 4. Compose Desktop layout

Build the smallest composable hierarchy that communicates the intended grouping.

- Use `Row`, `Column`, `Box` and `Arrangement.spacedBy` for predictable alignment.
- Use `Modifier.weight` for flexible content and reserve bounded space for essential actions.
- Apply `widthIn`, `heightIn` and `sizeIn` where actual content constraints require them.
- Use `BoxWithConstraints` or an existing adaptive layout abstraction when composition must change with available width.
- Base layout decisions on the available component width in dp. Avoid assumptions about the physical monitor or window pixels.
- Keep state outside adaptive branches so resizing preserves selection, editing drafts and focus where possible.
- Avoid measuring every child repeatedly or introducing unnecessary intrinsic measurement in frequently recomposed UI.
- Reuse existing icons, theme colors, menus, tooltips, text fields and button components.
- Preserve the current Store, Decompose and typed action boundaries. Keep transient visual state local when appropriate.

### Responsive procedure

1. Determine the minimum useful width of each essential control, including its label, selected value, icon and internal padding.
2. Add group gaps and container padding to obtain the width required by the expanded composition.
3. At smaller widths, reduce nonessential spacing within the approved scale.
4. Let variable text consume the remaining space and keep essential buttons reachable.
5. Switch to a compact arrangement before controls overlap or become unusable. Respect any explicitly approved row count and screen structure.
6. Use compact selectors with complete values available in their menus when inline values cannot fit.
7. Preserve accessible names and tooltips for compact icon actions.
8. If the minimum supported width cannot accommodate all content, provide deliberate overflow behavior without hiding primary actions or blocking navigation.

Test just above and below every layout transition. Resizing must not reset business state or submit an edit.

## 5. Motion inspired by beUI Motion

Use motion to communicate a state change, preserve spatial continuity or acknowledge an interaction. Every animation must have an identifiable trigger and a stable final state.

### Motion recipes

| Interaction | Duration | Property | Easing |
| --- | --- | --- | --- |
| Pointer hover | 100–140 ms | Background or border color | LinearOutSlowInEasing |
| Press | 70–100 ms | Surface color or scale to 0.985 | FastOutSlowInEasing |
| Release | 120–160 ms | Return to resting state | LinearOutSlowInEasing |
| Selection | 140–180 ms | Indicator position or surface color | FastOutSlowInEasing |
| Focus | 80–120 ms | Outline opacity or color | LinearOutSlowInEasing |
| Content replacement | 140–180 ms | Fade with optional 2–4 dp translation | FastOutSlowInEasing |
| Menu appearance | 140–180 ms | Fade and optional scale from 0.98 | LinearOutSlowInEasing |
| Menu dismissal | 90–130 ms | Fade | FastOutLinearInEasing |
| Inline expansion | 180–220 ms | Bounded size and opacity | FastOutSlowInEasing |

Apply these recipes selectively. Existing Aurora component behavior takes precedence. Avoid stacking custom transitions on a component that already animates the relevant state.

### Compose implementation

- Use `animateColorAsState` for a single changing surface, border or text color.
- Use `animateFloatAsState` for opacity, scale or a small rotation.
- Use `updateTransition` when multiple properties represent the same state transition.
- Use `AnimatedVisibility` for entering and leaving optional content.
- Use `AnimatedContent` for mutually exclusive content with stable identity and predictable bounds.
- Use `Modifier.graphicsLayer` for small visual transforms without changing measured layout.
- Use `animateContentSize` only when surrounding content is intended to move. Avoid it on the entire header when a selector value changes.
- Use `remember` for stable interaction sources and collect hover, press and focus states through the Compose APIs supported by the project.
- Provide meaningful animation labels where the installed Compose version supports them.
- Keep click handling and state updates immediate. Never wait for a decorative animation before dispatching an action.
- Let an interrupted transition continue from its current value. Avoid launching competing animation jobs on rapid clicks.
- Avoid perpetual decorative motion, large translations, bouncing controls and animated text reflow.

### Example of a restrained interactive surface

Adapt this pattern to the project's existing theme and interaction sources. The example assumes `reducedMotion`, `selected`, `hovered`, `restColor`, `hoverColor` and `selectedColor` are supplied by the surrounding UI.

```kotlin
val targetColor = when {
    selected -> selectedColor
    hovered -> hoverColor
    else -> restColor
}
val surfaceColor by animateColorAsState(
    targetValue = targetColor,
    animationSpec = if (reducedMotion) {
        snap()
    } else {
        tween(durationMillis = 140, easing = LinearOutSlowInEasing)
    },
    label = "Selector surface",
)
```

Connect the interaction source to the actual interactive element. Keep selection and keyboard focus visually distinguishable even when the pointer is elsewhere.

### Reduced motion

1. Find the project's accessibility or motion preference and use it consistently.
2. Respect the Compose animation duration scale supplied by the host when supported. Verify the actual project APIs and platform integration before relying on them.
3. When reduced motion is enabled, remove translation, scale, spring and size effects. Use `snap()` or direct target values for nonessential transitions.
4. Keep focus outlines, selected indicators and other meaningful feedback visible without animation.
5. Avoid adding a new settings system, platform dependency or domain preference outside the authorized scope.
6. If the current application cannot expose the requested preference within scope, implement the supported fallback and report the limitation accurately.

## 6. Interaction states

Design and verify the relevant states before considering a component complete.

| State | Expected behavior |
| --- | --- |
| Resting | The purpose and current value are apparent. |
| Hovered | The pointer target gains subtle feedback without moving neighboring controls. |
| Pressed | Feedback is immediate and returns reliably on release or cancellation. |
| Focused | A visible outline or equivalent indicator survives hover and selection. |
| Selected | The active option remains recognizable without relying solely on color. |
| Expanded | The active selector and its menu are visually connected. |
| Disabled | The control communicates unavailability and cannot dispatch an action. |
| Loading | Geometry remains stable and existing duplicate-action protection is preserved. |
| Empty | The next available action is clear. |
| Error | The failure is visible and existing recovery actions remain reachable. |
| Editing | The draft, confirmation and cancellation behavior are predictable. |

### Keyboard and pointer behavior

- Keep Tab and Shift+Tab traversal aligned with the visual reading order.
- Prefer standard Compose interactive components and their keyboard behavior.
- Support Enter or Space to activate focused buttons where appropriate.
- Let selectors support keyboard opening, option navigation, confirmation and Escape dismissal.
- Return focus to the originating control when a menu closes where supported.
- Avoid consuming keyboard events belonging to text input, menus or parent navigation.
- Handle a keyboard action once. Guard against duplicate handling across key-down and key-up events.
- Keep pointer targets generous and provide a meaningful accessible name for every icon-only action.
- Preserve role, selected state, enabled state, descriptions and other relevant semantics.
- Ensure that meaningful feedback does not depend on hover alone.

### Inline editing

- Keep a separate draft for an active edit when the existing architecture permits it.
- Initialize the draft from the current committed value when editing begins.
- Move keyboard focus into the editor on explicit entry.
- Confirm with Enter and dispatch the agreed action once.
- Cancel with Escape, restore the previously committed value and avoid dispatching a save.
- Preserve the agreed behavior for focus loss, validation errors and external state updates.
- Avoid resetting an active draft on unrelated recompositions.
- Restore a sensible focus target when editing ends.

## 7. Multiple related settings profiles

When a screen exposes multiple configurations, make the ownership of each setting apparent.

- Give each profile a visible, concise name describing its purpose.
- Present equivalent controls in the same order, with matching alignment and terminology.
- Show the currently selected engine, model and effort when these parameters exist.
- Bind each profile to its own existing state and typed actions.
- Preserve the existing rules for dependent choices when the engine or model changes.
- Keep menu expansion, interaction sources and editing state independent where necessary.
- Explicitly identify shared configuration through the profile title or a short label.
- Avoid creating extra independent settings for stages that share one configuration.
- Verify that changing any parameter in one profile leaves the other profile unchanged.

For a wizard header with two approved rows, keep project and experiment actions together in the first row, configuration profiles in the second row and step navigation below. Preserve this composition when it is part of the approved design.

## 8. Verification workflow

Use the available testing environment and respect the user's command restrictions. Do not modify tests to hide a regression.

### Layout matrix

Inspect the actual supported minimum width and representative widths such as 1440, 1024, 800 and 640 dp where applicable. These are exploratory sizes, not new product requirements.

- Normal and narrow windows.
- Just above and below responsive breakpoints.
- Short and long project names, experiment names and model identifiers.
- Cyrillic and mixed-language text.
- Default and increased font scales where supported.
- Light and dark themes where available.
- Normal and reduced motion.

Check alignment, clipping, accidental overlaps, unstable heights, unnecessary empty space, visible focus and reachability of key actions.

### Interaction matrix

1. Navigate through the complete area using only the keyboard.
2. Trigger every visible primary action and confirm its existing callback or state transition.
3. Enter editing, confirm a change, then repeat and cancel a change.
4. Open a selector, change a value, reopen it and dismiss it without changing the value.
5. Change dependent parameters and verify existing availability rules.
6. Change one profile and verify that the other remains unchanged.
7. Resize during editing and after changing selections.
8. Exercise rapid hover, press and selection changes for interrupted animations.
9. Inspect available loading, empty, disabled and error states.
10. Verify navigation and feedback after each relevant operation.

### Visual inspection

When the user permits running the application and the environment supports it, compare rendered screenshots against the approved Figma design. Inspect geometry, typography, control density, focus and interaction feedback. Use actual rendered behavior to refine the implementation.

An automated test pass does not establish visual quality. A screenshot does not establish keyboard or callback behavior. Record each type of evidence separately.

### Automated checks

- Use the exact verification command requested by the user when provided.
- Otherwise select the narrowest relevant existing test task and compile the affected target when permitted.
- Diagnose failures and correct regressions inside the authorized scope.
- Preserve existing tests, fixtures and assertions unless the user has authorized their modification.
- Distinguish build environment failures from verified application defects.

## 9. Completion criteria

Finish when the requested implementation is present, existing behavior is preserved and all permitted checks have been attempted.

Report the following concisely in the user's language.

- Actual changed source paths.
- Visible improvements and relevant interaction changes.
- Executed checks and their results.
- Visual or interactive checks that remain unverified.
- Specific environmental blockers or scope limitations, if any.

Do not claim Figma review, successful compilation, visual inspection, reduced-motion support or passing tests without evidence.
