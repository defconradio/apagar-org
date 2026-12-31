# Automatic microphone language

- Keep microphone audio in memory while checking TinyLID every 500 ms from
  1.5 s. Require two matching, nontrivial scores before early decoding. Allow
  up to 4.5 s for ambiguous starts, keeping the sliding window for silence.
- Only a strong, corroborated microphone result with text may change the
  remembered language. Manual choices skip detection. File imports stay independent.
- For an undecided short recording that finishes without words, retry the
  buffered samples once in the other language. Never replay streamed text.
- Check Spanish and English PCM locally, including quiet openings, short
  phrases, cancellation, saved preferences and explicit language overrides.
