# FitApp — AI-powered workout app (Android / Kotlin / Jetpack Compose)

Browse an **exercise library** with step-by-step cues and preview images, filter
by muscle group + equipment, and build/save your own workout variations — with
both a rule-based generator and AI-assisted routine building (cloud or on-device).
Native Android, built with Kotlin and Jetpack Compose (Material3).

## The exercise library (the foundation)

> **Not in this repository.** `app/src/main/assets/exercises.json` and
> `app/src/main/assets/exercises/` (about 54 MB of images) are gitignored. Without
> them the app still builds and runs: `ExerciseCatalog.initialize()` catches the
> missing file and uses the small built-in `fallbackExercises` list, so exercise
> images will be missing. To get the full library, copy the two paths above into a
> checkout (they are not published). The format is described below.

`app/src/main/assets/exercises.json` — **1266 exercises**. Each entry:

```json
{
  "id": "0025",
  "name": "Barbell Bench Press",
  "muscle": "Chest",
  "musclesPrimary": ["chest"],
  "musclesSecondary": ["triceps", "shoulders"],
  "equipment": "Barbell",
  "equipmentList": ["Barbell"],
  "category": "strength",
  "level": "beginner",
  "instructions": ["step 1 ...", "step 2 ..."],
  "cues": ["form cue 1", "form cue 2"],
  "imageAsset": "0025.webp",
  "isPrimary": true,
  "variantIds": ["0031", "0044"]
}
```

15 muscle groups: Chest, Upper Back, Lower Back, Traps, Shoulders, Neck, Biceps,
Triceps, Forearms, Legs, Adductors, Calves, Glutes, Core, Obliques.

Preview images are bundled in `app/src/main/assets/exercises/` and resolved at
runtime by `model/AssetResolver.kt`. The catalog is parsed and exposed by
`data/ExerciseCatalog.kt`.

### Variations / modifications
`variantIds` links exercises that are the same movement on different equipment
(e.g. Barbell Curl / Cable Curl / EZ-Bar Curl) — matched by stripping equipment
and stance words from the name and grouping what's left. Only exercises with a
real match get a "modifications available" badge; most don't.

## Requirements
- **Minimum SDK:** Android 13 (API level 33)
- **Target SDK:** Android 17 (API level 37)
- **On-Device AI:** needs a device whose Google AI Core supports Gemini Nano (Pixel
  and other supported devices, locked bootloader) with the model already set up,
  for the ML Kit GenAI integration.

## Build & Configuration
The project is built with Gradle and configured with two product flavors: **`full`** and **`lite`**.

### Development Builds
Open the project in Android Studio or run via command line:
```bash
./gradlew assembleFullDebug
./gradlew assembleLiteDebug
```

Debug builds need no signing setup: Android's default per-machine debug key is used.

### Environment Variables
- `GEMINI_API_KEY`: Export this before building to embed a default Gemini API key for the Cloud AI fallback. Users can override this at runtime via the app's settings sheet.

## UI & Architecture
Dark theme (with a light theme option) built entirely in Jetpack Compose. The UI is built using Native **Material 3** architecture, automatically adapting semantic colors, typography, and card stylings dynamically. The app is strictly locked to **Portrait Mode**. Four tabs via the bottom nav:

- **Body** — search + an interactive anatomical front/back body map
  (`ui/components/AnatomicalBodyMap.kt`, SVG assets in `assets/body/`). Tap a
  muscle to highlight it; a card shows its name and exercise count. Tap the
  card, its Browse button, or the highlighted muscle again to open an
  alphabetically-sorted exercise list with equipment filter chips. Typing in the
  search bar replaces the map with matching exercises on the same page. Tap
  outside the silhouette to clear the selection.
- **Workouts** — saved workouts, persisted via `data/WorkoutRepository.kt`.
- **Generate** — two modes:
  - **Rule Builder** — pick target muscles (Upper Body / Lower Body sections,
    or a preset: Full Body, Upper Body, Lower Body, Push, Pull, Legs & Core,
    Leg Day) + available equipment, generate 1-6 balanced variations, Shuffle
    to redistribute the exercises already generated across the groups, save
    the ones you like.
  - **AI Coach** — describe a goal in plain language; generates one routine via
    either the Cloud Gemini API or on-device AI Core (see below).
- **Manual Builder** — search the full catalog, filter by muscle group
  (Upper/Lower Body sections) and equipment (expandable multi-select), add
  exercises one by one into a custom routine.

Tap an exercise card for a detail sheet (instructions, cues, and any
variations/modifications, navigable in place).

### Workout generation logic
`generator/WorkoutGenerator.kt` (`generateVariations`) filters the catalog to
the selected equipment + muscle groups, buckets by muscle (shuffled), then
distributes across variations so each is balanced and distinct.

## AI-generated workouts

Two AI paths, selectable at runtime in `generator/AiWorkoutService.kt`:

- **Cloud Gemini API** — calls Google's Gemini API (`generator/AiWorkoutService.kt`
  → `generateAiWorkout`). Uses a key entered in Settings (`SettingsSheet.kt`,
  stored via `FitAppViewModel`), falling back to a build-time key from
  `GEMINI_API_KEY` if set. Tries these models in order: `gemini-4-hydrogen`,
  `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-3.5-flash-lite`, with a low
  thinking level; falls back to the offline rule-based engine if the key is
  missing or every call fails.
- **On-Device AI Core** — real on-device Gemini Nano via ML Kit's GenAI Prompt
  API (`com.google.mlkit:genai-prompt`, wired up in `generator/AiCoreEngine.kt`).
  Needs AI Core with Gemini Nano already present on the device — no download
  flow in-app. Falls back to the offline engine when AI Core isn't available.
  The response size is fitted to the device's token window (up to 1024 output
  tokens, retried at 256 if the device rejects that), and the result note shows
  which Nano variant answered.

Both paths fall back to `generateOfflineAiWorkout` (a pure keyword-matching
algorithm against the local catalog, no network or model required) if anything
goes wrong.

## Credits
- Exercise data & images: curated from **WorkoutX**, extended and corrected.
- Body muscle map art: adapted from **react-native-body-highlighter**
  (MIT, © Hicham ELABBASSI).
