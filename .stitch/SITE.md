# Mitra / Smriti (स्मृति) AI — Site & App Architecture (`SITE.md`)
**Stitch Project ID:** `projects/11916023854953982562`
**Design System:** Glacier (`assets/16951329096192415684`)

## 1. App Vision
Dementia-accessible hybrid AI companion pairing an ESP32-S3 streaming pendant with an Android Hybrid AI Brain (Firebase AI Logic: Gemini Nano 4 on-device + Cloud Gemini fallback) and a Spring Boot + Chrome Caregiver Super-App.

## 2. Screen Map (Max 2 Major Features Per Screen)
1. **Onboarding — Delegated Trust & BLE Pairing** (`splash`)
2. **Tab 1 — Companion Home** (`home`): Breathing Voice Orb + 2 quick cards (*Who Is This?*, *My Medicine*)
3. **Tab 2 — Care & Memories** (`care`): Segmented *Routine* (Done / Later 15m) | *Stories* | *Voice Notes*
4. **Tab 3 — Safety & Daily Walk** (`safety`): Clean hub to *Find My Things*, *Road & Balcony Watch*, *Walk Home Safely*
5. **Tab 4 — Family Guardian** (`guardian`): *Call Priya* + *90 dB Emergency SOS* + gated *Hardware & BLE Console*
6. **Sub-Screen — Who Is This?** (`face`): Privacy Amber LED + `<85%` uncertainty whisper
7. **Sub-Screen — My Medicine** (`medicine`): Pill strip OCR verifier + verified result
8. **Sub-Screen — Find My Things** (`objects`): Spatial object locator
9. **Sub-Screen — Road & Balcony Watch** (`hazard`): 10-second verbal check-in + "I Stepped Back Safely"
10. **Sub-Screen — Walk Home Safely** (`navigation`): Zero-map calm landmark steps
11. **Sub-Screen — 15s Fall / SOS & 90 dB Alarm** (`sos`): Voice/tap cancel + Bystander help card
12. **Sub-Screen — Hardware & BLE Console** (`bunker`): ESP32 GATT 0xFF00–0xFF05 + Offline Bunker Mode
13. **Caregiver Web Super-App** (`index.html`): 6-tab real-time command center

