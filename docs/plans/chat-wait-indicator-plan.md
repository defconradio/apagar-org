# Local reply wait indicator

- Show a pulsing green dot, fading halo and elapsed seconds while the
  streaming assistant message is empty. Keep the wait start outside the
  lazy list item so scrolling away and back does not restart the timer.
- Stop both animations on visible text or cancellation. Do not change
  inference, the Thinking switch or the model installation screen.
- Check JVM tests, Android debug and Wasm development builds, then observe
  the wait, reply and cancellation in an isolated browser.
