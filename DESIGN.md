---
name: VietPhrase Browser
description: Quiet, jade-accented offline Chinese-to-Vietnamese novel browser and reader
colors:
  obsidian-bg: "#121617"
  obsidian-surface: "#191E20"
  obsidian-container: "#22292B"
  obsidian-container-high: "#283134"
  obsidian-border: "#2D3639"
  jade-primary: "#56C4B8"
  jade-on-primary: "#0B2624"
  jade-container: "#1A3836"
  jade-on-container: "#9CE2D9"
  ink-primary: "#E7ECEB"
  ink-secondary: "#9EACA9"
  semantic-success: "#66CE82"
  semantic-success-bg: "#173322"
  semantic-error: "#F27B7B"
  semantic-error-bg: "#3A1D1F"
  semantic-warning: "#F0BE5C"
  semantic-warning-bg: "#362B16"
  star-gold: "#F5C84C"
  star-gold-bg: "#362E14"
  reader-light-bg: "#FAF9F5"
  reader-light-surface: "#EFEDE6"
  reader-light-fg: "#1F2328"
  reader-light-sub: "#555D67"
  reader-light-accent: "#0F6A62"
  reader-light-accent-bg: "#D6ECE8"
  reader-light-on-accent-bg: "#0B554E"
  reader-sepia-bg: "#F4ECD8"
  reader-sepia-surface: "#E8DEC4"
  reader-sepia-fg: "#3A2F23"
  reader-sepia-sub: "#63523F"
  reader-sepia-accent: "#0E5F58"
  reader-sepia-accent-bg: "#D3DFC9"
  reader-sepia-on-accent-bg: "#0A4D47"
  reader-dark-bg: "#14181A"
  reader-dark-surface: "#1C2224"
  reader-dark-fg: "#E2E7E6"
  reader-dark-sub: "#93A19F"
  reader-amoled-bg: "#000000"
  reader-amoled-surface: "#121516"
  reader-amoled-fg: "#DCE1E0"
  reader-amoled-sub: "#8C9896"
typography:
  reader-title:
    fontFamily: "Serif (system default) or Sans-Serif (toggleable)"
    fontSize: "22sp (fontSizeSp + 4)"
    fontWeight: 700
    lineHeight: "1.36"
  reader-body:
    fontFamily: "Serif (system default) or Sans-Serif (toggleable)"
    fontSize: "18sp (adjustable 14sp–28sp)"
    fontWeight: 400
    lineHeight: "1.65"
  ui-title:
    fontFamily: "Sans-Serif (system default)"
    fontSize: "14sp"
    fontWeight: 600
    lineHeight: "1.35"
  ui-body:
    fontFamily: "Sans-Serif (system default)"
    fontSize: "13sp"
    fontWeight: 400
    lineHeight: "1.45"
  ui-label:
    fontFamily: "Sans-Serif (system default)"
    fontSize: "12sp"
    fontWeight: 600
    lineHeight: "1.25"
rounded:
  badge: "4px"
  chip: "8px"
  control: "10px"
components:
  reader-chip:
    backgroundColor: "{colors.reader-sepia-bg}"
    textColor: "{colors.reader-sepia-fg}"
    rounded: "{rounded.chip}"
    padding: "8px 11px"
    height: "44px"
  reader-chip-active:
    backgroundColor: "{colors.reader-sepia-accent-bg}"
    textColor: "{colors.reader-sepia-on-accent-bg}"
    rounded: "{rounded.chip}"
    padding: "8px 11px"
    height: "44px"
  toolbar-pill:
    backgroundColor: "{colors.obsidian-container}"
    textColor: "{colors.ink-primary}"
    rounded: "{rounded.control}"
    padding: "0px 10px"
    height: "44px"
  toolbar-pill-active:
    backgroundColor: "{colors.jade-container}"
    textColor: "{colors.jade-on-container}"
    rounded: "{rounded.control}"
    padding: "0px 10px"
    height: "44px"
  status-badge-active:
    backgroundColor: "{colors.jade-container}"
    textColor: "{colors.jade-on-container}"
    rounded: "{rounded.control}"
    padding: "8px 14px"
    height: "40px"
---

# Design System: VietPhrase Browser

## 1. Overview

**Creative North Star: "The Quiet Sanctuary"**

VietPhrase Browser is a calm, reading-first Android mini browser and offline novel reader inspired by **Kindle** and **Readwise Reader**. Chrome stays quiet in jade-tinted obsidian so the prose owns the viewport; inside Reader Mode, controls recede smoothly on tap without shifting a single line of text. Every surface, icon, chip, and modal shares one cohesive token vocabulary rather than mixing stock Material 3 purple with ad-hoc slate.

