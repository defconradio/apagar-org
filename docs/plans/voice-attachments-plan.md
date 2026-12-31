# Local voice attachments

- Pick one audio or video file from the composer. Pass a temporary platform
  handle only to the speech engine, never the model, chat history or storage.
- Decode audio locally to 16 kHz mono and reuse the existing TinyASR pipeline.
  Detect English or Spanish anew for every file and replay the buffered opening
  into the chosen recognizer. Never use or update the microphone preference.
  Keep voice installation explicit. Do not request the mic.
- Show progress with cancellation. Append completed text to the editable draft,
  without invoking Send. Errors and cancellation leave the old draft unchanged.
- Check mobile layout, spoken audio and video, cancellation, invalid inputs,
  opposite microphone/file languages, and development builds. Keep the chat model optional.
