# Sendrift Design System

Sendrift uses the Warm Tactile Studio design from the Stitch export. The reference contains six web workspace screens across mobile, tablet, and desktop: Nearby Discovery and Send, Tablet Split View, Desktop Split View, Two-Way Transfer Confirmation, Live Transfer Progress, and Searchable Transfer History. The web implementation lives in `webApp/src/components/app`, with shared tokens in `webApp/src/styles/global.css` and workspace layout in `webApp/src/styles/workspace.css`.

## Color

Warm sand is the light canvas. Ivory marks cards and navigation, and a sand inset groups secondary controls and transfer metrics. Terracotta marks selection, primary actions, and progress. Botanical sage marks live discovery and successful outcomes. The Nearby transfer strip uses charcoal-pine with ivory text.

```yaml
colors:
  success: "#245C43"
  on-success: "#FFFFFF"
  success-container: "#E0EFE7"
  on-success-container: "#245C43"
  warning: "#B45309"
  on-warning: "#FFFFFF"
  warning-container: "#FEF3C7"
  on-warning-container: "#78350F"
  light:
    primary: "#B83A21"
    on-primary: "#FFFFFF"
    primary-container: "#FCEAE6"
    on-primary-container: "#7A2110"
    secondary: "#245C43"
    on-secondary: "#FFFFFF"
    secondary-container: "#E0EFE7"
    on-secondary-container: "#245C43"
    tertiary: "#00537D"
    on-tertiary: "#FFFFFF"
    tertiary-container: "#D0E8FF"
    on-tertiary-container: "#003450"
    error: "#BA1A1A"
    on-error: "#FFFFFF"
    error-container: "#FFDAD6"
    on-error-container: "#93000A"
    background: "#F4EFE6"
    on-background: "#1F2421"
    surface: "#F4EFE6"
    surface-dim: "#DED9D1"
    surface-bright: "#FFFDF9"
    surface-container-lowest: "#FFFDF9"
    surface-container-low: "#EAE3D5"
    surface-container: "#E5DDD0"
    surface-container-high: "#DED5C6"
    surface-container-highest: "#D8CFC0"
    on-surface: "#1F2421"
    surface-variant: "#FCEAE6"
    on-surface-variant: "#575D59"
    outline: "#8D716B"
    outline-variant: "#D8CFC0"
    inverse-surface: "#1F2421"
    inverse-on-surface: "#FFFDF9"
    inverse-primary: "#FFB4A4"
  dark:
    primary: "#FFB4A4"
    on-primary: "#640D00"
    primary-container: "#B83A21"
    on-primary-container: "#FFDED7"
    secondary: "#99D3B3"
    on-secondary: "#003824"
    secondary-container: "#19533A"
    on-secondary-container: "#8BC5A6"
    tertiary: "#90CDFF"
    on-tertiary: "#003450"
    tertiary-container: "#006CA1"
    on-tertiary-container: "#D0E8FF"
    error: "#FFB4AB"
    on-error: "#690005"
    error-container: "#93000A"
    on-error-container: "#FFDAD6"
    background: "#14130E"
    on-background: "#E7E2D9"
    surface: "#14130E"
    surface-dim: "#14130E"
    surface-bright: "#3B3933"
    surface-container-lowest: "#0F0E09"
    surface-container-low: "#1D1C16"
    surface-container: "#21201A"
    surface-container-high: "#2B2A24"
    surface-container-highest: "#36352F"
    on-surface: "#E7E2D9"
    surface-variant: "#59413C"
    on-surface-variant: "#E1BFB8"
    outline: "#A88A84"
    outline-variant: "#59413C"
    inverse-surface: "#E7E2D9"
    inverse-on-surface: "#32302A"
    inverse-primary: "#AD321A"
```

### Web surface mapping

| Role | Light | Dark |
| --- | --- | --- |
| Canvas | `#F4EFE6` | `#14130E` |
| Card and navigation | `#FFFDF9` | `#1D1C16` |
| Inset | `#EAE3D5` | `#2B2A24` |
| Border | `#D8CFC0` | `#59413C` |
| Main text | `#1F2421` | `#E7E2D9` |
| Secondary text | `#575D59` | `#E1BFB8` |
| Discovery and success | `#245C43` on `#E0EFE7` | `#8BC5A6` on `#19533A` |
| Active transfer strip | `#FFFDF9` on `#1F2421` | `#FFFDF9` on `#1F2421` |

Cards use a 1 px border and flat tonal surfaces. Use color with an icon or label for outcomes.

## Typography

| Role | Family | Size / line height | Weight | Tracking |
| --- | --- | --- | --- | --- |
| Workspace title | Albert Sans | 22 / 28 px | 700 | −0.3 px |
| Panel heading and progress percentage | Albert Sans | 20 / 26 px | 600 | −0.2 px |
| Section title | Albert Sans | 16 / 22 px | 600 | −0.1 px |
| Peer and action heading | Albert Sans | 14 / 20 px | 600 | 0 |
| Body and action label | Commissioner | 14 / 20 px | 400 / 600 | 0 |
| Badge and metadata | Commissioner | 12 / 16 px | 500 | 0.2 px |
| Metric | Commissioner | 12 / 16 px | 500 | 0 |
| Verification digit | Albert Sans | 32 / 38 px | 700 | 3 px |