The system explicitly rejects cluttered pirate novel sites (popups, blinking badges, crowded chrome, noisy banners), generic AI-generated UI tropes (nested cards inside cards, decorative gradients, glowing glassmorphism, inconsistent stock purple mixed with custom dark surfaces), and developer debug clutter leaking into primary reader navigation.

**Key Characteristics:**
- **Prose first:** Edge-to-edge reading canvas with capped `640dp` line measure (`65–75ch`) and stable insets so toggling bars never jumps text.
- **One unified jade-obsidian language:** Shared `VpTheme` across Browser, Library bottom sheet, Add Name dialog, and Lab workbench.
- **Four eye-safe reading papers:** Light, Sepia, Dark, and AMOLED — each with dedicated opaque accent and hairline border tokens meeting WCAG 2.1 AA (`≥ 5.5:1`).
- **One-handed ergonomics:** Every interactive control meets `44dp–48dp` minimum touch targets with full Compose accessibility semantics and crisp `24dp` vector icons (`VpIcons`).

## 2. Colors

A restrained palette anchored by jade-tinted obsidian neutrals and one calm jade accent reserved strictly for active states, selection, and primary actions.

### Primary
- **Calm Jade** (`#56C4B8`, container `#1A3836`, on-container `#9CE2D9`): Active toggles, selected tab underlines, progress indicators, and primary actions on dark surfaces (`8.00:1` on surface, `8.60:1` on container).
- **Deep Reading Jade** (`#0F6A62` on Light, `#0E5F58` on Sepia): High-contrast opaque accent for active chips and status banners on warm/light reading papers (`5.50–5.61:1` on surface; `7.00–7.02:1` inside tinted containers).

### Neutral
- **Obsidian Canvas** (`#121617`): App background behind WebView and Lab screens.
- **Obsidian Surface** (`#191E20`): Toolbars, bottom sheet, and dialogs.
- **Obsidian Container** (`#22292B`): Inactive pills, input fields, and list rows.
- **Obsidian Hairline** (`#2D3639`): `1dp` perimeter borders and horizontal dividers separating tonal layers cleanly without shadows.
- **Mist Ink** (`#E7ECEB`, `14.10:1`) and **Slate Ink** (`#9EACA9`, `7.15:1`): Primary and secondary text on obsidian surfaces.
- **Paper Themes (`ReaderTheme`):** Light (`#FAF9F5` / `#EFEDE6`), Sepia (`#F4ECD8` / `#E8DEC4`), Dark (`#14181A` / `#1C2224`), AMOLED (`#000000` / `#121516`).

### Semantic
- **Success Emerald** (`#66CE82` on `#173322`, `8.59:1`): Self-test PASS indicators.
- **Error Coral** (`#F27B7B` on `#3A1D1F`, `6.33:1`): Destructive actions (`Xóa`), tab close icon, and FAIL badges.
- **Warning Amber** (`#F0BE5C` on `#362B16`, `9.80:1`): Fallback mode (`FMM` / `QC mở`).
- **Bookmark Gold** (`#F5C84C` on `#362E14`): Active bookmark star only.

**The Opaque Surface Rule.** Never simulate elevation or chip tint with `.copy(alpha = ...)` over arbitrary backgrounds. Always pair an explicit opaque token (`surfaceVariant`, `accentBg`, `primaryContainer`) with a `1dp` hairline border (`outlineVariant` or `primary`).

**The System Bar Polarity Rule.** `isAppearanceLightStatusBars` and `isAppearanceLightNavigationBars` must always match `ReaderTheme.isLight` when Reader Mode is visible and unobstructed.

## 3. Typography

**Display & Reader Font:** System Serif (default in Reader Mode) or System Sans-Serif (user-toggleable).
**UI Font:** System Sans-Serif (one family across all app chrome, tabs, forms, and labels).

**Character:** Quiet, familiar, and effortless during multi-hour reading sessions. Generous `1.65×` line height separates Vietnamese diacritics cleanly without crowding lines.

### Hierarchy
- **Reader Chapter Title** (`Bold`, `fontSizeSp + 4`, line height `fontSizeSp + 12`): Chapter heading inside Reader Mode.
- **Reader Body** (`Regular`, `18sp` default / `14sp–28sp`, line height `1.65×`, max width `640dp`): Novel paragraphs (`65–75ch` on landscape/tablet).
- **UI Title** (`SemiBold`, `14sp`): Top bar titles, sheet section headings, story titles.
- **UI Body** (`Regular`, `13sp`): Address bar URL, chapter nav buttons, dialog fields.
- **UI Label** (`SemiBold` / `Medium`, `12sp` floor): Chips, tabs, status strip, model descriptions.

**The 12sp Floor Rule.** Never ship UI text smaller than `12sp`. Compact labels stay crisp and legible at night on high-DPI Android displays.

## 4. Elevation

