# Chat context settings

Let Android and web users choose how many completed question/answer pairs
are available to the next prompt: 0 through 4 (default 2). Keep the existing
1,024-token history cap and prioritize the current prompt and instructions.

- Apply the setting in the shared conversation window, not in each runtime.
  Trim older pairs immediately on reduction. Off forgets the window and
  does not collect turns. Neither action edits the visible transcript.
- Save only the numeric preference locally when the settings dialog is
  confirmed. Keep the current session usable if storage is unavailable.
- Check history bounds, turning context off and back on, saved preferences,
  model switching, and Android and Wasm compilation.
- Put two simulated Spanish triage cases on a dedicated first page of medical
  starters. Each card shows and sends its own instructions and one case as a single user
  message. Keep global settings and the existing starter pages intact.
