# Per-model removal

1. Report installed bytes on each app-owned picker row. Pass the confirmed ID
   through shared code instead of deriving it from the current selection.
2. Delete only that file. Keep the active runtime and chat when removing another
   model, including while the platform model is selected.
3. Check busy and ownership guards, confirmation, and active/inactive removal
   using JVM tests and a temporary Firefox profile. Build only dev targets.
