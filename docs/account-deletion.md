# Account deletion

Signed-in users can delete their account and saved data from the drawer: menu →
**Eliminar mis datos** → confirm with **Eliminar cuenta y datos**.

## Server-side

`AuthRepository.deleteAccount(userId, accessToken)` calls the Supabase RPC
`POST /rest/v1/rpc/delete_my_account` with `Authorization: Bearer <session token>`, the
`apikey` header and body `{"p_confirm_user_id": "<confirmed user id>"}`. The RPC must return
literal `true`.

**Apply the new `delete_my_account` Supabase migration BEFORE rolling out the web or client
builds** — older servers reject the call and deletion fails.

## What is removed

- The auth account and server-side records owned by the confirmed user (invoices saved to
  that account).
- Local device state for that user only: saved-account entry, active session and email
  confirmation verifiers. Other saved accounts keep their sessions.

External provider accounts (Google, GitHub) are never deleted, and downloaded models stay on
the device. Copies on other devices/browsers must be cleared there. Already-sent emails
cannot be recalled; provider logs/backups may persist until rotation. Public instructions:
`/delete-account.html` (linked from `/privacy.html` and the other legal pages).

## Smoke test

Use a disposable test account only — never a real one:

1. Sign in, open the menu, tap **Eliminar mis datos**.
2. Verify the dialog shows the account email, then confirm with **Eliminar cuenta y datos**.
3. Expect «Cuenta y datos eliminados», a signed-out state and the account gone from the
   saved-account list; a second saved account must remain saved, not signed in.
4. Repeat with the backend unreachable/denying: the account must stay usable and the dialog
   must offer retry.