**Flat tonal layering + `1dp` hairline borders.** No decorative drop shadows are used anywhere in the app. Depth comes from stepping surface lightness (`#121617` → `#191E20` → `#22292B`) and crisp `1dp` full-perimeter borders (`#2D3639` on inactive items, `#56C4B8` on active selection).

**The Zero-Jump Overlay Rule.** Reader Mode stays permanently edge-to-edge (`Modifier.fillMaxSize()`). Top and bottom overlay bars apply `statusBarsPadding()` / `navigationBarsPadding()` internally; scrolling content reserves stable insets plus animated status-banner clearance (`180ms`, `FastOutSlowInEasing`) so prose never shifts vertically when bars toggle.

## 5. Components

Restrained, familiar product controls built around `44dp–48dp` ergonomics and full Compose accessibility semantics (`Role.Button`, `contentDescription`, `selected`).

### Buttons & Pills
- **Shape:** Gently curved (`10dp` radius for browser pills/buttons; `8dp` for reader chips).
- **Browser Bottom Toolbar:** 7 balanced controls (`44dp` minimum): `ArrowBack`, `ArrowForward`, `Refresh`, `VP 2.0`/`Gốc` pill, `Đọc` pill, `Tủ` pill, and `MoreVert` overflow menu housing secondary options (`Trang mẫu`, `Nền web`, `PC/MB`, `Chặn QC`, `VP 2.0/FMM`, `Lab`).
- **Active Status Badge (`Đang dùng`):** Non-clickable opaque pill (`#1A3836` fill, `1dp` `#56C4B8` border, `#9CE2D9` text, `40dp` min height). Never render an active status as an empty `onClick = {}` button.

### Chips
- **Reader Chip:** `44dp` min height, `8dp` radius, optional `16dp` leading `VpIcons` vector. Uses `theme.bg`/`theme.fg`/`theme.border` at rest and `theme.accentBg`/`theme.onAccentBg`/`theme.accent` when active. Concise 1–2 word labels (e.g., `"Âm lượng"`, not `"Phím âm lượng"`).
- **Font Readout (`18sp`):** Plain non-clickable readout centered between `A-` and `A+`; font family switching lives exclusively on the `Serif`/`Sans` chip.

### Cards / Containers
- **Flat Section + Hairline Item:** Sections inside bottom sheets use `HorizontalDivider` + whitespace (never wrap cards inside another card). Individual items (story profiles, model entries, bookmarks, history) use opaque `surfaceVariant` (`10dp` radius, `1dp` border, `12dp` padding).

### Inputs / Fields
- **URL Bar:** `44dp` min height, `10dp` radius, opaque `#22292B` fill, `1dp` `#2D3639` border, placeholder `"Nhập URL hoặc tìm truyện..."`, jade cursor, explicit accessibility label.

### Navigation & Icons
- **Vector Icon Family (`VpIcons`):** Lightweight `24dp` `ImageVector` set (`ArrowBack`, `ArrowForward`, `Refresh`, `StarFilled`, `StarOutline`, `BookOpen`, `Library`, `Sparkles`, `Play`, `Pause`, `Stop`, `MoreVert`, `Close`, `ChevronLeft`, `ChevronRight`). No raw ASCII arrows or emojis in primary toolbars.

## 6. Do's and Don'ts

### Do:
- **Do** use tokens exclusively from `VpColors` / `MaterialTheme.colorScheme` and `ReaderTheme` — zero hard-coded `Color(0x...)` inside screen composables.
- **Do** guarantee WCAG 2.1 AA contrast (`≥ 4.5:1` for text, `≥ 3:1` for icons/UI) on every theme including Sepia and Light chips.
- **Do** enforce `defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)` and Compose `semantics` (`Role`, `contentDescription`, `selected`) on every clickable control.
- **Do** cap Reader body line width at `640dp` (`65–75ch`) and provide stable `key` lambdas on `LazyColumn` items.
- **Do** keep typography at or above `12sp` across all screens, tabs, and dialogs.

### Don't:
- **Don't** mix stock Material 3 purple defaults with custom obsidian/jade surfaces.
- **Don't** nest cards inside cards inside `LibrarySheet` or any settings view — separate sections with `HorizontalDivider` and whitespace instead.
- **Don't** leak developer debug clutter (like `Lab`) onto the primary browser toolbar; keep it inside the `⋮` overflow menu and `Tủ → Từ điển`.
- **Don't** add cluttered pirate-site chrome (popups, blinking badges, crowded banners, decorative gradients, or glowing glassmorphism).
- **Don't** use `border-left` / `border-right` greater than `1dp` as a colored accent stripe, or use `.copy(alpha = ...)` for card/chip fills.
- **Don't** toggle `safeDrawingPadding()` conditionally on the root container when hiding/showing Reader bars — keep reading prose rock-steady.
