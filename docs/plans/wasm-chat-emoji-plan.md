# Wasm chat emoji

- Replace the four-character tweet subset with the full local Noto Color Emoji
  COLRv1 font. Keep Unicode sequences and the original prompt text intact.
- Fetch alongside Wasm, not in the startup path. Change the font resolver when
  the font is ready so Compose remeasures existing text without resetting chat.
- In Firefox, compare a fixed reply, an editable draft, sent text and home
  cards. Check missing and slow font responses and smoke-test Chrome.

Source: [Noto Emoji Unicode 18.0](https://github.com/googlefonts/noto-emoji/tree/v2026-09-24-unicode18_0/2D/fonts),
`Noto-COLRv1.ttf` (SHA-256 `b8e25ea68db82f9e4d0aee921f4420be2be39887bd5c893a2ad98710531f9d0c`).
Package without subsetting using FontTools 4.46 with Brotli:

```python
from fontTools.ttLib import TTFont

font = TTFont("Noto-COLRv1.ttf")
font.flavor = "woff2"
font.save("noto-emoji-18.woff2")
```
