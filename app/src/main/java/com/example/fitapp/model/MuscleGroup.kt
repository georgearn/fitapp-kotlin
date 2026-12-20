package com.example.fitapp.model

// Kept in sync with the 15 exact "muscle" values used across exercises.json
// (see ExerciseCatalog / BodyMapping) — this used to collapse Upper Back,
// Lower Back and Traps into a single "Back" entry, which matched ZERO
// exercises anywhere it was used as a filter, since no exercise's muscle
// field is literally "Back". Split to match reality.
enum class MuscleGroup(val displayName: String, val description: String) {
    CHEST("Chest", "Pectorals, upper and lower chest"),
    UPPER_BACK("Upper Back", "Lats and rhomboids, mid-back"),
    LOWER_BACK("Lower Back", "Erector spinae"),
    TRAPS("Traps", "Trapezius"),
    SHOULDERS("Shoulders", "Deltoids: anterior, lateral and rear"),
    NECK("Neck", "Neck flexors and extensors"),
    BICEPS("Biceps", "Biceps brachii and brachialis"),
    TRICEPS("Triceps", "Triceps brachii long, lateral and medial heads"),
    FOREARMS("Forearms", "Flexors, extensors and grip strength"),
    LEGS("Legs", "Quadriceps and hamstrings"),
    ADDUCTORS("Adductors", "Inner thigh and groin"),
    CALVES("Calves", "Gastrocnemius and soleus"),
    GLUTES("Glutes", "Gluteus maximus, medius and minimus"),
    CORE("Core", "Rectus abdominis and transverse abdominis (abs)"),
    OBLIQUES("Obliques", "Internal and external obliques, side core")
}
