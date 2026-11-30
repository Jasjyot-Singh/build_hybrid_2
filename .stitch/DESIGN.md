# Design System: Mitra Smriti Dementia Companion
**Project ID:** `projects/11916023854953982562`
**Design System Asset:** `assets/16951329096192415684` (**Glacier**)

## 1. Visual Theme & Atmosphere
Serene, airy, dark-mode-first sanctuary designed specifically for elderly dementia care. Uses deep midnight-navy layering, whisper-soft luminous sky-blue ambient glows, generous breathing room, and strictly **max 2 major focal features per screen** so the elder never experiences visual overwhelm.

## 2. Color Palette & Roles
* **Deep Midnight Canvas (`#081326`):** Primary app background reducing eye strain and glare.
* **Low Container Slate (`#111B2F`):** Secondary nested surfaces and quiet status containers.
* **Card Surface Navy (`#151F33`):** Primary rounded cards and bottom navigation surface.
* **Elevated Surface Slate (`#202A3E` / `#2B354A`):** Interactive chips, secondary action buttons, and active containers.
* **Luminous Sky Glow (`#7DD3FC` / `#C5EAFF`):** Primary voice orb gradient, active navigation state, and main CTAs with high-contrast dark ink (`#003547`).
* **Soft Slate Blue (`#A0CDE5` / `#1F4E63`):** Secondary status pills, subtle icon containers, and calm guidance badges.
* **Muted Cool Text (`#D8E2FD` / `#BEC8CE`):** Primary crisp cream-blue headlines and supportive secondary copy.
* **Soft Coral / Crimson (`#FFB4AB` / `#93000A`):** Reserved strictly for SOS, fall countdown, and critical road/balcony hazard check-ins.
* **Calm Emerald (`#34D399`) & Warm Amber (`#FBBF24`):** Semantic verification states (Medicine verified safe / Privacy Camera LED active).

## 3. Typography Rules
* **Font Family:** Clean geometric sans-serif (**Inter** on Web/Stitch; crisp SansSerif on Android Compose).
* **Scale:** Bold, scannable headlines (`26sp–32sp`), comfortable large spoken-reply copy (`19sp–21sp`, `28sp` line-height), concise metadata labels (`12sp–14sp`).

## 4. Component Stylings
* **Voice Orb:** Centered 176dp circular gradient orb with subtle outer ambient halo and animated 4-dot listening indicator.
* **Cards/Containers:** Generously rounded corners (`24dp` / `1.5rem`), tonal stacking (`#151F33` over `#081326`), hairline outline (`#3F484E` at subtle opacity).
* **Buttons:** Pill-shaped or `16dp` rounded buttons, minimum `54dp` height, high-contrast labels.
* **Bottom Navigation:** 4 clean tabs (*Companion*, *Care*, *Safety*, *Guardian*) visible only on top-level tabs; hidden on focused sub-screens.

## 5. Layout Principles
* `22dp` outer horizontal margins, `20dp–24dp` vertical spacing between sections.
* Maximum 2 major interactive features per screen to protect cognitive clarity.

