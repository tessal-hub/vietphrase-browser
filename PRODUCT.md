# Product

## Register

product

## Users
Vietnamese web-novel readers who read raw Chinese novel sites directly on Android phones (often one-handed, in long sessions and at night), switching between fast offline VietPhrase translation, local on-device AI translation (HY-MT1.5 GGUF), and custom per-story Name glossaries.

## Product Purpose
Provide a fast, ad-free mini browser and distraction-free offline reader that translates Chinese web novels cleanly without servers, VPNs, or cloud API costs. Success means the interface disappears during reading while quick dictionary/Name fixes, chapter navigation, TTS, and offline AI stay one tap away.

## Brand Personality
Quiet, uncluttered, reading-first ("Gọn gàng, Tĩnh lặng, Đáng tin cậy"). Inspired by Kindle and Readwise Reader: calm typography, earned familiarity, zero visual noise competing with the prose.

## Anti-references
- Cluttered pirate novel sites (popups, blinking badges, crowded chrome, noisy banners).
- Generic AI-generated UI tropes (nested cards inside cards, decorative gradients, glowing glassmorphism, inconsistent stock purple mixed with custom dark surfaces).
- Developer debug clutter leaking into primary reader navigation.

## Design Principles
1. **Prose comes first**: Chrome recedes when reading; controls appear smoothly without shifting text layout.
2. **One unified visual language**: Browser, Reader, Library sheet, and Name dialogs share one cohesive token system instead of mixing stock Material purple with hard-coded dark teal.
3. **Effortless night & long-session ergonomics**: Comfortable contrast across Light, Sepia, Dark, and AMOLED themes, generous touch targets for one-handed use, and calm typographic rhythm.
4. **Honest, quiet feedback**: Status, offline AI progress, and dictionary counts stay concise and never obscure the chapter text.

## Accessibility & Inclusion
- Target WCAG 2.1 AA across all themes (body & UI text ≥ 4.5:1; large text & icons ≥ 3:1), including tinted Sepia/Light chips and dark-mode semantic badges.
- Minimum 44–48dp touch targets on all interactive controls for reliable one-handed phone ergonomics.
- Proper Compose accessibility semantics (roles, state descriptions, content descriptions) and layout stability at Android Large font scales (≥ 1.3×).
