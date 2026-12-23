# Local chat and receipt lifecycle

Scope: shared presentation state, inference bindings, and regression tests. Keep the
Android and Chrome engines, iOS/JVM stubs, Supabase contract, and Vercel workflow.

1. Give each chat ViewModel its own engine because it closes that engine on disposal.
   Share only the saved model selection between screens.
2. Keep receipt persistence outside the rendering component. Identify invoices by
   invoice ID, not their short display number. Cancel outstanding work on account
   changes and prevent late results from replacing the current receipt.
3. Exercise disposal/ownership and delayed repository responses with common tests.
   Verify Android, Wasm, iOS compile, and repository checks on the PR.
