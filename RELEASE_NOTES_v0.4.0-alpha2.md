# RoK Mobile Agent v0.4.0-alpha2 — offline OCR verification

**Experimental phone build.** No automatic city growth or LLM planner is claimed.

## What actually changed
- An independent, offline Tesseract 5 OCR engine for Russian/English game text. Both language models are bundled into APK at build time.
- New button **OCR: проверить открытое меню без касаний**. Open a full building menu in the game, then read and confirm its name without any taps.
- **Открыть выбранное** now supports **Ратуша** and **Таверна**. Geometry produces a tentative click target; the result is considered verified **only if OCR reads the intended building title**.
- If OCR names the other building, a mismatch is reported instead of a false success. OCR-confirmed observations are stored locally as historical positions, never trusted as current coordinates after a camera move.
- Added 11 JVM checks for Cyrillic/English menu names and conflicting OCR results. Kept the existing geometry safety rules.
- VersionCode 22; same Android application ID; use the existing signing certificate to support upgrade over alpha1.

## Test plan
1. Install over alpha1, retaining app data.
2. Open the **full** Rathaus (Ратуша) window in RoK manually; click **OCR: проверить открытое меню без касаний**, return to the game during five-second countdown. Confirm it reads Ратуша.
3. Repeat with Tavern (Таверна). Share the OCR status for both.
4. Select each building from the app's catalog, ensure its scene is marked, then use **Открыть выбранное**.
5. Verify that a wrong target is rejected and no positive status is displayed without OCR proof.

## Known limitations
- One tap on the building may reveal only an action wheel rather than its full detail panel. In this case OCR deliberately reports unverified instead of guessing. Full menu navigation is a separate next milestone.
- New machine-vision model, automatic discovery via city scan and independent task planning are not included yet.
- A clean offline *build* needs the upstream OCR model files already cached; GitHub CI downloads them at build time. The installed APK is offline.
- Release confidence: JVM test coverage and Android compile, NOT real-device UI/OCR accuracy on Rise of Kingdoms.
