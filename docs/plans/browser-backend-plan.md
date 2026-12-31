# Browser backend selection

1. Probe CPU and WebGPU independently for dual-runtime models. Keep model
   selection separate from the saved backend preference and file ownership.
2. Auto prefers installed compatible weights and compares locally measured
   decode rates from completed turns. Never download or generate for tuning.
3. Offer Auto, CPU and WebGPU only inside the model dialog. Keep chat and draft
   when only the backend changes. Terminate the old worker before loading
   the next one. Confirm deletion of one named backend at a time.
4. Test routing, unavailable devices, selection and deletion. Check the
   development UI at phone and desktop widths and compile Android debug.
