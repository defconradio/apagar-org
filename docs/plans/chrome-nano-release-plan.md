# Chrome Nano session release

- Compare Nano to Gemma switching in Alpha 6 and the development bundle. Both
  destroy an unused warm session before Gemma loads in the simulated API.
- Keep ownership of Chrome work through startup, download and streaming.
  Cancel and await it on switch. Never let a late result or stream affect a
  newer request. Retain structured history and explicit download consent.
- Check cold, warm, interrupted and repeated switches with a controlled API.
  Session destruction is observable; eviction of Chrome's shared weights is not
  under application control. Do not change Android or the file-based engines.