Use tabular figures for codes, counters, percentages, and byte quantities. The Stitch system defines 40 / 48 px and 32 / 38 px display styles for desktop and mobile, a 28 / 34 px desktop headline, and a 36 / 42 px desktop code style with 4 px tracking. These sizes are available for layouts that use the wider type scale. Use Phosphor Icons (`@phosphor-icons/react` on Web, `com.adamglin:phosphor-icon` on Compose Multiplatform, `phosphor-swift` on iOS) with 14 px status icons, 16–18 px navigation and row icons, and 20–22 px primary icons (`regular` weight at rest, `fill`/`bold` for active navigation states).

## Layout

- Mobile (< 768 px): single-column shell (`max-width: 480 px`, `20 px` side insets) with top identity/discovery header, horizontal 144 px peer carousel, 2×2 vertical send tray, docked charcoal transfer strip, and sticky bottom pill navigation (`44 px` minimum tap targets).
- Tablet (768–1023 px): hideable `224 px` left navigation sidebar with primary tabs and discovery status card, plus top bar toggle (`Hide sidebar` / `Show sidebar`). When the sidebar is open, Nearby stacks a 3-column peer grid and horizontal 2×2 send tray above the active transfer pane; when hidden, the workspace expands into a 12-column split view (7-column discovery/send left pane, 5-column active transfers right pane).
- Desktop (>= 1024 px): hideable `256 px` left navigation sidebar, top bar with sidebar toggle, quick connection settings, and theme switch, and a persistent 12-column split workspace (`max-width: 1160 px`) with a 2-column peer grid and drop-enabled 2×2 send tray on the left (7 cols) and live active transfer card + docked inverse summary card on the right (5 cols). Transfers and History tabs stay centered at a readable `680 px` column width inside the main workspace.
- Use a 4 px spacing unit. Standard gaps are 8 px within a component, 12 px between peer tiles or cards, 16 px between history controls and the list, and 20 px between workspace sections.
- Use 20 px card corners, 16 px tile and inset corners, and full rounding for buttons, navigation, and badges. Give compact controls a visible keyboard focus ring and extend their hit areas for touch.
- Color transitions use 100 ms ease-out. The confirmation and content dialogs enter in 220 ms. Progress animates without changing the surrounding layout. Respect reduced-motion preferences.
- The public home, download, how-it-works, and privacy routes use the same palette and type families with their existing page layouts.

## Feedback and recovery

- **Android:** Use one snackbar above navigation for transient feedback. Pair the message tone with an icon and a dismiss control. On Android 13 and later, successful copies use the system clipboard preview. Keep discovery unavailable, transfer failure, and empty history visible in their respective screens. Use a destructive confirmation dialog for active-transfer cancellation and clearing all history.
- **Desktop:** Show a branded lifecycle card for startup failure and while the visible window is closing. Use indeterminate progress during shutdown and a close action on startup failure.
- **iOS and iPadOS:** The native app for iOS and iPadOS is not yet stable. We recommend using [Sendrift Web](https://sendrift.pages.dev/app) on iPhone and iPad. Respect Reduce Motion for Nearby list changes, History selection, and transfer progress while keeping state legible.
- **Web:** Keep the homepage demo readable before its controls are enabled. The static 404 page links to home and the workspace. The workspace error screen offers reload, while Nearby empty states stay within the workspace.

## Workspace screens

| Screen | Reference layout | Web behavior |
| --- | --- | --- |
| Nearby | Device identity and discovery controls, a horizontal carousel of 144 px peer cards, a 2×2 send tray, a charcoal transfer strip, and bottom pill navigation | Select a peer or drop files on its card. Files opens a general picker, Photos filters to images and video, and Quick note and Share link open their composers. Device and connection settings provide rename, local discovery, private invitations, legacy room codes where enabled, and theme. Pausing discovery temporarily hides the local peer list. |
| Confirm transfer | Contextual header, sender-to-recipient row, a four-segment code, item review, and a two-action footer | The sender reviews the offer first. Both devices see the same code during approval, with the remaining time shown beside the connection badge. The recipient accepts or declines. The sender can cancel while waiting. |
| Transfers | Ivory progress card with peer identity, percentage, metrics, item states, and a recent completion card | Display byte counts and speed from the transfer engine. Active transfers can be cancelled. Pause is disabled because the current web transports do not support pausing a session. Completed files can be saved, and completed notes and links can be copied or opened where applicable. |
| History | Search field, outcome chips, and outlined records with direction, outcome, size, and date | Search locally stored records. The Cancelled chip appears when cancellation records exist. History options provide direction filtering and record management. |

Stitch files depict sample peers, payloads, and outcomes. The production workspace uses live peers, transfer engine metrics, and stored records. The app labels WebRTC and relay according to the transport available for the session. Use sentence case and action labels that describe the result.
