# Sendrift design guide

Use this guide when changing the transfer workspace across Web, Android, Desktop, and iOS.
Keep the same transfer states and action names across platforms. Adapt navigation and input to the device.

## Where to make changes

The platform themes define exact colors, type scales, and component styles.
Change those values in code. Update this guide when a design rule or platform behavior changes.

| Platform | Theme and typography | Layout and motion |
| --- | --- | --- |
| Web | [Global styles](webApp/src/styles/global.css) | [Workspace styles](webApp/src/styles/workspace.css), [app page](webApp/src/pages/app.astro), [Compose Wasm UI](composeApp/src/commonMain/kotlin/id/sendrift/com/ui/SendriftApp.kt), [motion](webApp/src/styles/motion.css) |
| Android | [Compose theme](androidApp/src/main/kotlin/id/sendrift/com/ui/SendriftTheme.kt) | [App shell](androidApp/src/main/kotlin/id/sendrift/com/ui/SendriftApp.kt), [snackbar](androidApp/src/main/kotlin/id/sendrift/com/ui/SendriftSnackbar.kt) |
| Desktop | [Compose theme](desktopApp/src/jvmMain/kotlin/id/sendrift/com/desktop/ui/DesktopTheme.kt) | [App shell](desktopApp/src/jvmMain/kotlin/id/sendrift/com/desktop/ui/DesktopApp.kt), [motion](desktopApp/src/jvmMain/kotlin/id/sendrift/com/desktop/ui/DesktopMotion.kt) |
| iOS and iPadOS | [SwiftUI theme](iosApp/iosApp/Theme/SendriftTheme.swift) | [Adaptive shell](iosApp/iosApp/App/ContentView.swift), [motion](iosApp/iosApp/Theme/SendriftMotion.swift) |

## Color and typography

- Use the primary role for the main action and selected controls. It changes from violet in light mode to mint in dark mode.
- Pair each surface with its matching foreground. Use inset surfaces to group related controls and metrics.
- Distinguish discovery, success, warning, and failure with text or an icon alongside color.
- Use Schibsted Grotesk for headings, labels, and body text. Reserve Fragment Mono for codes and other fixed-width values.
- Keep verification codes easy to compare. Use tabular figures for changing counters so nearby controls stay still.
- Use sentence case and name the action directly, such as “Accept”, “Cancel transfer”, or “Clear history”.

## Layout and spacing

- Start with a 4-unit spacing grid. Keep controls within a group closer together than separate sections.
- Use rounded cards for distinct groups and smaller corners for nested tiles. Reuse the surrounding screen’s spacing and shape styles.
- On narrow screens, stack content and keep navigation and active transfer status within reach.
- On wider screens, place discovery and sending alongside active transfers when both panes have room.
- Keep long lists readable. Allow filenames to truncate before they displace status or actions, and expose the full name accessibly.

## Transfer states

| View | What the user needs |
| --- | --- |
| Nearby | Identify this device and the selected peer. Distinguish paused or unavailable discovery from an empty peer list. |
| Confirmation | Show the peer, direction, items, and matching code before approval. Keep sender cancellation distinct from recipient decline. |
| Transfers | Show progress and available actions for each transfer. Keep failures and recovery options visible after temporary messages disappear. |
| History | Show direction, peer, outcome, and date. Distinguish empty history from no search results and offer a way to clear filters. |

## Platform conventions

- **Web** — Keep file pickers available alongside drag and drop. Preserve keyboard access when the sidebar is hidden. Public pages share theme styles and use their own layouts.
- **Android** — Show transient feedback in one snackbar above navigation. Avoid duplicate copy messages when Android displays its clipboard preview.
- **Desktop** — Keep startup failures actionable and show shutdown progress while the window remains visible.
- **iOS and iPadOS** — Use the compact shell on phones, including landscape. Allow room for the sidebar on larger screens and respect Dynamic Type.

## Motion and accessibility

- Animate progress without moving surrounding content. Respect reduced motion and keep state changes legible without animation.
- Give icon-only controls accessible names, preserve visible keyboard focus, and keep touch targets larger than their icons.
- Confirm destructive actions such as clearing all history. Make the consequence clear in the confirmation button.
- Check both themes, narrow and wide layouts, enlarged text, and reduced motion when reviewing UI changes.
